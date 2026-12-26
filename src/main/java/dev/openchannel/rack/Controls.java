package dev.openchannel.rack;

import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.block.RadioBlockEntity;
import dev.openchannel.radio.RadioFront;
import dev.openchannel.station.StationBlockEntity;
import dev.openchannel.station.StationFront;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringUtil;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class Controls {
    public static final int MOST = 64;

    private Controls() {}

    public record Place(BlockPos rack, int bay, int control) {
        public Place {
            rack = rack.immutable();
        }
    }

    public record Found(@Nullable RackBlockEntity rack, @Nullable RadioBlockEntity radio,
                        @Nullable StationBlockEntity station, ItemStack stack, Control control) {
        public Found(RackBlockEntity rack, ItemStack stack, Control control) {
            this(rack, null, null, stack, control);
        }

        public net.minecraft.world.level.block.entity.BlockEntity owner() {
            return station != null ? station : radio != null ? radio : rack;
        }

        public double value() {
            if (station != null) return StationFront.linkOf(control).read(station);
            return radio == null ? valueOf(stack, control) : RadioFront.linkOf(control).read(radio);
        }
    }

    @Nullable
    public static Place at(Level level, BlockPos pos, Direction face, Vec3 hit, Vec3 eye) {
        if (!(level.getBlockEntity(pos) instanceof StationBlockEntity station)) return at(level, pos, face, hit);
        int control = StationFront.at(station, eye, hit);
        return control < 0 ? null : new Place(pos, 0, control);
    }

    @Nullable
    public static Place at(Level level, BlockPos pos, Direction face, Vec3 hit) {
        if (level.getBlockEntity(pos) instanceof RadioBlockEntity radio) {
            int control = RadioFront.at(radio, pos, face, hit);
            return control < 0 ? null : new Place(pos, 0, control);
        }
        Spot spot = spotAt(level, pos, face, hit);
        if (spot == null) return null;
        ModuleBehaviour behaviour = spot.module().behaviour();
        Control control = behaviour.controlAt(spot.u(), spot.v());
        return control == null ? null : new Place(pos, spot.bay(), behaviour.controls().indexOf(control));
    }

    @Nullable
    public static Component gaugeAt(Level level, BlockPos pos, Direction face, Vec3 hit) {
        Spot spot = spotAt(level, pos, face, hit);
        if (spot == null) return null;
        for (Gauge gauge : spot.module().behaviour().gauges()) {
            if (gauge.covers(spot.u(), spot.v())) {
                return gauge.describe(spot.rack().moduleAt(spot.bay()), spot.rack().statusOf(spot.bay()));
            }
        }
        return null;
    }

    private record Spot(RackBlockEntity rack, int bay, RackModuleItem module, float u, float v) {}

    @Nullable
    private static Spot spotAt(Level level, BlockPos pos, Direction face, Vec3 hit) {
        if (!(level.getBlockEntity(pos) instanceof RackBlockEntity rack)) return null;
        Direction facing = rack.getBlockState().getValue(RackBlock.FACING);
        if (face != facing) return null;
        double fromTop = RackFace.fromTop(pos, hit);
        int bay = Math.clamp((int) Math.floor(fromTop / RackBays.PIXELS), 0, RackBays.COUNT - 1);
        int start = rack.moduleCovering(bay);
        if (start < 0 || !(rack.moduleAt(start).getItem() instanceof RackModuleItem module)) return null;
        return new Spot(rack, start, module, (float) RackFace.u(pos, facing, hit),
                (float) (fromTop - RackBays.PIXELS * start));
    }

    @Nullable
    public static Found find(Level level, Place place) {
        if (place.bay() < 0 || place.bay() >= RackBays.COUNT) return null;
        if (level.getBlockEntity(place.rack()) instanceof RadioBlockEntity radio) {
            return place.bay() != 0 || place.control() < 0 || place.control() >= RadioFront.CONTROLS.size() ? null
                    : new Found(null, radio, null, ItemStack.EMPTY, RadioFront.CONTROLS.get(place.control()));
        }
        if (level.getBlockEntity(place.rack()) instanceof StationBlockEntity station) {
            return place.bay() != 0 || place.control() < 0 || place.control() >= StationFront.CONTROLS.size() ? null
                    : new Found(null, null, station, ItemStack.EMPTY, StationFront.CONTROLS.get(place.control()));
        }
        if (!(level.getBlockEntity(place.rack()) instanceof RackBlockEntity rack)) return null;
        ItemStack stack = rack.moduleAt(place.bay());
        if (!(stack.getItem() instanceof RackModuleItem module)) return null;
        List<Control> controls = module.behaviour().controls();
        if (place.control() < 0 || place.control() >= controls.size()) return null;
        return new Found(rack, stack, controls.get(place.control()));
    }

    public static double valueOf(ItemStack stack, Control control) {
        if (control.link() != null) return control.link().read(stack);
        var values = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        if (!values.contains(control.key())) return control.start();
        var tag = values.copyTag();
        if (control.kind() == Control.Kind.SWITCH) return tag.getBoolean(control.key()) ? 1 : 0;
        return tag.getDouble(control.key());
    }

    public static boolean isOn(ItemStack stack, Control control) {
        return valueOf(stack, control) != 0;
    }

    public static boolean change(ItemStack stack, Control control, int steps) {
        if (steps == 0 || control.link() != null || control.kind() == Control.Kind.BUTTON) return false;
        if (control.kind() == Control.Kind.SWITCH) {
            boolean on = !isOn(stack, control);
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putBoolean(control.key(), on));
            return true;
        }
        double was = valueOf(stack, control), now = control.turned(was, steps);
        if (now == was) return false;
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putDouble(control.key(), now));
        return true;
    }

    public static boolean use(Level level, Place place, int steps, @Nullable Player player) {
        Found found = find(level, place);
        if (found == null || steps == 0) return false;
        Control control = found.control();
        if (found.station() != null) {
            if (!StationFront.linkOf(control).turn(found.station(), steps, player)) return false;
            if (control.pushes()) found.station().controlPressed(place.control());
        } else if (found.radio() != null) {
            if (!RadioFront.linkOf(control).turn(found.radio(), steps)) return false;
            if (control.kind() == Control.Kind.BUTTON) found.radio().controlPressed(place.control());
        } else if (control.link() != null) {
            if (!control.link().turn(found.rack(), place.bay(), steps, player)) return false;
            if (control.kind() == Control.Kind.BUTTON) found.rack().controlPressed(place.bay(), place.control());
        } else if (control.action() != null) {
            if (!control.action().press(new ControlAction.Press(found.rack(), place.bay(), player))) return false;
            found.rack().controlPressed(place.bay(), place.control());
        } else {
            if (!change(found.stack(), control, steps)) return false;
            found.rack().moduleChanged();
        }
        click(level, place.rack(), found);
        return true;
    }

    public static boolean write(Level level, Place place, String text, Player player) {
        Found found = find(level, place);
        if (found != null && found.station() != null) {
            if (found.control() != StationFront.NAME) return false;
            found.station().rename(clean(text, dev.openchannel.station.Station.NAME_LIMIT));
            click(level, place.rack(), found);
            return true;
        }
        if (found == null || found.rack() == null || !(found.control().link() instanceof LabelLink label)) return false;
        Component refusal = label.refusal(found.stack(), player.getUUID());
        if (refusal == null) refusal = label.write(found.rack(), place.bay(), clean(text, label.limit()));
        if (refusal != null) {
            refuse(player, refusal);
            return false;
        }
        click(level, place.rack(), found);
        return true;
    }

    private static String clean(String text, int limit) {
        String kept = StringUtil.filterText(text).strip();
        return kept.length() > limit ? kept.substring(0, limit).strip() : kept;
    }

    public static void refuse(@Nullable Player player, Component why) {
        if (player != null) player.displayClientMessage(why.copy().withStyle(ChatFormatting.RED), true);
    }

    private static void click(Level level, BlockPos at, Found found) {
        click(level, at.getCenter(), found.control(), found.value(), SoundSource.BLOCKS);
    }

    public static void click(Level level, Vec3 at, Control control, double value, SoundSource source) {
        SoundEvent sound = switch (control.kind()) {
            case BUTTON, LABEL, SCREEN, SLOT -> SoundEvents.STONE_BUTTON_CLICK_ON;
            case SWITCH, POWER, SELECTOR -> SoundEvents.LEVER_CLICK;
            case KNOB, WHEEL, SLIDER -> SoundEvents.COMPARATOR_CLICK;
        };
        float pitch = switch (control.kind()) {
            case BUTTON, LABEL, SCREEN, SLOT -> 1f;
            case SWITCH, POWER -> value != 0 ? 0.6f : 0.5f;
            case SELECTOR -> 0.5f + 0.1f * (float) control.fraction(value);
            case WHEEL -> 1.5f;
            case KNOB, SLIDER -> 1.2f + 0.6f * (float) control.fraction(value);
        };
        level.playSound(null, at.x, at.y, at.z, sound, source, control.turns() ? 0.15f : 0.3f, pitch);
    }

    private static Component describe(StationBlockEntity station, Control control) {
        if (control.typed()) return Component.translatable("message.openchannel.control_write", control.name());
        if (control.kind() == Control.Kind.POWER) {
            return Component.translatable("message.openchannel.control_value", control.name(), switched(station.isOn()));
        }
        String shown = StationFront.linkOf(control).show(station);
        return shown.isEmpty() ? Component.literal(control.name())
                : Component.translatable("message.openchannel.control_value", control.name(), shown);
    }

    public static Component describe(Found found, int bay) {
        if (found.station() != null) return describe(found.station(), found.control());
        if (found.radio() != null) {
            Control control = found.control();
            return Component.translatable("message.openchannel.control_value", control.name(),
                    control.kind() == Control.Kind.SWITCH ? switched(found.value() != 0)
                            : RadioFront.linkOf(control).show(found.radio()));
        }
        if (found.control().link() instanceof WheelLink link) {
            return Component.translatable("message.openchannel.control_value", found.control().name(),
                    found.rack().wheelsOf(bay).symbol(link.wheel()));
        }
        return describe(found.stack(), found.control());
    }

    private static Component switched(boolean on) {
        return Component.translatable(on ? "message.openchannel.control_on" : "message.openchannel.control_off");
    }

    public static Component describe(ItemStack stack, Control control) {
        return switch (control.kind()) {
            case SLOT -> Component.literal(control.name());
            case BUTTON -> control.link() == null ? Component.literal(control.name())
                    : Component.translatable("message.openchannel.control_value", control.name(), control.link().show(stack));
            case LABEL, SCREEN -> Component.translatable("message.openchannel.control_write", control.name());
            case SWITCH, POWER -> {
                String shown = control.link() == null ? "" : control.link().show(stack);
                yield Component.translatable("message.openchannel.control_value", control.name(),
                        shown.isEmpty() ? switched(isOn(stack, control)) : Component.literal(shown));
            }
            case KNOB, WHEEL, SLIDER, SELECTOR -> Component.translatable("message.openchannel.control_value", control.name(),
                    control.link() == null ? control.label().apply(valueOf(stack, control)) : control.link().show(stack));
        };
    }
}

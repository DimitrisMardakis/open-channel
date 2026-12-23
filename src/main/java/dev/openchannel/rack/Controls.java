package dev.openchannel.rack;

import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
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

    public record Found(RackBlockEntity rack, ItemStack stack, Control control) {}

    @Nullable
    public static Place at(Level level, BlockPos pos, Direction face, Vec3 hit) {
        if (!(level.getBlockEntity(pos) instanceof RackBlockEntity rack)) return null;
        Direction facing = rack.getBlockState().getValue(RackBlock.FACING);
        if (face != facing) return null;
        double fromTop = RackFace.fromTop(pos, hit);
        int bay = Math.clamp((int) Math.floor(fromTop / RackBays.PIXELS), 0, RackBays.COUNT - 1);
        int start = rack.moduleCovering(bay);
        if (start < 0 || !(rack.moduleAt(start).getItem() instanceof RackModuleItem module)) return null;
        Control control = module.behaviour().controlAt((float) RackFace.u(pos, facing, hit),
                (float) (fromTop - RackBays.PIXELS * start));
        return control == null ? null : new Place(pos, start, module.behaviour().controls().indexOf(control));
    }

    @Nullable
    public static Found find(Level level, Place place) {
        if (place.bay() < 0 || place.bay() >= RackBays.COUNT) return null;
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
        if (control.link() != null) {
            if (!control.link().turn(found.rack(), place.bay(), steps, player)) return false;
            if (control.kind() == Control.Kind.BUTTON) found.rack().controlPressed(place.bay(), place.control());
        } else if (control.action() != null) {
            if (!control.action().press(new ControlAction.Press(found.rack(), place.bay(), player))) return false;
            found.rack().controlPressed(place.bay(), place.control());
        } else {
            if (!change(found.stack(), control, steps)) return false;
            found.rack().moduleChanged();
        }
        click(level, place.rack(), found.stack(), control);
        return true;
    }

    public static boolean write(Level level, Place place, String text, Player player) {
        Found found = find(level, place);
        if (found == null || !(found.control().link() instanceof LabelLink label)) return false;
        Component refusal = label.refusal(found.stack(), player.getUUID());
        if (refusal == null) refusal = label.write(found.rack(), place.bay(), clean(text, label.limit()));
        if (refusal != null) {
            refuse(player, refusal);
            return false;
        }
        click(level, place.rack(), found.stack(), found.control());
        return true;
    }

    private static String clean(String text, int limit) {
        String kept = StringUtil.filterText(text).strip();
        return kept.length() > limit ? kept.substring(0, limit).strip() : kept;
    }

    public static void refuse(@Nullable Player player, Component why) {
        if (player != null) player.displayClientMessage(why.copy().withStyle(ChatFormatting.RED), true);
    }

    private static void click(Level level, BlockPos at, ItemStack stack, Control control) {
        SoundEvent sound = switch (control.kind()) {
            case BUTTON, LABEL -> SoundEvents.STONE_BUTTON_CLICK_ON;
            case SWITCH -> SoundEvents.LEVER_CLICK;
            case KNOB, WHEEL -> SoundEvents.COMPARATOR_CLICK;
        };
        float pitch = switch (control.kind()) {
            case BUTTON, LABEL -> 1f;
            case SWITCH -> isOn(stack, control) ? 0.6f : 0.5f;
            case WHEEL -> 1.5f;
            case KNOB -> 1.2f + 0.6f * (float) control.fraction(valueOf(stack, control));
        };
        level.playSound(null, at, sound, SoundSource.BLOCKS, control.turns() ? 0.15f : 0.3f, pitch);
    }

    public static Component describe(Found found, int bay) {
        if (found.control().link() instanceof WheelLink link) {
            return Component.translatable("message.openchannel.control_value", found.control().name(),
                    Integer.toString(found.rack().wheelsOf(bay).digit(link.wheel())));
        }
        return describe(found.stack(), found.control());
    }

    public static Component describe(ItemStack stack, Control control) {
        return switch (control.kind()) {
            case BUTTON -> control.link() == null ? Component.literal(control.name())
                    : Component.translatable("message.openchannel.control_value", control.name(), control.link().show(stack));
            case LABEL -> Component.translatable("message.openchannel.control_write", control.name());
            case SWITCH -> Component.translatable("message.openchannel.control_value", control.name(),
                    Component.translatable(isOn(stack, control) ? "message.openchannel.control_on"
                            : "message.openchannel.control_off"));
            case KNOB, WHEEL -> Component.translatable("message.openchannel.control_value", control.name(),
                    control.link() == null ? control.label().apply(valueOf(stack, control)) : control.link().show(stack));
        };
    }
}

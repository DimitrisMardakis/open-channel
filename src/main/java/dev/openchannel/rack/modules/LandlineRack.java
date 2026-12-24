package dev.openchannel.rack.modules;

import com.mojang.authlib.GameProfile;
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.Antenna;
import dev.openchannel.compat.PowerGridSupport;
import dev.openchannel.block.Landline;
import java.util.function.Predicate;
import dev.openchannel.block.AntennaBaseBlockEntity;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.ControlAction;
import dev.openchannel.rack.ControlLink;
import dev.openchannel.rack.Controls;
import dev.openchannel.rack.LabelLink;
import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.ModulePanel;
import dev.openchannel.rack.RackBays;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.Cables;
import dev.openchannel.rack.circuit.Wire;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class LandlineRack {
    private static final String TAG_BOUND = "bound";
    private static final String TAG_OWNER = "owner";
    private static final String TAG_TRUSTED = "trusted";
    private static final String TAG_TRUSTED_NAMES = "trusted_names";
    private static final String TAG_LOCKED = "locked";
    private static final String TAG_ANSWERS = "answers";
    public static final int NAME_LIMIT = AntennaStore.NAME_LIMIT;
    public static final int RF_IN = 0;
    public static final int RF_OUT = 0;
    public static final int COAX_IN = 1;
    public static final int COAX_OUT = 1;
    public static final int TEST = 2;
    public static final int SENDS = 2;
    public static final int RECEIVES = 4;
    public static final int FAULT = 8;
    public static final int PINGED = 16;
    private static final float SOCKETS_V = 8f;
    private static final float LAMPS_V = 10.6f;
    private static final float CONTROLS_V = 12.7f;
    private static final float[] COLUMNS = {3f, 6.3f, 9.7f, 13f};
    private static final ModuleBehaviour BEHAVIOUR = panel();

    public enum Result {
        DONE,
        NOT_LANDLINE_RACK,
        BASE_GONE,
        NOT_BOUND,
        LOCKED,
        NOT_YOURS
    }

    private record Unit(RackBlockEntity rack, ItemStack stack) {}

    @FunctionalInterface
    private interface BaseEdit {
        Result apply(AntennaStore store, BlockPos base);
    }

    private LandlineRack() {}

    public static ModuleBehaviour behaviour() {
        return BEHAVIOUR;
    }

    private static ModuleBehaviour panel() {
        return ModuleBehaviour.builder()
                .jack("RF", COLUMNS[0], SOCKETS_V)
                .jack("Coax", COLUMNS[3], SOCKETS_V)
                .jack("Test", 8f, SOCKETS_V)
                .label("Name", 8f, 1.9f, new NameLabel())
                .paper(8f, 6.15f, readout -> readout.isEmpty() ? readout : readout.subList(1, readout.size()))
                .lamp("Send", Lamp.Color.GREEN, COLUMNS[0], LAMPS_V, (stack, status) -> (status & SENDS) != 0)
                .lamp("Receive", Lamp.Color.GREEN, COLUMNS[1], LAMPS_V, (stack, status) -> (status & RECEIVES) != 0)
                .lamp("Fault", Lamp.Color.RED, COLUMNS[2], LAMPS_V, (stack, status) -> (status & FAULT) != 0)
                .lamp("Ping", Lamp.Color.AMBER, COLUMNS[3], LAMPS_V, (stack, status) -> (status & PINGED) != 0)
                .button("Page", COLUMNS[0], CONTROLS_V, press -> {
                    press.rack().nextPage(press.bay());
                    return true;
                })
                .button("Check", COLUMNS[1], CONTROLS_V, LandlineRack::check)
                .toggle("Lock", COLUMNS[2], CONTROLS_V, new OwnersSwitch(LandlineRack::locked, LandlineRack::setLocked))
                .toggle("Answer", COLUMNS[3], CONTROLS_V, new OwnersSwitch(LandlineRack::answers, LandlineRack::setAnswers))
                .surplus()
                .panel(LandlineRack::shown)
                .routing((port, in, config, out) -> {
                    if (port != TEST) out.emit(port == COAX_IN ? RF_OUT : COAX_OUT, in);
                })
                .unchained()
                .build();
    }

    private static ModulePanel.Shown shown(ServerLevel level, ModuleNode.Id id, ItemStack stack, int page) {
        TowerReading reading = TowerReading.of(level, id, stack);
        boolean pinged = level.getBlockEntity(id.rack()) instanceof RackBlockEntity rack && rack.pingLit();
        return new ModulePanel.Shown(Lamp.WORKING | (reading.role().sends() ? SENDS : 0)
                | (reading.role().receives() ? RECEIVES : 0) | (reading.warning() != null ? FAULT : 0)
                | (pinged ? PINGED : 0),
                reading.lines(page));
    }

    private static boolean check(ControlAction.Press press) {
        if (!(press.rack().getLevel() instanceof ServerLevel level)) return false;
        Component refusal = refusal(checkStructure(level, press.rack().getBlockPos(), press.bay()));
        if (refusal != null) Controls.refuse(press.player(), refusal);
        press.rack().refreshPanels();
        return true;
    }

    @Nullable
    private static Component refusal(Result result) {
        return switch (result) {
            case DONE, NOT_LANDLINE_RACK -> null;
            case BASE_GONE -> Component.translatable("message.openchannel.landline_rack_base_gone");
            case NOT_BOUND -> Component.translatable("message.openchannel.landline_rack_not_bound");
            case LOCKED -> Component.translatable("message.openchannel.antenna_locked");
            case NOT_YOURS -> Component.translatable("message.openchannel.antenna_not_yours");
        };
    }

    private static final class NameLabel implements LabelLink {
        @Override
        public int limit() {
            return NAME_LIMIT;
        }

        @Override
        public String text(List<Component> readout) {
            return readout.isEmpty() ? "" : readout.getFirst().getString();
        }

        @Override
        @Nullable
        public Component refusal(ItemStack stack, UUID player) {
            if (bound(stack) == null) return LandlineRack.refusal(Result.NOT_BOUND);
            return mayChange(stack, player) ? null : LandlineRack.refusal(Result.LOCKED);
        }

        @Override
        @Nullable
        public Component write(RackBlockEntity rack, int bay, String text) {
            if (!(rack.getLevel() instanceof ServerLevel level)) return null;
            Component refusal = LandlineRack.refusal(rename(level, rack.getBlockPos(), bay, text));
            rack.refreshPanels();
            return refusal;
        }
    }

    @FunctionalInterface
    private interface Flip {
        Result to(ServerLevel level, BlockPos rackAt, int bay, UUID player, boolean on);
    }

    private record OwnersSwitch(Predicate<ItemStack> on, Flip flip) implements ControlLink {
        @Override
        public double read(ItemStack stack) {
            return on.test(stack) ? 1 : 0;
        }

        @Override
        public String show(ItemStack stack) {
            return "";
        }

        @Override
        public boolean turn(RackBlockEntity rack, int bay, int steps, @Nullable Player player) {
            if (player == null || !(rack.getLevel() instanceof ServerLevel level)) return false;
            Component refusal = refusal(flip.to(level, rack.getBlockPos(), bay, player.getUUID(),
                    !on.test(rack.moduleAt(bay))));
            if (refusal != null) Controls.refuse(player, refusal);
            return refusal == null;
        }
    }

    public static Wire coaxWire(ModuleNode.Id rack, BlockPos base) {
        return Wire.of(Wire.End.of(rack, COAX_OUT), Wire.End.antennaAt(base));
    }

    public static Wire coaxWire(ModuleNode.Id rack, BlockPos base, Feeder tier) {
        return Wire.coax(Wire.End.of(rack, COAX_OUT), Wire.End.antennaAt(base), tier);
    }

    public static int coaxBlocks(Wire wire) {
        int blocks = -1;
        List<BlockPos> stops = wire.stops();
        for (int i = 1; i < stops.size(); i++) blocks += stops.get(i).distManhattan(stops.get(i - 1));
        return Math.max(0, blocks);
    }

    public static int coaxCables(Wire wire) {
        return Math.max(1, coaxBlocks(wire));
    }

    public static boolean onCoax(Wire wire, ModuleNode.Id rack) {
        return Cables.touches(wire, rack, behaviour().output(COAX_OUT));
    }

    public static boolean isLandlineRack(ItemStack stack) {
        return stack.is(ModItems.LANDLINE_RACK.get());
    }

    @Nullable
    private static Unit unitAt(ServerLevel level, BlockPos rackAt, int bay) {
        if (bay < 0 || bay >= RackBays.COUNT) return null;
        if (!(level.getBlockEntity(rackAt) instanceof RackBlockEntity rack)) return null;
        ItemStack stack = rack.moduleAt(bay);
        return isLandlineRack(stack) ? new Unit(rack, stack) : null;
    }

    @Nullable
    public static ItemStack unit(ServerLevel level, BlockPos rackAt, int bay) {
        Unit unit = unitAt(level, rackAt, bay);
        return unit == null ? null : unit.stack();
    }

    private static CompoundTag tagOf(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null ? new CompoundTag() : data.copyTag();
    }

    private static void store(ItemStack stack, CompoundTag tag) {
        if (tag.isEmpty()) stack.remove(DataComponents.CUSTOM_DATA);
        else stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    @Nullable
    public static BlockPos bound(ItemStack stack) {
        CompoundTag tag = tagOf(stack);
        return tag.contains(TAG_BOUND) ? BlockPos.of(tag.getLong(TAG_BOUND)) : null;
    }

    @Nullable
    public static UUID owner(ItemStack stack) {
        CompoundTag tag = tagOf(stack);
        return tag.hasUUID(TAG_OWNER) ? tag.getUUID(TAG_OWNER) : null;
    }

    public static Set<UUID> trusted(ItemStack stack) {
        CompoundTag tag = tagOf(stack);
        Set<UUID> out = new LinkedHashSet<>();
        for (Tag one : tag.getList(TAG_TRUSTED, Tag.TAG_INT_ARRAY)) out.add(NbtUtils.loadUUID(one));
        return out;
    }

    public static boolean locked(ItemStack stack) {
        return tagOf(stack).getBoolean(TAG_LOCKED);
    }

    public static boolean answers(ItemStack stack) {
        return tagOf(stack).getBoolean(TAG_ANSWERS);
    }

    public static boolean belongsTo(ItemStack stack, UUID player) {
        return player.equals(owner(stack)) || trusted(stack).contains(player);
    }

    public static boolean mayChange(ItemStack stack, UUID player) {
        CompoundTag tag = tagOf(stack);
        if (!tag.getBoolean(TAG_LOCKED) || !tag.hasUUID(TAG_OWNER)) return true;
        UUID owner = tag.getUUID(TAG_OWNER);
        if (owner.equals(player)) return true;
        for (Tag one : tag.getList(TAG_TRUSTED, Tag.TAG_INT_ARRAY)) {
            if (NbtUtils.loadUUID(one).equals(player)) return true;
        }
        return false;
    }

    public static void placedBy(ItemStack stack, UUID player) {
        if (!isLandlineRack(stack) || player.equals(owner(stack))) return;
        CompoundTag tag = tagOf(stack);
        if (tag.getBoolean(TAG_LOCKED) && tag.hasUUID(TAG_OWNER)) return;
        tag.putUUID(TAG_OWNER, player);
        tag.remove(TAG_TRUSTED);
        tag.remove(TAG_TRUSTED_NAMES);
        store(stack, tag);
    }

    public static void toggleTrusted(ItemStack stack, UUID player) {
        CompoundTag tag = tagOf(stack);
        Set<UUID> trusted = trusted(stack);
        if (!trusted.remove(player)) trusted.add(player);
        if (trusted.isEmpty()) {
            tag.remove(TAG_TRUSTED);
        } else {
            net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
            for (UUID one : trusted) list.add(NbtUtils.createUUID(one));
            tag.put(TAG_TRUSTED, list);
        }
        store(stack, tag);
    }

    public static Component share(ServerLevel level, BlockPos rackAt, int bay, UUID by, String name) {
        var online = level.getServer().getPlayerList().getPlayerByName(name);
        return share(level, rackAt, bay, by, name, online == null ? null : online.getGameProfile());
    }

    public static Component share(ServerLevel level, BlockPos rackAt, int bay, UUID by, String name,
                                  @Nullable GameProfile online) {
        Unit unit = unitAt(level, rackAt, bay);
        if (unit == null) return Component.empty();
        UUID owner = owner(unit.stack());
        if (owner == null) return sharing("nobodys", ChatFormatting.RED);
        if (!owner.equals(by)) return sharing("not_yours", ChatFormatting.RED);
        UUID known = online == null ? null : online.getId();
        String shown = online == null ? name : online.getName();
        if (known == null) {
            CompoundTag names = tagOf(unit.stack()).getCompound(TAG_TRUSTED_NAMES);
            for (UUID one : trusted(unit.stack())) {
                String kept = names.getString(one.toString());
                if (!kept.equalsIgnoreCase(name)) continue;
                known = one;
                shown = kept;
            }
        }
        if (known == null) return sharing("nobody", ChatFormatting.RED, name);
        if (known.equals(owner)) return sharing("yourself", ChatFormatting.RED);
        toggleTrusted(unit.stack(), known);
        boolean shared = trusted(unit.stack()).contains(known);
        CompoundTag tag = tagOf(unit.stack()), names = tag.getCompound(TAG_TRUSTED_NAMES);
        if (shared) names.putString(known.toString(), shown);
        else names.remove(known.toString());
        if (names.isEmpty()) tag.remove(TAG_TRUSTED_NAMES);
        else tag.put(TAG_TRUSTED_NAMES, names);
        store(unit.stack(), tag);
        unit.rack().moduleChanged();
        return sharing(shared ? "shared" : "stopped", ChatFormatting.GREEN, shown);
    }

    private static Component sharing(String key, ChatFormatting color, Object... with) {
        return Component.translatable("message.openchannel.share_" + key, with).withStyle(color);
    }

    public static Result setLocked(ServerLevel level, BlockPos rackAt, int bay, UUID player, boolean locked) {
        Unit unit = unitAt(level, rackAt, bay);
        if (unit == null) return Result.NOT_LANDLINE_RACK;
        UUID owner = owner(unit.stack());
        if (owner != null && !owner.equals(player)) return Result.NOT_YOURS;
        CompoundTag tag = tagOf(unit.stack());
        if (owner == null) tag.putUUID(TAG_OWNER, player);
        tag.putBoolean(TAG_LOCKED, locked);
        store(unit.stack(), tag);
        unit.rack().moduleChanged();
        return Result.DONE;
    }

    public static Result setAnswers(ServerLevel level, BlockPos rackAt, int bay, UUID player, boolean answers) {
        Unit unit = unitAt(level, rackAt, bay);
        if (unit == null) return Result.NOT_LANDLINE_RACK;
        if (!mayChange(unit.stack(), player)) return Result.LOCKED;
        CompoundTag tag = tagOf(unit.stack());
        tag.putBoolean(TAG_ANSWERS, answers);
        store(unit.stack(), tag);
        unit.rack().moduleChanged();
        return Result.DONE;
    }

    private static boolean takes(RackModuleStore store, BlockPos rackAt) {
        ItemStack stack = store.moduleAt(new ModuleNode.Id(rackAt, 0));
        return stack != null && isLandlineRack(stack) && store.siteOf(rackAt) != null;
    }

    private static boolean free(RackModuleStore store, BlockPos rackAt) {
        return takes(store, rackAt) && store.baseFedBy(store.siteOf(rackAt), new ModuleNode.Id(rackAt, 0)) == null;
    }

    @Nullable
    private static Landline.Reach reach(ServerLevel level, BlockPos base, Predicate<BlockPos> wanted) {
        Landline.Reach down = Landline.reach(level, base, wanted);
        if (down != null || !PowerGridSupport.isEnabled()) return down;
        BlockPos best = null;
        for (BlockPos at : PowerGridSupport.wiredTo(level, Set.of(base))) {
            if (wanted.test(at) && (best == null || at.compareTo(best) < 0)) best = at.immutable();
        }
        return best == null ? null : new Landline.Reach(best, Feeder.NONE, 0);
    }

    @Nullable
    public static Antenna.Cabled plugIn(ServerLevel level, BlockPos base) {
        RackModuleStore store = RackModuleStore.of(level);
        Wire laid = store.coaxAt(base);
        if (laid != null) {
            BlockPos at = laid.from().node().rack();
            return takes(store, at)
                    ? new Antenna.Cabled(store.siteOf(at), laid.coax(), coaxBlocks(laid)) : null;
        }
        RackModuleStore.Feed had = store.feedOf(base);
        BlockPos hadAt = had == null ? null : had.landlineRack().rack();
        Landline.Reach found = hadAt == null ? null
                : reach(level, base, at -> at.equals(hadAt) && takes(store, at));
        if (found == null) {
            if (hadAt != null) unplug(level, base, hadAt);
            found = reach(level, base, at -> free(store, at));
            if (found == null) return null;
            BlockPos at = found.at().immutable();
            store.addWire(store.siteOf(at), coaxWire(new ModuleNode.Id(at, 0), base.immutable()));
        }
        return new Antenna.Cabled(store.siteOf(found.at()), found.worst(), found.run());
    }

    private static void unplug(ServerLevel level, BlockPos base, BlockPos rackAt) {
        RackModuleStore.of(level).forgetAntenna(base);
        Landline.networkChangedAt(level, rackAt);
    }

    public static void setBound(ServerLevel level, BlockPos rackAt, int bay, @Nullable BlockPos base) {
        Unit unit = unitAt(level, rackAt, bay);
        if (unit == null) return;
        if (base == null) {
            unbind(unit.stack());
        } else {
            CompoundTag tag = tagOf(unit.stack());
            tag.putLong(TAG_BOUND, base.asLong());
            store(unit.stack(), tag);
        }
        unit.rack().moduleChanged();
    }

    public static void unbind(ItemStack stack) {
        CompoundTag tag = tagOf(stack);
        if (!tag.contains(TAG_BOUND)) return;
        tag.remove(TAG_BOUND);
        store(stack, tag);
    }

    private static Result editBound(ServerLevel level, BlockPos rackAt, int bay, BaseEdit edit) {
        Unit unit = unitAt(level, rackAt, bay);
        if (unit == null) return Result.NOT_LANDLINE_RACK;
        BlockPos base = bound(unit.stack());
        if (base == null) return Result.NOT_BOUND;
        AntennaStore store = AntennaStore.of(level);
        if (store.snapshotOf(base) == null) return Result.BASE_GONE;
        return edit.apply(store, base);
    }

    public static Result rename(ServerLevel level, BlockPos rackAt, int bay, String name) {
        return editBound(level, rackAt, bay, (store, base) -> {
            store.setAntennaName(base, name);
            return Result.DONE;
        });
    }

    public static Result checkStructure(ServerLevel level, BlockPos rackAt, int bay) {
        Unit unit = unitAt(level, rackAt, bay);
        if (unit == null) return Result.NOT_LANDLINE_RACK;
        BlockPos base = bound(unit.stack());
        if (base == null) return Result.NOT_BOUND;
        if (!(level.getBlockEntity(base) instanceof AntennaBaseBlockEntity antenna)) return Result.BASE_GONE;
        antenna.remeasure();
        return Result.DONE;
    }
}

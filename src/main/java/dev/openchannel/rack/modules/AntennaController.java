package dev.openchannel.rack.modules;

import dev.openchannel.block.AntennaBaseBlockEntity;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.RackBays;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.Wire;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.Frequency;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.AntennaMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

public final class AntennaController {
    private static final String TAG_BOUND = "bound";
    private static final String TAG_OWNER = "owner";
    private static final String TAG_TRUSTED = "trusted";
    private static final String TAG_KEY = "key";
    private static final String TAG_LOCKED = "locked";
    public static final int NAME_LIMIT = AntennaStore.NAME_LIMIT;
    public static final int KEY_LIMIT = AntennaStore.KEY_LIMIT;
    public static final int MOST_ENTRIES = AntennaStore.MOST_ENTRIES;
    public static final int RF_IN = 0;
    public static final int RF_OUT = 0;
    public static final int JACK_IN = 1;
    public static final int JACK_OUT = 1;

    public enum Result {
        DONE,
        NOT_CONTROLLER,
        NO_SITE,
        BASE_GONE,
        WRONG_SITE,
        BASE_TAKEN,
        NOT_BOUND,
        ALREADY_LISTED,
        FULL,
        LOCKED,
        NOT_YOURS
    }

    private record Unit(RackBlockEntity rack, ItemStack stack) {}

    @FunctionalInterface
    private interface BaseEdit {
        Result apply(AntennaStore store, BlockPos base);
    }

    private AntennaController() {}

    public static ModuleBehaviour behaviour() {
        return ModuleBehaviour.builder()
                .input("RF in", 3f, 3.5f)
                .output("RF out", 13f, 3.5f)
                .jack("Antenna", 8f, 3.5f)
                .routing((port, in, config, out) -> out.emit(port == JACK_IN ? RF_OUT : JACK_OUT, in))
                .build();
    }

    public static Wire jackWire(ModuleNode.Id controller, BlockPos base) {
        return Wire.of(Wire.End.of(controller, JACK_OUT), Wire.End.antennaAt(base));
    }

    public static boolean onJack(Wire wire, ModuleNode.Id controller) {
        return wire.from().equals(Wire.End.of(controller, JACK_OUT)) || wire.to().equals(Wire.End.of(controller, JACK_IN));
    }

    public static boolean isController(ItemStack stack) {
        return stack.is(ModItems.ANTENNA_CONTROLLER.get());
    }

    @Nullable
    private static Unit unitAt(ServerLevel level, BlockPos rackAt, int bay) {
        if (bay < 0 || bay >= RackBays.COUNT) return null;
        if (!(level.getBlockEntity(rackAt) instanceof RackBlockEntity rack)) return null;
        ItemStack stack = rack.moduleAt(bay);
        return isController(stack) ? new Unit(rack, stack) : null;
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

    public static String key(ItemStack stack) {
        return tagOf(stack).getString(TAG_KEY);
    }

    public static boolean locked(ItemStack stack) {
        return tagOf(stack).getBoolean(TAG_LOCKED);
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

    public static boolean claimIfUnowned(ItemStack stack, UUID player) {
        CompoundTag tag = tagOf(stack);
        if (tag.hasUUID(TAG_OWNER)) return false;
        tag.putUUID(TAG_OWNER, player);
        store(stack, tag);
        return true;
    }

    public static boolean claim(ServerLevel level, BlockPos rackAt, int bay, UUID player) {
        Unit unit = unitAt(level, rackAt, bay);
        if (unit == null) return false;
        if (!claimIfUnowned(unit.stack(), player)) return false;
        unit.rack().moduleChanged();
        return true;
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

    public static Result setKey(ServerLevel level, BlockPos rackAt, int bay, String key) {
        Unit unit = unitAt(level, rackAt, bay);
        if (unit == null) return Result.NOT_CONTROLLER;
        String cut = key.length() > KEY_LIMIT ? key.substring(0, KEY_LIMIT) : key;
        CompoundTag tag = tagOf(unit.stack());
        tag.putString(TAG_KEY, cut);
        store(unit.stack(), tag);
        unit.rack().moduleChanged();
        return Result.DONE;
    }

    public static Result setLocked(ServerLevel level, BlockPos rackAt, int bay, UUID player, boolean locked) {
        Unit unit = unitAt(level, rackAt, bay);
        if (unit == null) return Result.NOT_CONTROLLER;
        UUID owner = owner(unit.stack());
        if (owner != null && !owner.equals(player)) return Result.NOT_YOURS;
        CompoundTag tag = tagOf(unit.stack());
        tag.putBoolean(TAG_LOCKED, locked);
        store(unit.stack(), tag);
        unit.rack().moduleChanged();
        return Result.DONE;
    }

    @Nullable
    private static UUID siteOf(ServerLevel level, RackBlockEntity rack) {
        UUID site = rack.siteId();
        return site != null ? site : RackModuleStore.of(level).siteOf(rack.getBlockPos());
    }

    public static Result bind(ServerLevel level, BlockPos rackAt, int bay, BlockPos baseAt) {
        Unit unit = unitAt(level, rackAt, bay);
        if (unit == null) return Result.NOT_CONTROLLER;
        UUID site = siteOf(level, unit.rack());
        if (site == null) return Result.NO_SITE;
        AntennaStore.Snapshot base = AntennaStore.of(level).snapshotOf(baseAt);
        if (base == null) return Result.BASE_GONE;
        if (base.cabled() != null && !base.cabled().siteId().equals(site)) return Result.WRONG_SITE;
        for (RackModuleStore.Found found : RackModuleStore.of(level).installedOn(site)) {
            if (found.rackAt().equals(rackAt) && found.bay() == bay) continue;
            if (!isController(found.stack())) continue;
            if (baseAt.equals(bound(found.stack()))) return Result.BASE_TAKEN;
        }
        CompoundTag tag = tagOf(unit.stack());
        tag.putLong(TAG_BOUND, baseAt.asLong());
        store(unit.stack(), tag);
        unit.rack().moduleChanged();
        ModuleNode.Id id = new ModuleNode.Id(rackAt, bay);
        RackModuleStore modules = RackModuleStore.of(level);
        modules.removeWires(site, wire -> onJack(wire, id));
        modules.addWire(site, jackWire(id, baseAt));
        return Result.DONE;
    }

    public static void setBound(ServerLevel level, BlockPos rackAt, int bay, @Nullable BlockPos base) {
        Unit unit = unitAt(level, rackAt, bay);
        if (unit == null) return;
        CompoundTag tag = tagOf(unit.stack());
        if (base == null) tag.remove(TAG_BOUND);
        else tag.putLong(TAG_BOUND, base.asLong());
        store(unit.stack(), tag);
        unit.rack().moduleChanged();
    }

    public static Result clear(ServerLevel level, BlockPos rackAt, int bay) {
        Unit unit = unitAt(level, rackAt, bay);
        if (unit == null) return Result.NOT_CONTROLLER;
        CompoundTag tag = tagOf(unit.stack());
        if (!tag.contains(TAG_BOUND)) return Result.NOT_BOUND;
        tag.remove(TAG_BOUND);
        store(unit.stack(), tag);
        unit.rack().moduleChanged();
        UUID site = siteOf(level, unit.rack());
        ModuleNode.Id id = new ModuleNode.Id(rackAt, bay);
        if (site != null) RackModuleStore.of(level).removeWires(site, wire -> onJack(wire, id));
        return Result.DONE;
    }

    private static Result editBound(ServerLevel level, BlockPos rackAt, int bay, BaseEdit edit) {
        Unit unit = unitAt(level, rackAt, bay);
        if (unit == null) return Result.NOT_CONTROLLER;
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

    public static Result setMode(ServerLevel level, BlockPos rackAt, int bay, AntennaMode mode) {
        return editBound(level, rackAt, bay, (store, base) -> {
            store.setMode(base, mode);
            return Result.DONE;
        });
    }

    public static Result putFrequency(ServerLevel level, BlockPos rackAt, int bay, @Nullable Frequency replacing,
                                      Frequency now) {
        return editBound(level, rackAt, bay, (store, base) -> switch (store.put(base, replacing, now)) {
            case DONE -> Result.DONE;
            case ALREADY_LISTED -> Result.ALREADY_LISTED;
            case FULL -> Result.FULL;
        });
    }

    public static Result removeFrequency(ServerLevel level, BlockPos rackAt, int bay, Frequency frequency) {
        return editBound(level, rackAt, bay, (store, base) -> {
            store.removeEntry(base, frequency);
            return Result.DONE;
        });
    }

    public static Result blockFrequency(ServerLevel level, BlockPos rackAt, int bay, Frequency frequency,
                                        boolean blocked) {
        return editBound(level, rackAt, bay, (store, base) -> {
            store.setBlocked(base, frequency, blocked);
            return Result.DONE;
        });
    }

    public static Result setEverything(ServerLevel level, BlockPos rackAt, int bay, boolean everything) {
        return editBound(level, rackAt, bay, (store, base) -> {
            store.setPassesEverything(base, everything);
            return Result.DONE;
        });
    }

    public static Result checkStructure(ServerLevel level, BlockPos rackAt, int bay) {
        Unit unit = unitAt(level, rackAt, bay);
        if (unit == null) return Result.NOT_CONTROLLER;
        BlockPos base = bound(unit.stack());
        if (base == null) return Result.NOT_BOUND;
        if (!(level.getBlockEntity(base) instanceof AntennaBaseBlockEntity antenna)) return Result.BASE_GONE;
        antenna.remeasure();
        return Result.DONE;
    }
}

package dev.openchannel.rack.circuit;

import dev.openchannel.signal.Feeder;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.DyeColor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ExplicitWiring implements SiteWiring {
    public static final ExplicitWiring INSTANCE = new ExplicitWiring();
    private static final String TAG_WIRES = "wires";
    private static final String TAG_FROM = "from";
    private static final String TAG_TO = "to";
    private static final String TAG_RACK = "rack";
    private static final String TAG_BAY = "bay";
    private static final String TAG_PORT = "port";
    private static final String TAG_ANTENNA = "antenna";
    private static final String TAG_STATION = "station";
    private static final String TAG_COAX = "coax";
    private static final String TAG_OVER = "over";
    private static final String TAG_COLOUR = "colour";

    private ExplicitWiring() {}

    @Override
    public List<Wire> wire(Layout layout) {
        List<Wire> explicit = read(layout.wiring());
        Set<ModuleNode.Id> patched = new HashSet<>();
        for (Wire wire : explicit) {
            if (wire.from().module()) patched.add(wire.from().node());
            if (wire.to().module()) patched.add(wire.to().node());
        }
        List<ModuleNode> rest = new ArrayList<>();
        for (ModuleNode node : layout.nodes()) {
            if (!patched.contains(node.id()) && node.behaviour().chained()) rest.add(node);
        }
        List<Wire> out = new ArrayList<>(BayOrderWiring.INSTANCE.wire(
                new Layout(layout.site(), rest, new CompoundTag())));
        out.addAll(explicit);
        return out;
    }

    public static List<Wire> read(CompoundTag wiring) {
        List<Wire> out = new ArrayList<>();
        for (Tag raw : wiring.getList(TAG_WIRES, Tag.TAG_COMPOUND)) {
            CompoundTag one = (CompoundTag) raw;
            out.add(Wire.coax(readEnd(one.getCompound(TAG_FROM)), readEnd(one.getCompound(TAG_TO)),
                    Feeder.byId(one.getString(TAG_COAX)))
                    .over(Arrays.stream(one.getLongArray(TAG_OVER)).mapToObj(BlockPos::of).toList())
                    .coloured(DyeColor.byName(one.getString(TAG_COLOUR), null)));
        }
        return out;
    }

    public static CompoundTag write(List<Wire> wires) {
        CompoundTag tag = new CompoundTag();
        if (wires.isEmpty()) return tag;
        ListTag list = new ListTag();
        for (Wire wire : wires) {
            CompoundTag one = new CompoundTag();
            one.put(TAG_FROM, writeEnd(wire.from()));
            one.put(TAG_TO, writeEnd(wire.to()));
            if (wire.isCoax()) one.putString(TAG_COAX, wire.coax().id());
            if (!wire.over().isEmpty()) one.putLongArray(TAG_OVER, wire.over().stream().map(BlockPos::asLong).toList());
            if (wire.colour() != null) one.putString(TAG_COLOUR, wire.colour().getName());
            list.add(one);
        }
        tag.put(TAG_WIRES, list);
        return tag;
    }

    public static boolean touches(Wire wire, ModuleNode.Id node) {
        return node.equals(wire.from().node()) || node.equals(wire.to().node());
    }

    private static Wire.End readEnd(CompoundTag tag) {
        if (tag.contains(TAG_ANTENNA)) return Wire.End.antennaAt(BlockPos.of(tag.getLong(TAG_ANTENNA)));
        if (tag.contains(TAG_STATION)) return Wire.End.stationAt(BlockPos.of(tag.getLong(TAG_STATION)));
        if (!tag.contains(TAG_RACK)) return Wire.End.SITE;
        return Wire.End.of(new ModuleNode.Id(BlockPos.of(tag.getLong(TAG_RACK)), tag.getInt(TAG_BAY)),
                tag.getInt(TAG_PORT));
    }

    private static CompoundTag writeEnd(Wire.End end) {
        CompoundTag tag = new CompoundTag();
        if (end.isAntenna()) {
            tag.putLong(TAG_ANTENNA, end.antenna().asLong());
            return tag;
        }
        if (end.isStation()) {
            tag.putLong(TAG_STATION, end.station().asLong());
            return tag;
        }
        if (end.site()) return tag;
        tag.putLong(TAG_RACK, end.node().rack().asLong());
        tag.putInt(TAG_BAY, end.node().bay());
        tag.putInt(TAG_PORT, end.port());
        return tag;
    }
}

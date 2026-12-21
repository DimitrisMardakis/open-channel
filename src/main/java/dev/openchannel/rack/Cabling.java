package dev.openchannel.rack;

import dev.openchannel.block.AntennaBaseBlock;
import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.circuit.Cables;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.Wire;
import dev.openchannel.rack.modules.AntennaController;
import dev.openchannel.rack.modules.AntennaTunerModule;
import dev.openchannel.rack.modules.Diplexer;
import dev.openchannel.rack.modules.Receiver;
import dev.openchannel.rack.modules.Transmitter;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.station.StationBlock;
import dev.openchannel.station.StationBlockEntity;
import dev.openchannel.station.StationStore;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class Cabling {
    private static final String TAG_RACK = "rack";
    private static final String TAG_BAY = "bay";
    private static final String TAG_PORT = "port";
    private static final String TAG_BASE = "base";
    private static final String TAG_STATION = "station";

    public sealed interface Plug permits ModulePort, Base, Station {}

    public record ModulePort(ModuleNode.Id node, int port) implements Plug {}

    public record Base(BlockPos at) implements Plug {
        public Base {
            at = at.immutable();
        }
    }

    public record Station(BlockPos at) implements Plug {
        public Station {
            at = at.immutable();
        }
    }

    public enum Result {
        DONE, SAME_PLUG, SAME_MODULE, NO_PORT, NO_SITE, WRONG_SITE, PORT_IN_USE, WRONG_WAY, TWO_BASES, BASE_GONE,
        BASE_TAKEN, NOT_TRANSMITTER, TUNER_SIDES, RECEIVER_SIDES, DIPLEXER_SIDES
    }

    private static boolean jack(Resolved end, int index) {
        return end.port().type() == Port.Type.JACK && end.port().out() == index;
    }

    private static boolean controllerRf(Resolved end) {
        return AntennaController.isController(end.stack()) && jack(end, AntennaController.RF_OUT);
    }

    private static boolean controllerAntenna(Resolved end) {
        return AntennaController.isController(end.stack()) && jack(end, AntennaController.JACK_OUT);
    }

    private static boolean transmitterAudioIn(Resolved end) {
        return Transmitter.isTransmitter(end.stack()) && end.port().takesIn() && end.port().in() == Transmitter.AUDIO_IN;
    }

    private static boolean transmitterRf(Resolved end) {
        return Transmitter.isTransmitter(end.stack()) && end.port().sendsOut() && end.port().out() == Transmitter.RF_OUT;
    }

    private static boolean receiverRf(Resolved end) {
        return Receiver.isReceiver(end.stack()) && end.port().takesIn() && end.port().in() == Receiver.RF_IN;
    }

    private static boolean diplexerBranch(Resolved end) {
        return Diplexer.isDiplexer(end.stack()) && end.port().type() == Port.Type.JACK
                && Diplexer.isBranch(end.port().out());
    }

    private static boolean receiverFits(Resolved receiver, Resolved other) {
        if (receiverRf(receiver)) return controllerRf(other) || diplexerBranch(other);
        return other.port().takesIn();
    }

    private static boolean diplexerFits(Resolved diplexer, Resolved other) {
        if (diplexerBranch(diplexer)) return transmitterRf(other) || receiverRf(other);
        return controllerRf(other);
    }

    private static boolean tunerSide(Resolved end, int jack) {
        return AntennaTunerModule.isTuner(end.stack()) && end.port().type() == Port.Type.JACK
                && end.port().out() == jack;
    }

    private record Resolved(ModulePort plug, Port port, ItemStack stack, @Nullable UUID site) {}

    private Cabling() {}

    @Nullable
    public static Plug plugAt(Level level, BlockPos pos, Direction face, Vec3 hit) {
        if (level.getBlockState(pos).getBlock() instanceof AntennaBaseBlock) return new Base(pos);
        if (level.getBlockState(pos).getBlock() instanceof StationBlock) return new Station(pos);
        if (!(level.getBlockEntity(pos) instanceof RackBlockEntity rack)) return null;
        Direction facing = rack.getBlockState().getValue(RackBlock.FACING);
        if (face != facing) return null;
        double fromTop = RackFace.fromTop(pos, hit);
        int bay = Math.clamp((int) Math.floor(fromTop / RackBays.PIXELS), 0, RackBays.COUNT - 1);
        int start = rack.moduleCovering(bay);
        if (start < 0 || !(rack.moduleAt(start).getItem() instanceof RackModuleItem module)) return null;
        Port port = module.behaviour().portAt((float) RackFace.u(pos, facing, hit),
                (float) (fromTop - RackBays.PIXELS * start));
        if (port == null) return null;
        return new ModulePort(new ModuleNode.Id(pos, start), module.behaviour().indexOf(port));
    }

    @Nullable
    private static Resolved resolve(ServerLevel level, ModulePort plug) {
        ItemStack stack = RackModuleStore.of(level).moduleAt(plug.node());
        if (stack == null || !(stack.getItem() instanceof RackModuleItem module)) return null;
        List<Port> ports = module.behaviour().ports();
        if (plug.port() < 0 || plug.port() >= ports.size()) return null;
        return new Resolved(plug, ports.get(plug.port()), stack, siteOf(level, plug.node().rack()));
    }

    @Nullable
    private static UUID siteOf(ServerLevel level, BlockPos rackAt) {
        if (level.getBlockEntity(rackAt) instanceof RackBlockEntity rack && rack.siteId() != null) return rack.siteId();
        return RackModuleStore.of(level).siteOf(rackAt);
    }

    private static boolean onPort(Wire wire, ModuleNode.Id node, Port port) {
        return Cables.touches(wire, node, port);
    }

    private static boolean occupied(ServerLevel level, RackModuleStore store, UUID site, Resolved end) {
        if (transmitterAudioIn(end) && Transmitter.feeding(level, end.plug().node()) != null) {
            return true;
        }
        for (Wire wire : store.wiresOf(site)) {
            if (onPort(wire, end.plug().node(), end.port())) return true;
        }
        return false;
    }

    public static Result connect(ServerLevel level, Plug first, Plug second) {
        if (first.equals(second)) return Result.SAME_PLUG;
        if (first instanceof Station || second instanceof Station) return fromStation(level, first, second);
        if (first instanceof Base && second instanceof Base) return Result.TWO_BASES;
        ModulePort modulePlug = (ModulePort) (first instanceof ModulePort ? first : second);
        Plug other = first instanceof ModulePort ? second : first;
        Resolved a = resolve(level, modulePlug);
        if (a == null) return Result.NO_PORT;
        if (a.site() == null) return Result.NO_SITE;
        RackModuleStore store = RackModuleStore.of(level);
        if (occupied(level, store, a.site(), a)) return Result.PORT_IN_USE;
        if (other instanceof Base base) {
            if (tunerSide(a, AntennaTunerModule.LINE)) return Result.TUNER_SIDES;
            if (Receiver.isReceiver(a.stack())) return Result.RECEIVER_SIDES;
            if (Diplexer.isDiplexer(a.stack())) return Result.DIPLEXER_SIDES;
            return toBase(level, store, a, base.at());
        }
        Resolved b = resolve(level, (ModulePort) other);
        if (b == null) return Result.NO_PORT;
        if (tunerSide(a, AntennaTunerModule.ANTENNA) || tunerSide(b, AntennaTunerModule.ANTENNA)) {
            return Result.TUNER_SIDES;
        }
        if (a.plug().node().equals(b.plug().node())) return Result.SAME_MODULE;
        if (Receiver.isReceiver(a.stack()) && !receiverFits(a, b)) return Result.RECEIVER_SIDES;
        if (Receiver.isReceiver(b.stack()) && !receiverFits(b, a)) return Result.RECEIVER_SIDES;
        if (Diplexer.isDiplexer(a.stack()) && !diplexerFits(a, b)) return Result.DIPLEXER_SIDES;
        if (Diplexer.isDiplexer(b.stack()) && !diplexerFits(b, a)) return Result.DIPLEXER_SIDES;
        if (!a.site().equals(b.site())) return Result.WRONG_SITE;
        if (occupied(level, store, a.site(), b)) return Result.PORT_IN_USE;
        Wire wire = between(a, b);
        if (wire == null) return Result.WRONG_WAY;
        store.addWire(a.site(), wire);
        return Result.DONE;
    }

    @Nullable
    private static Wire between(Resolved first, Resolved second) {
        Port p = first.port(), q = second.port();
        boolean forward = p.type() == Port.Type.OUT || (p.type() == Port.Type.JACK && q.takesIn());
        boolean backward = q.type() == Port.Type.OUT || (q.type() == Port.Type.JACK && p.takesIn());
        if (forward && q.takesIn()) {
            return Wire.of(Wire.End.of(first.plug().node(), p.out()), Wire.End.of(second.plug().node(), q.in()));
        }
        if (backward && p.takesIn()) {
            return Wire.of(Wire.End.of(second.plug().node(), q.out()), Wire.End.of(first.plug().node(), p.in()));
        }
        return null;
    }

    private static Result fromStation(ServerLevel level, Plug first, Plug second) {
        Station station = (Station) (first instanceof Station ? first : second);
        Plug other = first instanceof Station ? second : first;
        if (!(other instanceof ModulePort port)) return Result.NOT_TRANSMITTER;
        if (!(level.getBlockEntity(station.at()) instanceof StationBlockEntity studio)) return Result.NO_PORT;
        Resolved end = resolve(level, port);
        if (end == null) return Result.NO_PORT;
        if (!end.port().takesIn()) return Result.WRONG_WAY;
        if (studio.siteId() == null || end.site() == null) return Result.NO_SITE;
        if (!studio.siteId().equals(end.site())) return Result.WRONG_SITE;
        RackModuleStore store = RackModuleStore.of(level);
        if (studio.transmitter() != null) return Result.PORT_IN_USE;
        for (Wire wire : store.wiresOf(end.site())) {
            if (wire.fromStation(station.at())) return Result.PORT_IN_USE;
        }
        if (occupied(level, store, end.site(), end)) return Result.PORT_IN_USE;
        store.addWire(end.site(), Wire.of(Wire.End.stationAt(station.at()), Wire.End.of(port.node(), end.port().in())));
        return Result.DONE;
    }

    private static void stopFeeding(ServerLevel level, ModuleNode.Id transmitter) {
        UUID fed = Transmitter.feeding(level, transmitter);
        if (fed == null) return;
        dev.openchannel.station.Station station = StationStore.of(level.getServer()).get(fed);
        if (station != null) StationBlockEntity.feedTransmitter(level.getServer(), station, null);
    }

    private static Result toBase(ServerLevel level, RackModuleStore store, Resolved end, BlockPos base) {
        AntennaStore.Snapshot antenna = AntennaStore.of(level).snapshotOf(base);
        if (antenna == null) return Result.BASE_GONE;
        ModuleNode.Id node = end.plug().node();
        boolean controllerJack = controllerAntenna(end);
        boolean feeds = controllerJack || tunerSide(end, AntennaTunerModule.ANTENNA);
        if (antenna.cabled() == null ? !feeds : !antenna.cabled().siteId().equals(end.site())) {
            return Result.WRONG_SITE;
        }
        if (feeds && store.feedOf(base) != null) return Result.BASE_TAKEN;
        if (controllerJack) {
            return switch (AntennaController.bind(level, node.rack(), node.bay(), base)) {
                case DONE -> Result.DONE;
                case BASE_TAKEN -> Result.BASE_TAKEN;
                case WRONG_SITE -> Result.WRONG_SITE;
                case BASE_GONE -> Result.BASE_GONE;
                case NO_SITE -> Result.NO_SITE;
                default -> Result.NO_PORT;
            };
        }
        Wire.End antennaEnd = Wire.End.antennaAt(base);
        Wire wire = end.port().sendsOut()
                ? Wire.of(Wire.End.of(node, end.port().out()), antennaEnd)
                : Wire.of(antennaEnd, Wire.End.of(node, end.port().in()));
        store.addWire(end.site(), wire);
        return Result.DONE;
    }

    public static int unplug(ServerLevel level, Plug plug) {
        RackModuleStore store = RackModuleStore.of(level);
        if (plug instanceof Station station) {
            if (!(level.getBlockEntity(station.at()) instanceof StationBlockEntity studio)) return 0;
            int removed = studio.siteId() == null ? 0
                    : remove(store, studio.siteId(), wire -> wire.fromStation(station.at()));
            if (removed == 0 && Transmitter.clearSource(studio) == Transmitter.Result.DONE) removed = 1;
            return removed;
        }
        if (plug instanceof ModulePort port) {
            Resolved end = resolve(level, port);
            if (end == null || end.site() == null) return 0;
            ModuleNode.Id node = port.node();
            if (transmitterAudioIn(end)) {
                int removed = remove(store, end.site(), wire -> onPort(wire, node, end.port()));
                if (removed > 0) return removed;
                if (Transmitter.feeding(level, node) != null) {
                    stopFeeding(level, node);
                    return 1;
                }
                return 0;
            }
            if (controllerAntenna(end)) {
                return AntennaController.clear(level, node.rack(), node.bay()) == AntennaController.Result.DONE ? 1 : 0;
            }
            return remove(store, end.site(), wire -> onPort(wire, node, end.port()));
        }
        BlockPos base = ((Base) plug).at();
        AntennaStore.Snapshot antenna = AntennaStore.of(level).snapshotOf(base);
        if (antenna == null || antenna.cabled() == null) return 0;
        UUID site = antenna.cabled().siteId();
        int count = 0;
        for (Wire wire : store.wiresOf(site)) {
            if (!wire.touchesAntenna(base)) continue;
            ModuleNode.Id node = wire.from().module() ? wire.from().node() : wire.to().node();
            ItemStack stack = node == null ? null : store.moduleAt(node);
            if (stack != null && AntennaController.isController(stack) && AntennaController.onJack(wire, node)) {
                AntennaController.clear(level, node.rack(), node.bay());
                count++;
            }
        }
        return count + remove(store, site, wire -> wire.touchesAntenna(base));
    }

    private static int remove(RackModuleStore store, UUID site, java.util.function.Predicate<Wire> which) {
        List<Wire> matching = new ArrayList<>();
        for (Wire wire : store.wiresOf(site)) {
            if (which.test(wire)) matching.add(wire);
        }
        if (!matching.isEmpty()) store.removeWires(site, matching::contains);
        return matching.size();
    }

    public static CompoundTag write(Plug plug) {
        CompoundTag tag = new CompoundTag();
        if (plug instanceof ModulePort port) {
            tag.putLong(TAG_RACK, port.node().rack().asLong());
            tag.putInt(TAG_BAY, port.node().bay());
            tag.putInt(TAG_PORT, port.port());
        } else if (plug instanceof Station station) {
            tag.putLong(TAG_STATION, station.at().asLong());
        } else {
            tag.putLong(TAG_BASE, ((Base) plug).at().asLong());
        }
        return tag;
    }

    @Nullable
    public static Plug read(CompoundTag tag) {
        if (tag.contains(TAG_BASE)) return new Base(BlockPos.of(tag.getLong(TAG_BASE)));
        if (tag.contains(TAG_STATION)) return new Station(BlockPos.of(tag.getLong(TAG_STATION)));
        if (!tag.contains(TAG_RACK)) return null;
        return new ModulePort(new ModuleNode.Id(BlockPos.of(tag.getLong(TAG_RACK)), tag.getInt(TAG_BAY)),
                tag.getInt(TAG_PORT));
    }

    public static String describe(Level level, Plug plug) {
        if (plug instanceof Station station) {
            if (level.getBlockEntity(station.at()) instanceof StationBlockEntity studio && !studio.stationName().isBlank()) {
                return "station " + studio.stationName();
            }
            BlockPos at = station.at();
            return "radio station " + at.getX() + " " + at.getY() + " " + at.getZ();
        }
        if (plug instanceof Base base) {
            BlockPos at = base.at();
            return "antenna base " + at.getX() + " " + at.getY() + " " + at.getZ();
        }
        ModulePort port = (ModulePort) plug;
        String name = "port " + (port.port() + 1);
        if (level.getBlockEntity(port.node().rack()) instanceof RackBlockEntity rack
                && rack.moduleAt(port.node().bay()).getItem() instanceof RackModuleItem module
                && port.port() < module.behaviour().ports().size()) {
            Port found = module.behaviour().ports().get(port.port());
            if (!found.name().isBlank()) name = found.name();
            return rack.moduleAt(port.node().bay()).getHoverName().getString() + " " + name;
        }
        return name;
    }
}

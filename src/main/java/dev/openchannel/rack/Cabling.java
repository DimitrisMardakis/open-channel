package dev.openchannel.rack;

import dev.openchannel.block.AntennaBaseBlock;
import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.cable.AnchorRows;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.rack.circuit.Cables;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.Wire;
import dev.openchannel.block.AntennaBaseBlockEntity;
import dev.openchannel.rack.modules.LandlineRack;
import dev.openchannel.rack.modules.AntennaTunerModule;
import dev.openchannel.rack.modules.Combiner;
import dev.openchannel.rack.modules.Diplexer;
import dev.openchannel.rack.modules.Duplexer;
import dev.openchannel.rack.modules.FullBlockRack;
import dev.openchannel.rack.modules.LinkTester;
import dev.openchannel.rack.modules.Receiver;
import dev.openchannel.rack.modules.Scrambler;
import dev.openchannel.rack.modules.Cipher;
import dev.openchannel.rack.modules.Rsa;
import dev.openchannel.rack.modules.Interceptor;
import dev.openchannel.rack.modules.Transmitter;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.Feeder;
import dev.openchannel.station.StationBlock;
import dev.openchannel.station.StationBlockEntity;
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
        DONE, SAME_PLUG, SAME_MODULE, NO_PORT, WRONG_SITE, PORT_IN_USE, WRONG_WAY, COAX_ONLY,
        NOT_TRANSMITTER, TOO_LONG, TOO_MANY_RACKS, TUNER_SIDES, RECEIVER_SIDES, DIPLEXER_SIDES, DUPLEXER_SIDES,
        COMBINER_SIDES, SCRAMBLER_SIDES, SPLITTER_SIDES, SPLITTER_IN, TEST_SOCKET, TWO_DIPLEXERS, COAX_SIDES, COAX_TOO_LONG, COAX_NOT_ENOUGH, ANCHOR_FULL
    }

    private static boolean jack(Resolved end, int index) {
        return end.port().type() == Port.Type.JACK && end.port().out() == index;
    }

    private static boolean landlineRackRf(Resolved end) {
        return LandlineRack.isLandlineRack(end.stack()) && jack(end, LandlineRack.RF_OUT);
    }

    private static boolean landlineRackCoax(Resolved end) {
        return LandlineRack.isLandlineRack(end.stack()) && jack(end, LandlineRack.COAX_OUT);
    }

    private static boolean testSocket(Resolved end) {
        return LandlineRack.isLandlineRack(end.stack()) && jack(end, LandlineRack.TEST);
    }

    private static boolean forTests(Resolved end) {
        return testSocket(end) || LinkTester.isTester(end.stack());
    }

    private static boolean joinsTester(Resolved tester, Resolved socket) {
        return LinkTester.isTester(tester.stack()) && testSocket(socket);
    }

    private static boolean transmitterRf(Resolved end) {
        return Transmitter.isTransmitter(end.stack()) && end.port().sendsOut() && end.port().out() == Transmitter.RF_OUT;
    }

    private static boolean receiverRf(Resolved end) {
        return Receiver.isReceiver(end.stack()) && end.port().takesIn() && end.port().in() == Receiver.RF_IN;
    }

    private static boolean receiverAudio(Resolved end) {
        return Receiver.isReceiver(end.stack()) && !receiverRf(end);
    }

    private static boolean diplexerBranch(Resolved end) {
        return Diplexer.isDiplexer(end.stack()) && end.port().type() == Port.Type.JACK
                && Diplexer.isBranch(end.port().out());
    }

    private static boolean receiverFits(Resolved receiver, Resolved other) {
        if (receiverRf(receiver)) {
            return landlineRackRf(other) || diplexerBranch(other) || tunerSide(other, AntennaTunerModule.LINE)
                    || Duplexer.isDuplexer(other.stack()) && jack(other, Duplexer.RX);
        }
        return other.port().takesIn();
    }

    private static boolean diplexerFits(Resolved diplexer, Resolved other) {
        if (diplexerBranch(diplexer)) {
            return transmitterRf(other) || receiverRf(other) || tunerSide(other, AntennaTunerModule.ANTENNA)
                    || combinerAntenna(other) || duplexerAntenna(other);
        }
        return landlineRackRf(other) || tunerSide(other, AntennaTunerModule.LINE);
    }

    private static boolean duplexerFits(Resolved duplexer, Resolved other) {
        if (jack(duplexer, Duplexer.TX)) return transmitterRf(other);
        if (jack(duplexer, Duplexer.RX)) return receiverRf(other);
        return landlineRackRf(other) || tunerSide(other, AntennaTunerModule.LINE) || diplexerBranch(other);
    }

    private static boolean combinerFits(Resolved combiner, Resolved other) {
        if (!combinerAntenna(combiner)) return transmitterRf(other);
        return landlineRackRf(other) || tunerSide(other, AntennaTunerModule.LINE) || diplexerBranch(other);
    }

    private static boolean combinerAntenna(Resolved end) {
        return Combiner.isCombiner(end.stack()) && jack(end, Combiner.ANTENNA);
    }

    private static boolean duplexerAntenna(Resolved end) {
        return Duplexer.isDuplexer(end.stack()) && jack(end, Duplexer.ANTENNA);
    }

    private static boolean onBranch(Resolved a, Resolved b) {
        return (combinerAntenna(a) || duplexerAntenna(a)) && diplexerBranch(b)
                || (combinerAntenna(b) || duplexerAntenna(b)) && diplexerBranch(a);
    }

    private static boolean splitterOut(Resolved end) {
        return FullBlockRack.isSplitter(end.stack()) && !jack(end, FullBlockRack.IN);
    }

    private static boolean sharesTower(ItemStack stack) {
        return Diplexer.isDiplexer(stack) || Duplexer.isDuplexer(stack) || Combiner.isCombiner(stack);
    }

    private static boolean carriesSound(Resolved end) {
        return !transmitterRf(end) && !receiverRf(end) && !landlineRackRf(end) && !sharesTower(end.stack())
                && !AntennaTunerModule.isTuner(end.stack());
    }

    private static boolean tunerSide(Resolved end, int jack) {
        return AntennaTunerModule.isTuner(end.stack()) && end.port().type() == Port.Type.JACK
                && end.port().out() == jack;
    }

    private static boolean tunerFits(Resolved tuner, Resolved other) {
        if (tunerSide(tuner, AntennaTunerModule.ANTENNA)) return landlineRackRf(other) || diplexerBranch(other);
        return !landlineRackRf(other) && !AntennaTunerModule.isTuner(other.stack());
    }

    private static boolean joinsDiplexers(RackModuleStore store, Resolved tuner, Resolved other) {
        if (!AntennaTunerModule.isTuner(tuner.stack()) || !Diplexer.isDiplexer(other.stack())) return false;
        ModuleNode.Id node = tuner.plug().node();
        Port far = AntennaTunerModule.behaviour().output(tunerSide(tuner, AntennaTunerModule.LINE)
                ? AntennaTunerModule.ANTENNA : AntennaTunerModule.LINE);
        return store.anyWire(wire -> {
            if (!onPort(wire, node, far)) return false;
            ModuleNode.Id beyond = Cables.otherEnd(wire, node, far, store::behaviourOf).node();
            ItemStack stack = beyond == null ? null : store.moduleAt(beyond);
            return stack != null && Diplexer.isDiplexer(stack);
        });
    }

    private record Resolved(ModulePort plug, Port port, ItemStack stack, @Nullable UUID site) {}

    private Cabling() {}

    @Nullable
    public static Plug plugAt(Level level, BlockPos pos, Direction face, Vec3 hit) {
        if (level.getBlockState(pos).getBlock() instanceof AntennaBaseBlock) return new Base(pos);
        if (level.getBlockState(pos).getBlock() instanceof StationBlock) {
            return face == RackFace.socketSide(level.getBlockState(pos).getValue(StationBlock.FACING)) ? new Station(pos) : null;
        }
        if (!(level.getBlockEntity(pos) instanceof RackBlockEntity rack)) return null;
        if (face != RackFace.socketSide(rack.getBlockState().getValue(RackBlock.FACING))) return null;
        double fromTop = RackFace.fromTop(pos, hit);
        int bay = Math.clamp((int) Math.floor(fromTop / RackBays.PIXELS), 0, RackBays.COUNT - 1);
        int start = rack.moduleCovering(bay);
        if (start < 0 || !(rack.moduleAt(start).getItem() instanceof RackModuleItem module)) return null;
        Port port = module.behaviour().portAt((float) RackFace.u(pos, face, hit),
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

    public static boolean exists(ServerLevel level, Plug plug) {
        return switch (plug) {
            case ModulePort port -> resolve(level, port) != null;
            case Base base -> level.getBlockEntity(base.at()) instanceof AntennaBaseBlockEntity;
            case Station station -> level.getBlockEntity(station.at()) instanceof StationBlockEntity;
        };
    }

    private static boolean onPort(Wire wire, ModuleNode.Id node, Port port) {
        return Cables.touches(wire, node, port);
    }

    private static boolean reaches(List<BlockPos> stops) {
        double length = 0;
        for (int i = 1; i < stops.size(); i++) length += Math.sqrt(stops.get(i).distSqr(stops.get(i - 1)));
        return length <= OpenChannelConfig.patchCableBlocks() + 1.0e-6;
    }

    private static boolean anchorsTake(RackModuleStore store, Wire wire) {
        for (BlockPos anchor : wire.over()) {
            List<Wire> there = new ArrayList<>(store.wiresOver(anchor));
            there.add(wire);
            if (!AnchorRows.fits(there)) return false;
        }
        return true;
    }

    private static boolean occupied(RackModuleStore store, Resolved end) {
        return store.anyWire(wire -> onPort(wire, end.plug().node(), end.port()));
    }

    public static Result connect(ServerLevel level, Plug first, Plug second) {
        return connect(level, first, List.of(), second);
    }

    public static Result connect(ServerLevel level, Plug first, List<BlockPos> over, Plug second) {
        if (first.equals(second)) return Result.SAME_PLUG;
        if (first instanceof Station || second instanceof Station) return fromStation(level, first, over, second);
        if (first instanceof Base || second instanceof Base) return Result.COAX_ONLY;
        Resolved a = resolve(level, (ModulePort) first), b = resolve(level, (ModulePort) second);
        if (a == null || b == null) return Result.NO_PORT;
        if (landlineRackCoax(a) || landlineRackCoax(b)) return Result.COAX_ONLY;
        if (forTests(a) || forTests(b)) {
            if (!joinsTester(a, b) && !joinsTester(b, a)) return Result.TEST_SOCKET;
        }
        RackModuleStore store = RackModuleStore.of(level);
        if (occupied(store, a)) return Result.PORT_IN_USE;
        if (a.plug().node().equals(b.plug().node())) return Result.SAME_MODULE;
        if ((Scrambler.isScrambler(a.stack()) || Cipher.isCipher(a.stack()) || Rsa.isRsa(a.stack())
                || Interceptor.isInterceptor(a.stack())) && !carriesSound(b)
                || (Scrambler.isScrambler(b.stack()) || Cipher.isCipher(b.stack()) || Rsa.isRsa(b.stack())
                        || Interceptor.isInterceptor(b.stack()))
                && !carriesSound(a)) {
            return Result.SCRAMBLER_SIDES;
        }
        if (sharesTower(a.stack()) && sharesTower(b.stack()) && !onBranch(a, b)) return Result.TWO_DIPLEXERS;
        if (Duplexer.isDuplexer(a.stack()) && !duplexerFits(a, b)) return Result.DUPLEXER_SIDES;
        if (Duplexer.isDuplexer(b.stack()) && !duplexerFits(b, a)) return Result.DUPLEXER_SIDES;
        if (Combiner.isCombiner(a.stack()) && !combinerFits(a, b)) return Result.COMBINER_SIDES;
        if (Combiner.isCombiner(b.stack()) && !combinerFits(b, a)) return Result.COMBINER_SIDES;
        if (transmitterRf(a) && splitterOut(b) || transmitterRf(b) && splitterOut(a)) return Result.SPLITTER_SIDES;
        if (receiverAudio(a) && splitterOut(b) || receiverAudio(b) && splitterOut(a)) return Result.SPLITTER_IN;
        if (AntennaTunerModule.isTuner(a.stack()) && !tunerFits(a, b)) return Result.TUNER_SIDES;
        if (AntennaTunerModule.isTuner(b.stack()) && !tunerFits(b, a)) return Result.TUNER_SIDES;
        if (Receiver.isReceiver(a.stack()) && !receiverFits(a, b)) return Result.RECEIVER_SIDES;
        if (Receiver.isReceiver(b.stack()) && !receiverFits(b, a)) return Result.RECEIVER_SIDES;
        if (Diplexer.isDiplexer(a.stack()) && !diplexerFits(a, b)) return Result.DIPLEXER_SIDES;
        if (Diplexer.isDiplexer(b.stack()) && !diplexerFits(b, a)) return Result.DIPLEXER_SIDES;
        if (joinsDiplexers(store, a, b) || joinsDiplexers(store, b, a)) return Result.TWO_DIPLEXERS;
        if (a.site() != null && b.site() != null && !a.site().equals(b.site())) return Result.WRONG_SITE;
        if (occupied(store, b)) return Result.PORT_IN_USE;
        Wire wire = between(a, b);
        if (wire == null) return Result.WRONG_WAY;
        wire = wire.over(wire.from().node().equals(a.plug().node()) ? over : over.reversed());
        BlockPos rackA = a.plug().node().rack(), rackB = b.plug().node().rack();
        if (!reaches(wire.stops())) return Result.TOO_LONG;
        if (!anchorsTake(store, wire)) return Result.ANCHOR_FULL;
        UUID site = a.site() != null ? a.site() : b.site();
        if (site != null && (a.site() == null || b.site() == null)
                && !store.hasRoomFor(site, a.site() == null ? rackA : rackB)) {
            return Result.TOO_MANY_RACKS;
        }
        store.addWire(site, wire);
        return Result.DONE;
    }

    public static Result layCoax(ServerLevel level, Plug first, Plug second, Feeder tier, int cables) {
        return layCoax(level, first, List.of(), second, tier, cables);
    }

    @Nullable
    private static Wire coaxBetween(Plug first, List<BlockPos> over, Plug second, Feeder tier) {
        if (first instanceof ModulePort port && second instanceof Base base) {
            return LandlineRack.coaxWire(port.node(), base.at(), tier).over(over);
        }
        return first instanceof Base && second instanceof ModulePort
                ? coaxBetween(second, over.reversed(), first, tier) : null;
    }

    public static Result layCoax(ServerLevel level, Plug first, List<BlockPos> over, Plug second, Feeder tier,
                                 int cables) {
        if (first.equals(second)) return Result.SAME_PLUG;
        Wire wire = coaxBetween(first, over, second, tier);
        if (wire == null) return Result.COAX_SIDES;
        Base base = first instanceof Base one ? one : (Base) second;
        ModulePort port = first instanceof ModulePort one ? one : (ModulePort) second;
        if (LandlineRack.coaxBlocks(wire) > Antenna.Cabled.MOST_RUN_BLOCKS) return Result.COAX_TOO_LONG;
        Resolved jack = resolve(level, port);
        if (jack == null || !(level.getBlockEntity(base.at()) instanceof AntennaBaseBlockEntity)) return Result.NO_PORT;
        if (!landlineRackCoax(jack)) return Result.COAX_SIDES;
        RackModuleStore store = RackModuleStore.of(level);
        if (occupied(store, jack) || store.anyWire(other -> other.touchesAntenna(base.at()))) {
            return Result.PORT_IN_USE;
        }
        if (!anchorsTake(store, wire)) return Result.ANCHOR_FULL;
        if (cables < LandlineRack.coaxCables(wire)) return Result.COAX_NOT_ENOUGH;
        store.addWire(jack.site(), wire);
        return Result.DONE;
    }

    public static int coaxCables(Plug first, List<BlockPos> over, Plug second) {
        Wire wire = coaxBetween(first, over, second, Feeder.THIN);
        return wire == null ? 0 : LandlineRack.coaxCables(wire);
    }

    public record Coax(Feeder tier, int cables) {}

    public static Coax unplugCoax(ServerLevel level, Plug plug) {
        RackModuleStore store = RackModuleStore.of(level);
        Coax[] pulled = {new Coax(Feeder.NONE, 0)};
        store.removeEverywhere(wire -> {
            boolean here = wire.isCoax() && (plug instanceof Base base ? wire.touchesAntenna(base.at())
                    : plug instanceof ModulePort port && coaxJackAt(level, port) && LandlineRack.onCoax(wire, port.node()));
            if (here) pulled[0] = new Coax(wire.coax(), LandlineRack.coaxCables(wire));
            return here;
        });
        return pulled[0];
    }

    private static boolean coaxJackAt(ServerLevel level, ModulePort port) {
        Resolved end = resolve(level, port);
        return end != null && landlineRackCoax(end);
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

    private static Result fromStation(ServerLevel level, Plug first, List<BlockPos> over, Plug second) {
        Station station = (Station) (first instanceof Station ? first : second);
        Plug other = first instanceof Station ? second : first;
        if (!(other instanceof ModulePort port)) return Result.NOT_TRANSMITTER;
        if (!(level.getBlockEntity(station.at()) instanceof StationBlockEntity)) return Result.NO_PORT;
        Resolved end = resolve(level, port);
        if (end == null) return Result.NO_PORT;
        if (!end.port().takesIn()) return Result.WRONG_WAY;
        if (forTests(end)) return Result.TEST_SOCKET;
        if (Combiner.isCombiner(end.stack())) return Result.COMBINER_SIDES;
        if (splitterOut(end)) return Result.SPLITTER_IN;
        RackModuleStore store = RackModuleStore.of(level);
        if (store.anyWire(had -> had.fromStation(station.at()))) return Result.PORT_IN_USE;
        if (occupied(store, end)) return Result.PORT_IN_USE;
        Wire wire = Wire.of(Wire.End.stationAt(station.at()), Wire.End.of(port.node(), end.port().in()))
                .over(first instanceof Station ? over : over.reversed());
        if (!reaches(wire.stops())) return Result.TOO_LONG;
        if (!anchorsTake(store, wire)) return Result.ANCHOR_FULL;
        store.addWire(end.site(), wire);
        return Result.DONE;
    }

    public static int unplug(ServerLevel level, Plug plug) {
        RackModuleStore store = RackModuleStore.of(level);
        if (plug instanceof Station station) {
            return store.removeEverywhere(wire -> wire.fromStation(station.at()));
        }
        if (plug instanceof ModulePort port) {
            Resolved end = resolve(level, port);
            if (end == null) return 0;
            ModuleNode.Id node = port.node();
            if (landlineRackCoax(end)) return 0;
            return store.removeEverywhere(wire -> onPort(wire, node, end.port()));
        }
        return 0;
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

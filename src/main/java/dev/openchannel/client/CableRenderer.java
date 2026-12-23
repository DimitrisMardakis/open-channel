package dev.openchannel.client;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.CableAnchorBlock;
import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.cable.AnchorRows;
import dev.openchannel.cable.CableCrowd;
import dev.openchannel.cable.CableRoute;
import dev.openchannel.cable.CableSocket;
import dev.openchannel.cable.CableEnds;
import dev.openchannel.cable.CablePath;
import dev.openchannel.cable.CableSpace;
import dev.openchannel.rack.Port;
import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.RackModuleItem;
import dev.openchannel.rack.circuit.Wire;
import dev.openchannel.signal.Feeder;
import dev.openchannel.station.StationBlockEntity;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.thread.ProcessorMailbox;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.AddSectionGeometryEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentLinkedQueue;

public final class CableRenderer {
    private static final double MOST_BLOCKS = 64;
    private static final int LOOKS_PER_TICK = 4;
    private static final int LOOK_AGAIN_TICKS = 10;

    private enum Look {
        PATCH("block/cable_black", Feeder.NONE),
        THIN("block/test_cable_thin", Feeder.THIN),
        SHIELDED("block/test_cable_shielded", Feeder.SHIELDED),
        HARDLINE("block/test_cable_hardline", Feeder.HARDLINE);

        private final ResourceLocation texture;
        private final double half;

        Look(String texture, Feeder coax) {
            this.texture = OpenChannel.id(texture);
            this.half = AnchorRows.pixels(coax) / 32.0;
        }

        private static Look of(Feeder coax) {
            return switch (coax) {
                case NONE -> PATCH;
                case THIN -> THIN;
                case SHIELDED -> SHIELDED;
                case HARDLINE -> HARDLINE;
            };
        }
    }

    private static final class Cable {
        private final Wire wire;
        private final Look look;
        @Nullable
        private CableRoute route;
        private long fingerprint;
        private long job;
        private boolean crowded;
        private boolean drawing;
        private long lookedAt = -LOOK_AGAIN_TICKS;
        @Nullable
        private SectionPos lowest;
        @Nullable
        private SectionPos highest;
        private List<Vec3> path = List.of();
        private Map<Long, CableMesh.Piece> pieces = Map.of();

        private Cable(Wire wire) {
            this.wire = wire;
            this.look = Look.of(wire.coax());
        }

        private boolean passes(SectionPos at) {
            return lowest != null && highest != null
                    && at.x() >= lowest.x() && at.y() >= lowest.y() && at.z() >= lowest.z()
                    && at.x() <= highest.x() && at.y() <= highest.y() && at.z() <= highest.z();
        }
    }

    private record Drawn(Cable cable, CableRoute route, List<Vec3> path, Map<Long, CableMesh.Piece> pieces) {}

    private record Laid(List<Vec3> path, double half, AABB around) {}

    private static final double NEAR = 0.75;

    private static final Set<BlockEntity> ENDS = new HashSet<>();
    private static final Map<Wire, Cable> CABLES = new HashMap<>();
    private static final Set<Cable> STALE = new TreeSet<>(Comparator.comparing(cable -> cable.wire, Wire.ORDER));
    private static final Map<BlockPos, Map<Wire, AnchorRows.Spot>> ANCHORS = new HashMap<>();
    private static final Map<Wire, Laid> LAID = new TreeMap<>(Wire.ORDER);
    private static final ProcessorMailbox<Runnable> LAYING =
            ProcessorMailbox.create(Util.backgroundExecutor(), "openchannel-cables");
    private static final Map<Long, List<Cable>> BY_SECTION = new HashMap<>();
    private static final Queue<Drawn> DRAWN = new ConcurrentLinkedQueue<>();
    @Nullable
    private static ClientLevel shown;
    private static boolean endsChanged;
    private static long ticks;
    private static long jobs;

    private CableRenderer() {}

    public static void register() {
        CableEnds.listener = CableRenderer::endChanged;
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> tick());
        NeoForge.EVENT_BUS.addListener(AddSectionGeometryEvent.class, CableRenderer::addTo);
    }

    private static void endChanged(BlockEntity end) {
        if (end.isRemoved()) ENDS.remove(end);
        else ENDS.add(end);
        endsChanged = true;
    }

    private static void tick() {
        ClientLevel level = Minecraft.getInstance().level;
        ticks++;
        if (level != shown) {
            CABLES.clear();
            STALE.clear();
            BY_SECTION.clear();
            DRAWN.clear();
            ANCHORS.clear();
            LAYING.tell(LAID::clear);
            ENDS.removeIf(end -> end.getLevel() != level);
            shown = level;
            endsChanged = true;
        }
        if (level == null) return;
        if (endsChanged) {
            endsChanged = false;
            gather(level);
        }
        for (Drawn drawn = DRAWN.poll(); drawn != null; drawn = DRAWN.poll()) show(drawn);
        if (!STALE.isEmpty()) lookAtStale(level);
    }

    private static void gather(ClientLevel level) {
        Set<Wire> wires = new HashSet<>();
        Set<BlockPos> wiredStations = new HashSet<>();
        for (BlockEntity end : ENDS) {
            if (!(end instanceof RackBlockEntity rack)) continue;
            for (Wire wire : rack.clientWires()) {
                if (!keptBy(rack, wire)) continue;
                wires.add(wire);
                if (wire.from().isStation()) wiredStations.add(wire.from().station());
            }
        }
        for (BlockEntity end : ENDS) {
            if (end instanceof StationBlockEntity station && station.transmitter() != null
                    && !wiredStations.contains(station.getBlockPos())) {
                wires.add(Wire.of(Wire.End.stationAt(station.getBlockPos()), Wire.End.of(station.transmitter(), 0)));
            }
        }
        for (Wire gone : List.copyOf(CABLES.keySet())) if (!wires.contains(gone)) drop(CABLES.remove(gone));
        Map<BlockPos, List<Wire>> over = new HashMap<>();
        for (Wire wire : wires) for (BlockPos at : wire.over()) over.computeIfAbsent(at, one -> new ArrayList<>()).add(wire);
        ANCHORS.clear();
        over.forEach((at, there) -> ANCHORS.put(at, AnchorRows.spots(there)));
        for (Wire wire : wires) {
            Cable cable = CABLES.computeIfAbsent(wire, Cable::new);
            CableRoute route = route(level, wire);
            if (route == null) {
                lift(cable);
                cable.route = null;
            } else if (!route.equals(cable.route)) {
                STALE.add(cable);
            }
        }
    }

    @Nullable
    private static CableRoute route(ClientLevel level, Wire wire) {
        CableSocket start = socket(level, wire, true), end = socket(level, wire, false);
        if (start == null || end == null) return null;
        List<Vec3> holds = new ArrayList<>();
        for (BlockPos at : wire.over()) {
            BlockState anchor = level.getBlockState(at);
            Map<Wire, AnchorRows.Spot> spots = ANCHORS.getOrDefault(at, Map.of());
            AnchorRows.Spot spot = spots.get(wire);
            if (spot == null || !(anchor.getBlock() instanceof CableAnchorBlock)) continue;
            holds.add(AnchorRows.hold(at, anchor.getValue(CableAnchorBlock.FACING), spots.keySet(), spot));
        }
        return new CableRoute(start, holds, end);
    }

    private static boolean keptBy(RackBlockEntity rack, Wire wire) {
        BlockPos here = rack.getBlockPos();
        if (wire.isLandline()) return false;
        if (wire.from().module()) {
            return wire.from().node().rack().equals(here) && (wire.to().module() || wire.to().isAntenna());
        }
        return wire.from().isStation() && wire.to().module() && wire.to().node().rack().equals(here);
    }

    private static void lookAtStale(ClientLevel level) {
        int looks = 0;
        List<Cable> done = new ArrayList<>();
        for (Cable cable : STALE) {
            if (looks >= LOOKS_PER_TICK) break;
            if (cable.drawing || ticks - cable.lookedAt < LOOK_AGAIN_TICKS) continue;
            done.add(cable);
            looks++;
            cable.lookedAt = ticks;
            lookAt(level, cable);
        }
        done.forEach(STALE::remove);
    }

    private static void lookAt(ClientLevel level, Cable cable) {
        CableRoute route = route(level, cable.wire);
        if (route == null || !route.start().at().closerThan(route.end().at(), MOST_BLOCKS)) return;
        CableSpace space = CableSpace.around(level, route.stops());
        if (route.equals(cable.route) && space.fingerprint() == cable.fingerprint && !cable.crowded) return;
        cable.route = route;
        cable.crowded = false;
        cable.job = ++jobs;
        cable.fingerprint = space.fingerprint();
        cable.lowest = SectionPos.of(space.lowest());
        cable.highest = SectionPos.of(space.highest());
        cable.drawing = true;
        double half = cable.look.half;
        AABB around = AABB.encapsulatingFullBlocks(space.lowest(), space.highest());
        LAYING.tell(() -> {
            List<Vec3> path = List.of();
            Map<Long, CableMesh.Piece> pieces = Map.of();
            try {
                CableCrowd crowd = new CableCrowd(route.stops());
                LAID.forEach((wire, laid) -> {
                    if (Wire.ORDER.compare(wire, cable.wire) < 0 && laid.around.intersects(around)) {
                        crowd.add(laid.path, laid.half);
                    }
                });
                path = CablePath.build(space, route, half, crowd);
                LAID.put(cable.wire, new Laid(path, half, around(path)));
                pieces = CableMesh.of(path, half);
            } catch (RuntimeException failed) {
                OpenChannel.LOGGER.error("Could not draw the cable from {} to {}", route.start().at(), route.end().at(), failed);
            }
            DRAWN.add(new Drawn(cable, route, path, pieces));
        });
    }

    private static void show(Drawn drawn) {
        Cable cable = drawn.cable();
        cable.drawing = false;
        if (CABLES.get(cable.wire) != cable) return;
        if (!drawn.route().equals(cable.route)) return;
        if (drawn.path().equals(cable.path)) return;
        makeRoom(cable, cable.path);
        makeRoom(cable, drawn.path());
        hide(cable);
        cable.path = drawn.path();
        cable.pieces = drawn.pieces();
        for (long section : cable.pieces.keySet()) {
            BY_SECTION.computeIfAbsent(section, at -> new ArrayList<>()).add(cable);
            redraw(section);
        }
    }

    private static AABB around(List<Vec3> path) {
        AABB all = AABB.ofSize(path.getFirst(), 0, 0, 0);
        for (Vec3 at : path) all = all.minmax(AABB.ofSize(at, 0, 0, 0));
        return all.inflate(NEAR);
    }

    private static void makeRoom(Cable moved, List<Vec3> path) {
        if (path.isEmpty()) return;
        AABB around = around(path);
        for (Cable cable : CABLES.values()) {
            if (cable.job >= moved.job || cable.path.isEmpty() || Wire.ORDER.compare(cable.wire, moved.wire) <= 0) continue;
            if (!around.intersects(around(cable.path))) continue;
            cable.crowded = true;
            STALE.add(cable);
        }
    }

    private static void lift(Cable cable) {
        cable.job = ++jobs;
        LAYING.tell(() -> LAID.remove(cable.wire));
        makeRoom(cable, cable.path);
        hide(cable);
    }

    private static void hide(Cable cable) {
        for (long section : cable.pieces.keySet()) {
            List<Cable> here = BY_SECTION.get(section);
            if (here != null && here.remove(cable) && here.isEmpty()) BY_SECTION.remove(section);
            redraw(section);
        }
        cable.pieces = Map.of();
        cable.path = List.of();
    }

    private static void drop(Cable cable) {
        STALE.remove(cable);
        lift(cable);
    }

    private static void redraw(long section) {
        Minecraft.getInstance().levelRenderer.setSectionDirty(SectionPos.x(section), SectionPos.y(section),
                SectionPos.z(section));
    }

    private static void addTo(AddSectionGeometryEvent event) {
        if (CABLES.isEmpty() || event.getLevel() != shown) return;
        SectionPos at = SectionPos.of(event.getSectionOrigin());
        for (Cable cable : CABLES.values()) if (cable.passes(at)) STALE.add(cable);
        long section = at.asLong();
        List<Cable> here = BY_SECTION.get(section);
        if (here == null) return;
        for (Cable cable : here) {
            CableMesh.Piece piece = cable.pieces.get(section);
            TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                    .apply(cable.look.texture);
            event.addRenderer(context -> piece.draw(context, sprite));
        }
    }

    @Nullable
    private static CableSocket socket(Level level, Wire wire, boolean leaving) {
        Wire.End end = leaving ? wire.from() : wire.to(), other = leaving ? wire.to() : wire.from();
        if (end.module()) return portAnchor(level, end, leaving);
        BlockPos at = end.antenna();
        if (end.isStation()) return stationPort(level, end.station());
        BlockPos toward = other.module() ? other.node().rack() : null;
        if (toward != null && !wire.over().isEmpty()) toward = leaving ? wire.over().getFirst() : wire.over().getLast();
        return at == null || toward == null ? null : socketAnchor(at, socketSide(level, at, toward));
    }

    @Nullable
    private static CableSocket portAnchor(Level level, Wire.End end, boolean leaving) {
        if (!(level.getBlockEntity(end.node().rack()) instanceof RackBlockEntity rack)) return null;
        if (!(rack.moduleAt(end.node().bay()).getItem() instanceof RackModuleItem module)) return null;
        Port port = leaving ? module.behaviour().output(end.port()) : module.behaviour().input(end.port());
        if (port == null) return null;
        Direction side = RackFace.socketSide(rack.getBlockState().getValue(RackBlock.FACING));
        return new CableSocket(RackFace.portPoint(rack.getBlockPos(), side, end.node().bay(), port, 0), side);
    }

    @Nullable
    private static CableSocket stationPort(Level level, BlockPos at) {
        if (!(level.getBlockEntity(at) instanceof StationBlockEntity station)) return null;
        Direction side = RackFace.socketSide(station.facing());
        return new CableSocket(RackFace.point(at, side, dev.openchannel.station.StationFront.PORT_U,
                dev.openchannel.station.StationFront.PORT_V, 0), side);
    }

    private static CableSocket socketAnchor(BlockPos at, Direction side) {
        return new CableSocket(new Vec3(at.getX() + 0.5 + side.getStepX() * 0.5, at.getY() + 0.375,
                at.getZ() + 0.5 + side.getStepZ() * 0.5), side);
    }

    private static Direction socketSide(Level level, BlockPos at, BlockPos toward) {
        Direction first = toward.getZ() > at.getZ() ? Direction.SOUTH : Direction.NORTH;
        Direction third = toward.getX() < at.getX() ? Direction.WEST : Direction.EAST;
        for (Direction side : List.of(first, first.getOpposite(), third, third.getOpposite())) {
            BlockPos beside = at.relative(side);
            if (!level.getBlockState(beside).isSolidRender(level, beside)) return side;
        }
        return first;
    }
}

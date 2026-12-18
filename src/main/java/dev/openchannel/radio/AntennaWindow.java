package dev.openchannel.radio;

import net.minecraft.world.phys.Vec3;
import dev.openchannel.block.PanelAim;
import dev.openchannel.block.AntennaBlockEntity;
import dev.openchannel.block.AntennaMast;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.Relay;
import dev.openchannel.signal.SignalModel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class AntennaWindow {
    private static final int REFRESH_TICKS = 20;

    private static final double FOLLOW_BLOCKS = 1.0;

    private record Watch(BlockPos at, @Nullable Vec3 where) {}

    private static final Map<UUID, Watch> WATCHING = new java.util.HashMap<>();

    private AntennaWindow() {}

    public static void open(ServerPlayer player, AntennaBlockEntity antenna) {
        BlockPos at = antenna.getBlockPos().immutable();
        WATCHING.put(player.getUUID(), new Watch(at,
                dev.openchannel.world.BlockAnchors.current().worldPosition(player.serverLevel(), at)));
        send(player, antenna);
    }

    public static void close(UUID player) {
        WATCHING.remove(player);
    }

    public static void send(ServerPlayer player, AntennaBlockEntity antenna) {
        AntennaView view = viewOf(player, antenna);
        if (view != null) PacketDistributor.sendToPlayer(player, view);
    }

    public static void refresh(ServerLevel level, BlockPos at) {
        if (WATCHING.isEmpty()) return;
        for (Map.Entry<UUID, Watch> watching : WATCHING.entrySet()) {
            if (!watching.getValue().at().equals(at)) continue;
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(watching.getKey());
            if (player != null && level.getBlockEntity(at) instanceof AntennaBlockEntity antenna) {
                send(player, antenna);
            }
        }
    }

    public static void tick(net.minecraft.server.MinecraftServer server) {
        if (WATCHING.isEmpty() || server.getTickCount() % REFRESH_TICKS != 0) return;
        List<UUID> gone = new ArrayList<>();
        for (Map.Entry<UUID, Watch> watching : WATCHING.entrySet()) {
            ServerPlayer player = server.getPlayerList().getPlayer(watching.getKey());
            if (player == null) {
                gone.add(watching.getKey());
                continue;
            }
            Watch watch = follow(player.serverLevel(), watching.getValue());
            watching.setValue(watch);
            AntennaView view = viewOf(player, player.serverLevel().getBlockEntity(watch.at())
                    instanceof AntennaBlockEntity antenna ? antenna : null, watch.at());
            if (view != null) PacketDistributor.sendToPlayer(player, view);
        }
        gone.forEach(WATCHING::remove);
    }

    private static Watch follow(ServerLevel level, Watch watch) {
        dev.openchannel.world.BlockAnchor anchor = dev.openchannel.world.BlockAnchors.current();
        if (level.getBlockEntity(watch.at()) instanceof AntennaBlockEntity) {
            Vec3 where = anchor.worldPosition(level, watch.at());
            return where == null ? watch : new Watch(watch.at(), where);
        }
        if (watch.where() == null) return watch;
        BlockPos moved = AntennaStore.of(level).nearestTo(level, watch.where(), FOLLOW_BLOCKS);
        if (moved == null || !(level.getBlockEntity(moved) instanceof AntennaBlockEntity)) return watch;
        return new Watch(moved.immutable(), anchor.worldPosition(level, moved));
    }

    @Nullable
    private static AntennaView viewOf(ServerPlayer player, AntennaBlockEntity antenna) {
        return viewOf(player, antenna, antenna.getBlockPos());
    }

    @Nullable
    private static AntennaView viewOf(ServerPlayer player, @Nullable AntennaBlockEntity antenna, BlockPos at) {
        SignalModel signal = OpenChannelConfig.signalModel();
        if (antenna == null) {
            return new AntennaView(at, "", dev.openchannel.signal.AntennaMode.OFF, 0, Feeder.NONE, 0, 0, 0,
                    List.of(), List.of(), false, false, "", false, false, false, false, false, AntennaView.Structure.GONE, -1, 0, 0, 0, 0, false,
                    AntennaView.Power.NONE, 0,
                    List.of(),
                    List.of());
        }
        ServerLevel level = player.serverLevel();
        AntennaMast.Measure mast = AntennaMast.measure(level, at);
        AntennaView.Structure structure = mast.counted() == 0 ? AntennaView.Structure.NO_MAST
                : mast.held() ? AntennaView.Structure.GOOD
                : AntennaView.Structure.NEEDS_STAY;

        List<AntennaView.Neighbour> neighbours = new ArrayList<>();
        UUID id = AntennaStore.of(level).idAt(at);
        Relay built = RadioNetwork.snapshot().relays().get(level.dimension());
        Antenna self = null;
        if (id != null && built != null) {
            for (Relay.Neighbour one : built.inReach(id)) {
                if (neighbours.size() >= AntennaView.MAX_NEIGHBOURS) break;
                neighbours.add(new AntennaView.Neighbour(one.id(), one.name(), one.mode(), one.mastBlocks(),
                        one.distanceBlocks(), one.quality()));
            }
            for (Antenna one : built.antennas()) {
                if (one.id().equals(id)) self = one;
            }
            if (self != null && !self.panels().isEmpty()) {
                couldBeAimedAt(self, built.antennas(), signal, java.util.Set.copyOf(antenna.aims()), neighbours);
            }
        }
        List<AntennaView.Aim> aims = self == null ? List.of() : aimsOf(level, at, self, antenna, signal);

        double feedline = antenna.feeder().lossDb(antenna.mastBlocks());
        double gain = Antenna.gainOf(antenna.mastBlocks()) - feedline
                - (antenna.cabled() == null ? 0.0 : antenna.cabled().lossDb())
                - (antenna.duplexed() ? Antenna.DUPLEXER_DB : 0.0);
        int siteRacks = -1, siteWired = 0, siteListen = 0, siteTransmit = 0, siteStations = 0;
        if (antenna.cabled() != null) {
            siteRacks = dev.openchannel.block.MainframeBlock.racksFor(level,
                    dev.openchannel.block.MainframeBlock.positionOf(antenna.cabled().siteId()));
            siteWired = AntennaStore.of(level).wiredTo(antenna.cabled().siteId());
            siteListen = AntennaStore.of(level).wiredTo(antenna.cabled().siteId(),
                    dev.openchannel.signal.AntennaMode.LISTENING);
            siteTransmit = AntennaStore.of(level).wiredTo(antenna.cabled().siteId(),
                    dev.openchannel.signal.AntennaMode.TRANSMITTING);
            siteStations = dev.openchannel.station.StationStore.of(level.getServer())
                    .wiredTo(antenna.cabled().siteId());
        }
        AntennaView.Power power = powerOf(level, antenna);
        boolean onSite = antenna.cabled() != null && power.powered()
                && (self != null ? self.cabled() != null : siteWired + siteStations <= siteRacks);
        boolean canRelay = antenna.duplexed() || onSite;
        double reach = self != null ? self.fullQualityBlocks(signal)
                : Math.pow(10, (signal.transmitPowerDb() + 2 * Math.min(gain, signal.mostGainPerEndDb())
                        - signal.clearMarginDb()) / 20);
        return new AntennaView(at, antenna.antennaName(), antenna.mode(), antenna.mastBlocks(), antenna.feeder(),
                gain, feedline, reach,
                List.copyOf(new java.util.TreeSet<>(antenna.frequencies())),
                List.copyOf(new java.util.TreeSet<>(antenna.blocked())), antenna.passesEverything(),
                antenna.sharesSiteList(),
                antenna.key(), antenna.locked(), antenna.owner() != null,
                antenna.mayChange(player.getUUID()), canRelay, antenna.duplexed(), structure, siteRacks, siteWired, siteListen,
                siteTransmit, siteStations, onSite, power, mast.panels().size(), aims, neighbours);
    }

    private static AntennaView.Power powerOf(ServerLevel level, AntennaBlockEntity antenna) {
        if (!dev.openchannel.compat.PowerGridSupport.isEnabled()) return AntennaView.Power.NONE;
        if (antenna.cabled() != null) {
            BlockPos at = dev.openchannel.block.MainframeBlock.positionOf(antenna.cabled().siteId());
            if (level.isLoaded(at) && level.getBlockEntity(at) instanceof dev.openchannel.block.MainframeBlockEntity
                    mainframe) {
                return powerOf(true, mainframe.powered(), mainframe.power());
            }
        }
        return powerOf(false, AntennaStore.of(level).powered(antenna.getBlockPos()), antenna.power());
    }

    private static AntennaView.Power powerOf(boolean site, boolean powered, dev.openchannel.power.ACPowerInput input) {
        return new AntennaView.Power(true, site, powered, input.demandFe(), input.intakeFe(),
                (int) Math.round(input.demand().realPower()));
    }

    private static void couldBeAimedAt(Antenna self, List<Antenna> all, SignalModel signal, java.util.Set<UUID> aimAt,
                                       List<AntennaView.Neighbour> neighbours) {
        java.util.Set<UUID> listed = new java.util.HashSet<>();
        for (AntennaView.Neighbour one : neighbours) listed.add(one.id());
        double peak = self.peakGainDb(signal);
        List<AntennaView.Neighbour> more = new ArrayList<>();
        for (Antenna other : all) {
            if (other.id().equals(self.id()) || listed.contains(other.id())) continue;
            double margin = signal.marginDb(self.tip(), other.tip(), -(peak + other.gainDb(self.tip(), signal)));
            if (signal.quality(margin) <= 0f && !aimAt.contains(other.id())) continue;
            more.add(new AntennaView.Neighbour(other.id(), other.name(), other.mode(), other.mastBlocks(),
                    self.tip().distanceTo(other.tip()), -1f));
        }
        more.sort(java.util.Comparator.comparingDouble(AntennaView.Neighbour::distanceBlocks));
        for (AntennaView.Neighbour one : more) {
            if (neighbours.size() >= AntennaView.MAX_NEIGHBOURS) break;
            neighbours.add(one);
        }
    }

    private static List<AntennaView.Aim> aimsOf(ServerLevel level, BlockPos at, Antenna self,
                                                AntennaBlockEntity antenna, SignalModel signal) {
        List<AntennaView.Aim> out = new ArrayList<>();
        List<dev.openchannel.block.AntennaMast.MountedPanel> mounted = antenna.panels();
        for (PanelAim.Assigned one : PanelAim.assigned(level, at, antenna)) {
            int swing = 0, tilt = 0, face = -1, height = 0;
            boolean reachable = false;
            double lined = self.gainDb(one.at(), signal);
            if (one.panel() >= 0 && one.panel() < mounted.size()) {
                dev.openchannel.block.AntennaMast.MountedPanel panel = mounted.get(one.panel());
                PanelAim.Advice advice = PanelAim.advise(panel, one.bearing(), one.elevation());
                swing = advice.swingUses();
                tilt = advice.tiltUses();
                reachable = advice.reachable();
                face = panel.facing().get2DDataValue();
                height = panel.height();
                if (one.panel() < self.panels().size()) {
                    List<Antenna.Panel> ideal = new ArrayList<>(self.panels());
                    ideal.set(one.panel(), new Antenna.Panel(one.at().subtract(self.tip())));
                    lined = self.withPanels(ideal).gainDb(one.at(), signal);
                }
            }
            out.add(new AntennaView.Aim(one.target(), one.name(), one.bearing(), one.elevation(),
                    self.gainDb(one.at(), signal), lined, swing, tilt, reachable,
                    PanelAim.faceFor(one.bearing()).get2DDataValue(), face, height));
        }
        return out;
    }
}

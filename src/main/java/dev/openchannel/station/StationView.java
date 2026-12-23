package dev.openchannel.station;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.MainframeBlock;
import dev.openchannel.block.MainframeBlockEntity;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.modules.Transmitter;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.Frequency;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaMatching;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public record StationView(BlockPos at, String name, List<Outlet> outlets, int leftOut, String source, boolean on,
                          List<String> files, Status status, int listeners, int landline,
                          boolean running, long positionMillis, long lengthMillis,
                          PlayMode mode, List<Links.Link> links, boolean mayAddLinks, String folder)
        implements CustomPacketPayload {
    public enum Status { OFF, NO_SOURCE, MISSING, NOT_CONNECTED, LEFT_OFF, QUIET, ON_AIR, NO_POWER, NO_DIPOLE, OFF_TUNE, OUTSIDE_COLLINEAR }

    public record Outlet(Frequency frequency, Transmitter.Status route, String via, @Nullable Status problem) {
        private static final StreamCodec<ByteBuf, Outlet> STREAM_CODEC = StreamCodec.composite(
                Frequency.STREAM_CODEC, Outlet::frequency,
                ByteBufCodecs.VAR_INT.map(i -> Transmitter.Status.values()[Math.clamp(i, 0,
                        Transmitter.Status.values().length - 1)], Transmitter.Status::ordinal), Outlet::route,
                ByteBufCodecs.stringUtf8(VIA_LIMIT), Outlet::via,
                ByteBufCodecs.VAR_INT.map(i -> i <= 0 ? java.util.Optional.<Status>empty()
                                : java.util.Optional.of(Status.values()[Math.min(i, Status.values().length) - 1]),
                        problem -> problem.map(status -> status.ordinal() + 1).orElse(0)),
                outlet -> java.util.Optional.ofNullable(outlet.problem()),
                (frequency, route, via, problem) -> new Outlet(frequency, route, via, problem.orElse(null)));

        public boolean works() {
            return route == Transmitter.Status.ON_AIR && problem == null;
        }
    }

    public boolean anyWorks() {
        return outlets.stream().anyMatch(Outlet::works);
    }

    public StationView movedTo(long millis) {
        return new StationView(at, name, outlets, leftOut, source, on, files, status, listeners, landline, running,
                millis, lengthMillis, mode, links, mayAddLinks, folder);
    }

    public static final int NOT_CONNECTED = -1;
    public static final long LIVE = -2;
    private static final int FOLDER_LIMIT = 1024;
    public static final int VIA_LIMIT = 256;
    private static final StreamCodec<ByteBuf, Links.Link> LINK_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(Links.URL_LIMIT), Links.Link::url,
            ByteBufCodecs.stringUtf8(Links.TITLE_LIMIT * 4), Links.Link::title,
            ByteBufCodecs.BOOL, Links.Link::live,
            Links.Link::new);

    public static final Type<StationView> TYPE = new Type<>(OpenChannel.id("station_view"));
    public static final StreamCodec<ByteBuf, StationView> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public StationView decode(ByteBuf buffer) {
            BlockPos at = BlockPos.STREAM_CODEC.decode(buffer);
            String name = ByteBufCodecs.stringUtf8(Station.NAME_LIMIT).decode(buffer);
            List<Outlet> outlets = Outlet.STREAM_CODEC
                    .apply(ByteBufCodecs.list(OpenChannelConfig.MOST_STATION_TRANSMITTERS)).decode(buffer);
            int leftOut = ByteBufCodecs.VAR_INT.decode(buffer);
            String source = ByteBufCodecs.stringUtf8(Station.SOURCE_LIMIT).decode(buffer);
            boolean on = buffer.readBoolean();
            List<String> files = ByteBufCodecs.stringUtf8(Station.SOURCE_LIMIT)
                    .apply(ByteBufCodecs.list(StationClips.MOST_FILES)).decode(buffer);
            Status status = Status.values()[Math.clamp(ByteBufCodecs.VAR_INT.decode(buffer), 0,
                    Status.values().length - 1)];
            int listeners = ByteBufCodecs.VAR_INT.decode(buffer);
            int landline = ByteBufCodecs.VAR_INT.decode(buffer);
            boolean running = buffer.readBoolean();
            long position = ByteBufCodecs.VAR_LONG.decode(buffer);
            long length = buffer.readLong();
            PlayMode mode = PlayMode.values()[Math.clamp(ByteBufCodecs.VAR_INT.decode(buffer), 0,
                    PlayMode.values().length - 1)];
            List<Links.Link> links = LINK_CODEC.apply(ByteBufCodecs.list(Links.MOST_LINKS)).decode(buffer);
            boolean mayAddLinks = buffer.readBoolean();
            String folder = ByteBufCodecs.stringUtf8(FOLDER_LIMIT).decode(buffer);
            return new StationView(at, name, outlets, leftOut, source, on, files, status, listeners, landline,
                    running, position, length, mode, links, mayAddLinks, folder);
        }

        @Override
        public void encode(ByteBuf buffer, StationView view) {
            BlockPos.STREAM_CODEC.encode(buffer, view.at());
            ByteBufCodecs.stringUtf8(Station.NAME_LIMIT).encode(buffer, view.name());
            Outlet.STREAM_CODEC.apply(ByteBufCodecs.list(OpenChannelConfig.MOST_STATION_TRANSMITTERS))
                    .encode(buffer, view.outlets());
            ByteBufCodecs.VAR_INT.encode(buffer, view.leftOut());
            ByteBufCodecs.stringUtf8(Station.SOURCE_LIMIT).encode(buffer, view.source());
            buffer.writeBoolean(view.on());
            ByteBufCodecs.stringUtf8(Station.SOURCE_LIMIT).apply(ByteBufCodecs.list(StationClips.MOST_FILES))
                    .encode(buffer, view.files());
            ByteBufCodecs.VAR_INT.encode(buffer, view.status().ordinal());
            ByteBufCodecs.VAR_INT.encode(buffer, view.listeners());
            ByteBufCodecs.VAR_INT.encode(buffer, view.landline());
            buffer.writeBoolean(view.running());
            ByteBufCodecs.VAR_LONG.encode(buffer, view.positionMillis());
            buffer.writeLong(view.lengthMillis());
            ByteBufCodecs.VAR_INT.encode(buffer, view.mode().ordinal());
            LINK_CODEC.apply(ByteBufCodecs.list(Links.MOST_LINKS)).encode(buffer, view.links());
            buffer.writeBoolean(view.mayAddLinks());
            ByteBufCodecs.stringUtf8(FOLDER_LIMIT).encode(buffer, view.folder());
        }
    };

    @Override
    public Type<StationView> type() {
        return TYPE;
    }

    public static StationView of(StationBlockEntity station, ServerPlayer viewer) {
        return of(station, viewer.getServer(), StationClips.available(), viewer.hasPermissions(2));
    }

    static StationView of(StationBlockEntity station, net.minecraft.server.MinecraftServer server, List<String> files,
                          boolean operator) {
        StationStore stations = StationStore.of(server);
        String folder = operator ? StationClips.folder().toAbsolutePath().normalize().toString() : "";
        if (folder.length() > FOLDER_LIMIT) folder = "";
        long length = station.source().isBlank() ? -1 : stations.isLive(station.source()) ? LIVE
                : StationClips.lengthMillis(station.source());
        long position = station.playback().positionAt(System.currentTimeMillis());
        if (length > 0) position %= length;
        List<Outlet> outlets = outletsOf(station);
        Status trouble = outlets.stream().map(Outlet::problem).filter(java.util.Objects::nonNull).findFirst()
                .orElse(null);
        boolean works = outlets.stream().anyMatch(Outlet::works);
        Status status;
        int listeners = 0;
        if (!station.isOn()) {
            status = Status.OFF;
        } else if (station.source().isBlank()) {
            status = Status.NO_SOURCE;
        } else if (!stations.knows(station.source())) {
            status = Status.MISSING;
        } else if (station.site() == null) {
            status = Status.NOT_CONNECTED;
        } else if (!works) {
            status = trouble == null ? Status.QUIET : trouble;
        } else {
            listeners = station.stationId() == null ? 0 : StationBroadcaster.receiversOf(station.stationId());
            status = listeners > 0 ? Status.ON_AIR : Status.QUIET;
        }
        return new StationView(station.getBlockPos(), station.stationName(), outlets,
                Math.max(0, station.transmitters().size() - OpenChannelConfig.stationTransmitters()), station.source(),
                station.isOn(), files, status, listeners,
                station.site() == null ? NOT_CONNECTED : station.site().runBlocks(),
                station.playback().running(), position, length, station.mode(), stations.links(), operator, folder);
    }

    public static List<Outlet> outletsOf(StationBlockEntity station) {
        if (!(station.getLevel() instanceof ServerLevel level)) return List.of();
        List<Outlet> out = new ArrayList<>();
        for (ModuleNode.Id transmitter : station.transmitters()) {
            if (out.size() == OpenChannelConfig.stationTransmitters()) break;
            Frequency sending = Transmitter.sendingOn(level, transmitter);
            if (sending == null) continue;
            Transmitter.Route route = RackModuleStore.of(level).routeOf(transmitter);
            String via = "";
            Status problem = null;
            if (route.status() == Transmitter.Status.ON_AIR && route.landlineRack() != null && route.base() != null) {
                via = Transmitter.label(transmitter) + " \u2192 "
                        + Transmitter.landlineRackLabel(level, route.landlineRack()) + " \u2192 "
                        + Transmitter.baseLabel(level, route.base());
                if (via.length() > VIA_LIMIT) via = via.substring(0, VIA_LIMIT);
                problem = siteProblem(level, station.site(), route.base());
                if (problem == null && lacksDipole(level, route.base(), sending)) problem = Status.NO_DIPOLE;
                if (problem == null && outsideCollinear(level, route.base(), sending)) problem = Status.OUTSIDE_COLLINEAR;
                if (problem == null && offTune(level, route.base(), sending)) problem = Status.OFF_TUNE;
            }
            out.add(new Outlet(sending, route.status(), via, problem));
        }
        return List.copyOf(out);
    }

    public static boolean lacksDipole(ServerLevel level, BlockPos base, @Nullable Frequency sending) {
        AntennaStore.Snapshot tower = AntennaStore.of(level).snapshotOf(base);
        return tower != null && !tower.hasTopElement() && AntennaMatching.fmBroadcast(sending);
    }

    public static boolean outsideCollinear(ServerLevel level, BlockPos base, @Nullable Frequency sending) {
        AntennaStore.Snapshot tower = AntennaStore.of(level).snapshotOf(base);
        return tower != null && tower.outsideCollinear(sending);
    }

    public static boolean offTune(ServerLevel level, BlockPos base, @Nullable Frequency sending) {
        AntennaStore store = AntennaStore.of(level);
        java.util.UUID tower = store.idAt(base);
        return sending != null && store.antennas(level).stream()
                .anyMatch(antenna -> antenna.id().equals(tower) && antenna.refusedByTuner(sending));
    }

    @Nullable
    public static Status siteProblem(ServerLevel level, @Nullable Antenna.Cabled site, BlockPos base) {
        return site == null ? null : siteProblem(level, site.siteId(), base);
    }

    @Nullable
    public static Status siteProblem(ServerLevel level, java.util.UUID site, BlockPos base) {
        BlockPos mainframe = MainframeBlock.positionOf(site);
        if (level.isLoaded(mainframe) && level.getBlockEntity(mainframe) instanceof MainframeBlockEntity cabinet
                && !cabinet.powered()) {
            return Status.NO_POWER;
        }
        return AntennaStore.of(level).leftOffSite(level, base) ? Status.LEFT_OFF : null;
    }

    public static void open(ServerPlayer player, StationBlockEntity station) {
        PacketDistributor.sendToPlayer(player, of(station, player));
    }

    public static void handle(StationView view, IPayloadContext context) {
        if (net.neoforged.fml.loading.FMLEnvironment.dist != net.neoforged.api.distmarker.Dist.CLIENT) return;
        dev.openchannel.client.StationScreen.show(view);
    }
}

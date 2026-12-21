package dev.openchannel.station;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.MainframeBlock;
import dev.openchannel.block.MainframeBlockEntity;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.modules.Transmitter;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.Frequency;
import dev.openchannel.signal.Antenna;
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

import java.util.List;

public record StationView(BlockPos at, String name, @Nullable Frequency frequency, String source, boolean on,
                          List<String> files, Status status, int listeners, int landline,
                          Transmitter.Status route, String via, boolean leftOff, boolean running, long positionMillis, long lengthMillis,
                          PlayMode mode, List<Links.Link> links, boolean mayAddLinks, String folder)
        implements CustomPacketPayload {
    public enum Status { OFF, NO_SOURCE, MISSING, NOT_CONNECTED, LEFT_OFF, QUIET, ON_AIR, NO_POWER }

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
            Frequency frequency = buffer.readBoolean() ? Frequency.STREAM_CODEC.decode(buffer) : null;
            String source = ByteBufCodecs.stringUtf8(Station.SOURCE_LIMIT).decode(buffer);
            boolean on = buffer.readBoolean();
            List<String> files = ByteBufCodecs.stringUtf8(Station.SOURCE_LIMIT)
                    .apply(ByteBufCodecs.list(StationClips.MOST_FILES)).decode(buffer);
            Status status = Status.values()[Math.clamp(ByteBufCodecs.VAR_INT.decode(buffer), 0,
                    Status.values().length - 1)];
            int listeners = ByteBufCodecs.VAR_INT.decode(buffer);
            int landline = ByteBufCodecs.VAR_INT.decode(buffer);
            Transmitter.Status route = Transmitter.Status.values()[Math.clamp(ByteBufCodecs.VAR_INT.decode(buffer), 0,
                    Transmitter.Status.values().length - 1)];
            String via = ByteBufCodecs.stringUtf8(VIA_LIMIT).decode(buffer);
            boolean leftOff = buffer.readBoolean();
            boolean running = buffer.readBoolean();
            long position = ByteBufCodecs.VAR_LONG.decode(buffer);
            long length = buffer.readLong();
            PlayMode mode = PlayMode.values()[Math.clamp(ByteBufCodecs.VAR_INT.decode(buffer), 0,
                    PlayMode.values().length - 1)];
            List<Links.Link> links = LINK_CODEC.apply(ByteBufCodecs.list(Links.MOST_LINKS)).decode(buffer);
            boolean mayAddLinks = buffer.readBoolean();
            String folder = ByteBufCodecs.stringUtf8(FOLDER_LIMIT).decode(buffer);
            return new StationView(at, name, frequency, source, on, files, status, listeners, landline, route, via,
                    leftOff, running, position, length, mode, links, mayAddLinks, folder);
        }

        @Override
        public void encode(ByteBuf buffer, StationView view) {
            BlockPos.STREAM_CODEC.encode(buffer, view.at());
            ByteBufCodecs.stringUtf8(Station.NAME_LIMIT).encode(buffer, view.name());
            buffer.writeBoolean(view.frequency() != null);
            if (view.frequency() != null) Frequency.STREAM_CODEC.encode(buffer, view.frequency());
            ByteBufCodecs.stringUtf8(Station.SOURCE_LIMIT).encode(buffer, view.source());
            buffer.writeBoolean(view.on());
            ByteBufCodecs.stringUtf8(Station.SOURCE_LIMIT).apply(ByteBufCodecs.list(StationClips.MOST_FILES))
                    .encode(buffer, view.files());
            ByteBufCodecs.VAR_INT.encode(buffer, view.status().ordinal());
            ByteBufCodecs.VAR_INT.encode(buffer, view.listeners());
            ByteBufCodecs.VAR_INT.encode(buffer, view.landline());
            ByteBufCodecs.VAR_INT.encode(buffer, view.route().ordinal());
            ByteBufCodecs.stringUtf8(VIA_LIMIT).encode(buffer, view.via());
            buffer.writeBoolean(view.leftOff());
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
        List<String> files = StationClips.available();
        StationStore stations = StationStore.of(viewer.getServer());
        boolean operator = viewer.hasPermissions(2);
        String folder = operator ? StationClips.folder().toAbsolutePath().normalize().toString() : "";
        if (folder.length() > FOLDER_LIMIT) folder = "";
        long length = station.source().isBlank() ? -1 : stations.isLive(station.source()) ? LIVE
                : StationClips.lengthMillis(station.source());
        long position = station.playback().positionAt(System.currentTimeMillis());
        if (length > 0) position %= length;
        Transmitter.Status route = Transmitter.Status.NO_TRANSMITTER;
        String via = "";
        boolean leftOff = false;
        Status siteProblem = null;
        ModuleNode.Id transmitter = station.transmitter();
        Frequency sending = station.getLevel() instanceof net.minecraft.server.level.ServerLevel here
                ? Transmitter.sendingOn(here, transmitter) : null;
        if (transmitter != null && station.getLevel() instanceof net.minecraft.server.level.ServerLevel level) {
            Transmitter.Route traced = RackModuleStore.of(level).routeOf(transmitter);
            route = traced.status();
            if (route == Transmitter.Status.ON_AIR && traced.controller() != null && traced.base() != null) {
                via = Transmitter.label(transmitter) + " \u2192 " + Transmitter.controllerLabel(level, traced.controller())
                        + " \u2192 " + Transmitter.baseLabel(level, traced.base());
                if (via.length() > VIA_LIMIT) via = via.substring(0, VIA_LIMIT);
                siteProblem = siteProblem(level, station.site(), traced.base());
                leftOff = siteProblem == Status.LEFT_OFF;
            }
        }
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
        } else if (route != Transmitter.Status.ON_AIR) {
            status = Status.QUIET;
        } else if (siteProblem != null) {
            status = siteProblem;
        } else {
            listeners = station.stationId() == null ? 0 : StationBroadcaster.receiversOf(station.stationId());
            status = listeners > 0 ? Status.ON_AIR : Status.QUIET;
        }
        return new StationView(station.getBlockPos(), station.stationName(), sending, station.source(),
                station.isOn(), files, status, listeners,
                station.site() == null ? NOT_CONNECTED : station.site().runBlocks(), route, via, leftOff,
                station.playback().running(), position, length, station.mode(), stations.links(), operator, folder);
    }

    @Nullable
    public static Status siteProblem(ServerLevel level, @Nullable Antenna.Cabled site, BlockPos base) {
        if (site == null) return null;
        BlockPos mainframe = MainframeBlock.positionOf(site.siteId());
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

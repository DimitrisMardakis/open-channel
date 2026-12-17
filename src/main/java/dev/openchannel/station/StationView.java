package dev.openchannel.station;

import dev.openchannel.OpenChannel;
import dev.openchannel.radio.Frequency;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

public record StationView(BlockPos at, String name, Frequency frequency, String source, boolean on,
                          List<String> files, Status status, int listeners, int landline, int racks,
                          int wired, boolean leftOff, boolean running, long positionMillis, long lengthMillis,
                          PlayMode mode)
        implements CustomPacketPayload {
    public enum Status { OFF, NO_SOURCE, MISSING, NOT_CONNECTED, LEFT_OFF, QUIET, ON_AIR }

    public static final int NOT_CONNECTED = -1;

    public static final Type<StationView> TYPE = new Type<>(OpenChannel.id("station_view"));
    public static final StreamCodec<ByteBuf, StationView> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public StationView decode(ByteBuf buffer) {
            BlockPos at = BlockPos.STREAM_CODEC.decode(buffer);
            String name = ByteBufCodecs.stringUtf8(Station.NAME_LIMIT).decode(buffer);
            Frequency frequency = Frequency.STREAM_CODEC.decode(buffer);
            String source = ByteBufCodecs.stringUtf8(Station.SOURCE_LIMIT).decode(buffer);
            boolean on = buffer.readBoolean();
            List<String> files = ByteBufCodecs.stringUtf8(Station.SOURCE_LIMIT)
                    .apply(ByteBufCodecs.list(StationClips.MOST_FILES)).decode(buffer);
            Status status = Status.values()[Math.clamp(ByteBufCodecs.VAR_INT.decode(buffer), 0,
                    Status.values().length - 1)];
            int listeners = ByteBufCodecs.VAR_INT.decode(buffer);
            int landline = ByteBufCodecs.VAR_INT.decode(buffer);
            int racks = ByteBufCodecs.VAR_INT.decode(buffer);
            int wired = ByteBufCodecs.VAR_INT.decode(buffer);
            boolean leftOff = buffer.readBoolean();
            boolean running = buffer.readBoolean();
            long position = ByteBufCodecs.VAR_LONG.decode(buffer);
            long length = buffer.readLong();
            PlayMode mode = PlayMode.values()[Math.clamp(ByteBufCodecs.VAR_INT.decode(buffer), 0,
                    PlayMode.values().length - 1)];
            return new StationView(at, name, frequency, source, on, files, status, listeners, landline, racks, wired,
                    leftOff, running, position, length, mode);
        }

        @Override
        public void encode(ByteBuf buffer, StationView view) {
            BlockPos.STREAM_CODEC.encode(buffer, view.at());
            ByteBufCodecs.stringUtf8(Station.NAME_LIMIT).encode(buffer, view.name());
            Frequency.STREAM_CODEC.encode(buffer, view.frequency());
            ByteBufCodecs.stringUtf8(Station.SOURCE_LIMIT).encode(buffer, view.source());
            buffer.writeBoolean(view.on());
            ByteBufCodecs.stringUtf8(Station.SOURCE_LIMIT).apply(ByteBufCodecs.list(StationClips.MOST_FILES))
                    .encode(buffer, view.files());
            ByteBufCodecs.VAR_INT.encode(buffer, view.status().ordinal());
            ByteBufCodecs.VAR_INT.encode(buffer, view.listeners());
            ByteBufCodecs.VAR_INT.encode(buffer, view.landline());
            ByteBufCodecs.VAR_INT.encode(buffer, view.racks());
            ByteBufCodecs.VAR_INT.encode(buffer, view.wired());
            buffer.writeBoolean(view.leftOff());
            buffer.writeBoolean(view.running());
            ByteBufCodecs.VAR_LONG.encode(buffer, view.positionMillis());
            buffer.writeLong(view.lengthMillis());
            ByteBufCodecs.VAR_INT.encode(buffer, view.mode().ordinal());
        }
    };

    @Override
    public Type<StationView> type() {
        return TYPE;
    }

    public static StationView of(StationBlockEntity station) {
        List<String> files = StationClips.available();
        long length = station.source().isBlank() ? -1 : StationClips.lengthMillis(station.source());
        long position = station.playback().positionAt(System.currentTimeMillis());
        if (length > 0) position %= length;
        int racks = 0, wired = 0;
        boolean leftOff = false;
        if (station.site() != null && station.getLevel() instanceof net.minecraft.server.level.ServerLevel level) {
            racks = dev.openchannel.block.MainframeBlock.capacityAt(level,
                    dev.openchannel.block.MainframeBlock.positionOf(station.site().siteId()));
            dev.openchannel.radio.AntennaStore antennas = dev.openchannel.radio.AntennaStore.of(level);
            wired = antennas.wiredTo(station.site().siteId())
                    + StationStore.of(level.getServer()).wiredTo(station.site().siteId());
            antennas.antennas(level);
            leftOff = station.stationId() != null && antennas.stationLeftOff(station.stationId());
        }
        Status status;
        int listeners = 0;
        if (!station.isOn()) {
            status = Status.OFF;
        } else if (station.source().isBlank()) {
            status = Status.NO_SOURCE;
        } else if (StationClips.resolve(station.source()) == null) {
            status = Status.MISSING;
        } else if (station.site() == null) {
            status = Status.NOT_CONNECTED;
        } else if (leftOff) {
            status = Status.LEFT_OFF;
        } else {
            listeners = station.stationId() == null ? 0 : StationBroadcaster.receiversOf(station.stationId());
            status = listeners > 0 ? Status.ON_AIR : Status.QUIET;
        }
        return new StationView(station.getBlockPos(), station.stationName(), station.frequency(), station.source(),
                station.isOn(), files, status, listeners,
                station.site() == null ? NOT_CONNECTED : station.site().runBlocks(), racks, wired, leftOff,
                station.playback().running(), position, length, station.mode());
    }

    public static void open(ServerPlayer player, StationBlockEntity station) {
        PacketDistributor.sendToPlayer(player, of(station));
    }

    public static void handle(StationView view, IPayloadContext context) {
        if (net.neoforged.fml.loading.FMLEnvironment.dist != net.neoforged.api.distmarker.Dist.CLIENT) return;
        dev.openchannel.client.StationScreen.show(view);
    }
}

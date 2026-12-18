package dev.openchannel.radio;

import dev.openchannel.signal.AntennaMode;
import dev.openchannel.signal.Feeder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

public record AntennaView(BlockPos at, String name, AntennaMode mode, int mastBlocks, Feeder feeder,
                          double gainDb, double feedlineDb,
                          double fullQualityBlocks, List<Frequency> frequencies, List<Frequency> blocked,
                          boolean passesEverything, boolean siteList,
                          String key, boolean locked, boolean owned, boolean mayChange, boolean canRelay,
                          boolean duplexed, Structure structure, int siteRacks, int siteWired, int siteListen,
                          int siteTransmit, int siteStations, boolean onSite, Power power,
                          int panels, List<Aim> aims,
                          List<Neighbour> neighbours) implements net.minecraft.network.protocol.common.custom.CustomPacketPayload {
    public static final int MAX_NEIGHBOURS = 128;
    public static final int MAX_FREQUENCIES = 64;

    public static final Type<AntennaView> TYPE = new Type<>(dev.openchannel.OpenChannel.id("antenna_view"));

    //where the antenna's power comes from (its site's mainframe, or its own feed) and how that is going.
    //needed is false without power grid, when nothing needs power
    public record Power(boolean needed, boolean site, boolean powered, int demandFe, int intakeFe, int watts) {
        public static final Power NONE = new Power(false, false, true, 0, 0, 0);

        static final StreamCodec<ByteBuf, Power> STREAM_CODEC = new StreamCodec<>() {
            @Override
            public Power decode(ByteBuf buffer) {
                return new Power(buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(),
                        ByteBufCodecs.VAR_INT.decode(buffer), ByteBufCodecs.VAR_INT.decode(buffer),
                        ByteBufCodecs.VAR_INT.decode(buffer));
            }

            @Override
            public void encode(ByteBuf buffer, Power power) {
                buffer.writeBoolean(power.needed());
                buffer.writeBoolean(power.site());
                buffer.writeBoolean(power.powered());
                ByteBufCodecs.VAR_INT.encode(buffer, power.demandFe());
                ByteBufCodecs.VAR_INT.encode(buffer, power.intakeFe());
                ByteBufCodecs.VAR_INT.encode(buffer, power.watts());
            }
        };
    }

    public enum Structure {
        GOOD,
        NO_MAST,
        NEEDS_STAY,
        GONE;

        public String translationKey() {
            return "structure.openchannel." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public record Aim(UUID target, String name, double bearing, double elevation, double gainTowardDb,
                      double peakGainDb, int swingUses, int tiltUses, boolean reachable, int betterFace,
                      int panelFace, int panelHeight) {
        public static final StreamCodec<ByteBuf, Aim> STREAM_CODEC = new StreamCodec<>() {
            @Override
            public Aim decode(ByteBuf buffer) {
                return new Aim(UUIDUtil.STREAM_CODEC.decode(buffer), ByteBufCodecs.stringUtf8(64).decode(buffer),
                        buffer.readDouble(), buffer.readDouble(), buffer.readDouble(), buffer.readDouble(),
                        ByteBufCodecs.VAR_INT.decode(buffer), ByteBufCodecs.VAR_INT.decode(buffer),
                        buffer.readBoolean(), ByteBufCodecs.VAR_INT.decode(buffer), buffer.readInt(),
                        ByteBufCodecs.VAR_INT.decode(buffer));
            }

            @Override
            public void encode(ByteBuf buffer, Aim aim) {
                UUIDUtil.STREAM_CODEC.encode(buffer, aim.target());
                ByteBufCodecs.stringUtf8(64).encode(buffer, aim.name());
                buffer.writeDouble(aim.bearing());
                buffer.writeDouble(aim.elevation());
                buffer.writeDouble(aim.gainTowardDb());
                buffer.writeDouble(aim.peakGainDb());
                ByteBufCodecs.VAR_INT.encode(buffer, aim.swingUses());
                ByteBufCodecs.VAR_INT.encode(buffer, aim.tiltUses());
                buffer.writeBoolean(aim.reachable());
                ByteBufCodecs.VAR_INT.encode(buffer, aim.betterFace());
                buffer.writeInt(aim.panelFace());
                ByteBufCodecs.VAR_INT.encode(buffer, aim.panelHeight());
            }
        };

        public boolean linedUp() {
            return reachable && swingUses == 0 && tiltUses == 0;
        }
    }

    public record Neighbour(UUID id, String name, AntennaMode mode, int mastBlocks, double distanceBlocks,
                            float quality) {
        public static final StreamCodec<ByteBuf, Neighbour> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Neighbour::id,
                ByteBufCodecs.stringUtf8(64), Neighbour::name,
                ByteBufCodecs.VAR_INT.map(i -> AntennaMode.values()[i], AntennaMode::ordinal), Neighbour::mode,
                ByteBufCodecs.VAR_INT, Neighbour::mastBlocks,
                ByteBufCodecs.DOUBLE, Neighbour::distanceBlocks,
                ByteBufCodecs.FLOAT, Neighbour::quality,
                Neighbour::new);
    }

    private static final StreamCodec<ByteBuf, AntennaMode> MODE_CODEC =
            ByteBufCodecs.VAR_INT.map(i -> AntennaMode.values()[Math.clamp(i, 0, AntennaMode.values().length - 1)],
                    AntennaMode::ordinal);
    private static final StreamCodec<ByteBuf, Feeder> FEEDER_CODEC =
            ByteBufCodecs.VAR_INT.map(i -> Feeder.values()[Math.clamp(i, 0, Feeder.values().length - 1)],
                    Feeder::ordinal);
    private static final StreamCodec<ByteBuf, Structure> STRUCTURE_CODEC =
            ByteBufCodecs.VAR_INT.map(i -> Structure.values()[Math.clamp(i, 0, Structure.values().length - 1)],
                    Structure::ordinal);

    public static final StreamCodec<ByteBuf, AntennaView> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public AntennaView decode(ByteBuf buffer) {
            BlockPos at = BlockPos.STREAM_CODEC.decode(buffer);
            String name = ByteBufCodecs.stringUtf8(64).decode(buffer);
            AntennaMode mode = MODE_CODEC.decode(buffer);
            int mast = ByteBufCodecs.VAR_INT.decode(buffer);
            Feeder feeder = FEEDER_CODEC.decode(buffer);
            double gain = ByteBufCodecs.DOUBLE.decode(buffer);
            double feedline = ByteBufCodecs.DOUBLE.decode(buffer);
            double reach = ByteBufCodecs.DOUBLE.decode(buffer);
            List<Frequency> frequencies = Frequency.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_FREQUENCIES))
                    .decode(buffer);
            List<Frequency> blocked = Frequency.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_FREQUENCIES))
                    .decode(buffer);
            boolean everything = ByteBufCodecs.BOOL.decode(buffer);
            boolean siteList = ByteBufCodecs.BOOL.decode(buffer);
            String key = ByteBufCodecs.stringUtf8(64).decode(buffer);
            boolean locked = ByteBufCodecs.BOOL.decode(buffer);
            boolean owned = ByteBufCodecs.BOOL.decode(buffer);
            boolean mayChange = ByteBufCodecs.BOOL.decode(buffer);
            boolean canRelay = ByteBufCodecs.BOOL.decode(buffer);
            Structure structure = STRUCTURE_CODEC.decode(buffer);
            int siteRacks = buffer.readInt();
            int siteWired = ByteBufCodecs.VAR_INT.decode(buffer);
            int siteListen = ByteBufCodecs.VAR_INT.decode(buffer);
            int siteTransmit = ByteBufCodecs.VAR_INT.decode(buffer);
            int siteStations = ByteBufCodecs.VAR_INT.decode(buffer);
            boolean duplexed = buffer.readBoolean();
            boolean onSite = buffer.readBoolean();
            Power power = Power.STREAM_CODEC.decode(buffer);
            int panels = ByteBufCodecs.VAR_INT.decode(buffer);
            List<Aim> aims = Aim.STREAM_CODEC.apply(ByteBufCodecs.list(64)).decode(buffer);
            List<Neighbour> neighbours = Neighbour.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_NEIGHBOURS))
                    .decode(buffer);
            return new AntennaView(at, name, mode, mast, feeder, gain, feedline, reach, frequencies, blocked, everything, siteList,
                    key, locked, owned, mayChange, canRelay, duplexed, structure, siteRacks, siteWired, siteListen,
                    siteTransmit, siteStations, onSite, power, panels,
                    aims, neighbours);
        }

        @Override
        public void encode(ByteBuf buffer, AntennaView view) {
            BlockPos.STREAM_CODEC.encode(buffer, view.at());
            ByteBufCodecs.stringUtf8(64).encode(buffer, view.name());
            MODE_CODEC.encode(buffer, view.mode());
            ByteBufCodecs.VAR_INT.encode(buffer, view.mastBlocks());
            FEEDER_CODEC.encode(buffer, view.feeder());
            ByteBufCodecs.DOUBLE.encode(buffer, view.gainDb());
            ByteBufCodecs.DOUBLE.encode(buffer, view.feedlineDb());
            ByteBufCodecs.DOUBLE.encode(buffer, view.fullQualityBlocks());
            Frequency.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_FREQUENCIES)).encode(buffer, view.frequencies());
            Frequency.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_FREQUENCIES)).encode(buffer, view.blocked());
            ByteBufCodecs.BOOL.encode(buffer, view.passesEverything());
            ByteBufCodecs.BOOL.encode(buffer, view.siteList());
            ByteBufCodecs.stringUtf8(64).encode(buffer, view.key());
            ByteBufCodecs.BOOL.encode(buffer, view.locked());
            ByteBufCodecs.BOOL.encode(buffer, view.owned());
            ByteBufCodecs.BOOL.encode(buffer, view.mayChange());
            ByteBufCodecs.BOOL.encode(buffer, view.canRelay());
            STRUCTURE_CODEC.encode(buffer, view.structure());
            buffer.writeInt(view.siteRacks());
            ByteBufCodecs.VAR_INT.encode(buffer, view.siteWired());
            ByteBufCodecs.VAR_INT.encode(buffer, view.siteListen());
            ByteBufCodecs.VAR_INT.encode(buffer, view.siteTransmit());
            ByteBufCodecs.VAR_INT.encode(buffer, view.siteStations());
            buffer.writeBoolean(view.duplexed());
            buffer.writeBoolean(view.onSite());
            Power.STREAM_CODEC.encode(buffer, view.power());
            ByteBufCodecs.VAR_INT.encode(buffer, view.panels());
            Aim.STREAM_CODEC.apply(ByteBufCodecs.list(64)).encode(buffer, view.aims());
            Neighbour.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_NEIGHBOURS)).encode(buffer, view.neighbours());
        }
    };

    @Override
    public Type<AntennaView> type() {
        return TYPE;
    }

    public static void handle(AntennaView view, net.neoforged.neoforge.network.handling.IPayloadContext context) {
        if (net.neoforged.fml.loading.FMLEnvironment.dist != net.neoforged.api.distmarker.Dist.CLIENT) return;
        dev.openchannel.client.OpenChannelClient.openAntennaWindow(view, context);
    }
}

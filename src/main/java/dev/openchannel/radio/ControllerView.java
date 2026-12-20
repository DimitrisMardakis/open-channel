package dev.openchannel.radio;

import dev.openchannel.signal.AntennaMode;
import dev.openchannel.signal.Feeder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public record ControllerView(BlockPos at, int bay, boolean present,
                             boolean owned, String key, boolean locked, boolean mayChange,
                             @Nullable BlockPos bound, boolean boundStanding,
                             int mastBlocks, Feeder feeder, String name, AntennaMode mode,
                             List<Frequency> frequencies, List<Frequency> blocked,
                             boolean passesEverything, boolean siteList, boolean onSite, int siteWired,
                             List<Base> bases) implements CustomPacketPayload {
    public static final Type<ControllerView> TYPE = new Type<>(dev.openchannel.OpenChannel.id("controller_view"));
    public static final int MAX_FREQUENCIES = 64;
    public static final int MAX_BASES = 256;

    private static final StreamCodec<ByteBuf, AntennaMode> MODE_CODEC =
            ByteBufCodecs.VAR_INT.map(i -> AntennaMode.values()[Math.clamp(i, 0, AntennaMode.values().length - 1)],
                    AntennaMode::ordinal);
    private static final StreamCodec<ByteBuf, Feeder> FEEDER_CODEC =
            ByteBufCodecs.VAR_INT.map(i -> Feeder.values()[Math.clamp(i, 0, Feeder.values().length - 1)],
                    Feeder::ordinal);

    public record Base(BlockPos at, String name, int mastBlocks, Feeder feeder, boolean taken) {
        public static final StreamCodec<ByteBuf, Base> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Base::at,
                ByteBufCodecs.stringUtf8(64), Base::name,
                ByteBufCodecs.VAR_INT, Base::mastBlocks,
                FEEDER_CODEC, Base::feeder,
                ByteBufCodecs.BOOL, Base::taken,
                Base::new);
    }

    public static final StreamCodec<ByteBuf, ControllerView> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ControllerView decode(ByteBuf buffer) {
            BlockPos rackAt = BlockPos.STREAM_CODEC.decode(buffer);
            int bay = ByteBufCodecs.VAR_INT.decode(buffer);
            boolean present = buffer.readBoolean();
            boolean owned = buffer.readBoolean();
            String key = ByteBufCodecs.stringUtf8(64).decode(buffer);
            boolean locked = buffer.readBoolean();
            boolean mayChange = buffer.readBoolean();
            BlockPos bound = buffer.readBoolean() ? BlockPos.STREAM_CODEC.decode(buffer) : null;
            boolean boundStanding = buffer.readBoolean();
            int mastBlocks = ByteBufCodecs.VAR_INT.decode(buffer);
            Feeder feeder = FEEDER_CODEC.decode(buffer);
            String name = ByteBufCodecs.stringUtf8(64).decode(buffer);
            AntennaMode mode = MODE_CODEC.decode(buffer);
            List<Frequency> frequencies = Frequency.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_FREQUENCIES))
                    .decode(buffer);
            List<Frequency> blocked = Frequency.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_FREQUENCIES))
                    .decode(buffer);
            boolean passesEverything = buffer.readBoolean();
            boolean siteList = buffer.readBoolean();
            boolean onSite = buffer.readBoolean();
            int siteWired = ByteBufCodecs.VAR_INT.decode(buffer);
            List<Base> bases = Base.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_BASES)).decode(buffer);
            return new ControllerView(rackAt, bay, present, owned, key, locked, mayChange, bound, boundStanding,
                    mastBlocks, feeder, name, mode, frequencies, blocked, passesEverything, siteList, onSite,
                    siteWired, bases);
        }

        @Override
        public void encode(ByteBuf buffer, ControllerView view) {
            BlockPos.STREAM_CODEC.encode(buffer, view.at());
            ByteBufCodecs.VAR_INT.encode(buffer, view.bay());
            buffer.writeBoolean(view.present());
            buffer.writeBoolean(view.owned());
            ByteBufCodecs.stringUtf8(64).encode(buffer, view.key());
            buffer.writeBoolean(view.locked());
            buffer.writeBoolean(view.mayChange());
            buffer.writeBoolean(view.bound() != null);
            if (view.bound() != null) BlockPos.STREAM_CODEC.encode(buffer, view.bound());
            buffer.writeBoolean(view.boundStanding());
            ByteBufCodecs.VAR_INT.encode(buffer, view.mastBlocks());
            FEEDER_CODEC.encode(buffer, view.feeder());
            ByteBufCodecs.stringUtf8(64).encode(buffer, view.name());
            MODE_CODEC.encode(buffer, view.mode());
            Frequency.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_FREQUENCIES)).encode(buffer, view.frequencies());
            Frequency.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_FREQUENCIES)).encode(buffer, view.blocked());
            buffer.writeBoolean(view.passesEverything());
            buffer.writeBoolean(view.siteList());
            buffer.writeBoolean(view.onSite());
            ByteBufCodecs.VAR_INT.encode(buffer, view.siteWired());
            Base.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_BASES)).encode(buffer, view.bases());
        }
    };

    @Override
    public Type<ControllerView> type() {
        return TYPE;
    }

    public static void handle(ControllerView view, net.neoforged.neoforge.network.handling.IPayloadContext context) {
        if (net.neoforged.fml.loading.FMLEnvironment.dist != net.neoforged.api.distmarker.Dist.CLIENT) return;
        dev.openchannel.client.OpenChannelClient.openControllerWindow(view, context);
    }
}

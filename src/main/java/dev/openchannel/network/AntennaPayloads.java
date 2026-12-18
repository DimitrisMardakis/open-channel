package dev.openchannel.network;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaBlockEntity;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.radio.AntennaWindow;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.CommandRateLimiter;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.FrequencyBand;
import dev.openchannel.signal.AntennaMode;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import java.util.UUID;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

public final class AntennaPayloads {
    private static final CommandRateLimiter RATE_LIMITER = new CommandRateLimiter(20, 2.0);
    private static final double REACH = 8.0;

    private AntennaPayloads() {}

    public record SetMode(BlockPos at, AntennaMode mode) implements CustomPacketPayload {
        public static final Type<SetMode> TYPE = new Type<>(OpenChannel.id("antenna_mode"));
        public static final StreamCodec<ByteBuf, SetMode> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, SetMode::at,
                ByteBufCodecs.VAR_INT.map(
                        i -> AntennaMode.values()[Math.clamp(i, 0, AntennaMode.values().length - 1)],
                        AntennaMode::ordinal), SetMode::mode,
                SetMode::new);

        @Override
        public Type<SetMode> type() { return TYPE; }

        static void handle(SetMode payload, IPayloadContext context) {
            AntennaBlockEntity antenna = editable(context, payload.at());
            if (antenna == null) return;
            antenna.setMode(payload.mode());
            done(context, payload.at());
        }
    }

    public record Rename(BlockPos at, String name) implements CustomPacketPayload {
        public static final Type<Rename> TYPE = new Type<>(OpenChannel.id("antenna_rename"));
        public static final StreamCodec<ByteBuf, Rename> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Rename::at,
                ByteBufCodecs.stringUtf8(AntennaBlockEntity.NAME_LIMIT), Rename::name,
                Rename::new);

        @Override
        public Type<Rename> type() { return TYPE; }

        static void handle(Rename payload, IPayloadContext context) {
            AntennaBlockEntity antenna = editable(context, payload.at());
            if (antenna == null) return;
            antenna.setAntennaName(payload.name());
            done(context, payload.at());
        }
    }

    public record PutFrequency(BlockPos at, Optional<Frequency> replacing, Frequency frequency)
            implements CustomPacketPayload {
        public static final Type<PutFrequency> TYPE = new Type<>(OpenChannel.id("antenna_put_frequency"));
        public static final StreamCodec<ByteBuf, PutFrequency> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, PutFrequency::at,
                ByteBufCodecs.optional(Frequency.STREAM_CODEC), PutFrequency::replacing,
                Frequency.STREAM_CODEC, PutFrequency::frequency,
                PutFrequency::new);

        @Override
        public Type<PutFrequency> type() { return TYPE; }

        static void handle(PutFrequency payload, IPayloadContext context) {
            AntennaBlockEntity antenna = editable(context, payload.at());
            if (antenna == null) return;
            FrequencyBand band = OpenChannelConfig.band();
            if (!band.contains(payload.frequency())) {
                context.player().displayClientMessage(Component.translatable("message.openchannel.out_of_band",
                        BandPlan.DEFAULT.format(band.minimum()), BandPlan.DEFAULT.format(band.maximum()))
                        .withStyle(ChatFormatting.RED), true);
                return;
            }
            switch (antenna.put(payload.replacing().orElse(null), payload.frequency())) {
                case ALREADY_LISTED -> refuse(context, "message.openchannel.antenna_already_listed");
                case FULL -> refuse(context, "message.openchannel.antenna_list_full");
                case DONE -> {}
            }
            done(context, payload.at());
        }
    }

    public record RemoveFrequency(BlockPos at, Frequency frequency) implements CustomPacketPayload {
        public static final Type<RemoveFrequency> TYPE = new Type<>(OpenChannel.id("antenna_remove_frequency"));
        public static final StreamCodec<ByteBuf, RemoveFrequency> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, RemoveFrequency::at,
                Frequency.STREAM_CODEC, RemoveFrequency::frequency,
                RemoveFrequency::new);

        @Override
        public Type<RemoveFrequency> type() { return TYPE; }

        static void handle(RemoveFrequency payload, IPayloadContext context) {
            AntennaBlockEntity antenna = editable(context, payload.at());
            if (antenna == null) return;
            antenna.removeEntry(payload.frequency());
            done(context, payload.at());
        }
    }

    public record BlockFrequency(BlockPos at, Frequency frequency, boolean blocked) implements CustomPacketPayload {
        public static final Type<BlockFrequency> TYPE = new Type<>(OpenChannel.id("antenna_block_frequency"));
        public static final StreamCodec<ByteBuf, BlockFrequency> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, BlockFrequency::at,
                Frequency.STREAM_CODEC, BlockFrequency::frequency,
                ByteBufCodecs.BOOL, BlockFrequency::blocked,
                BlockFrequency::new);

        @Override
        public Type<BlockFrequency> type() { return TYPE; }

        static void handle(BlockFrequency payload, IPayloadContext context) {
            AntennaBlockEntity antenna = editable(context, payload.at());
            if (antenna == null) return;
            antenna.setBlocked(payload.frequency(), payload.blocked());
            done(context, payload.at());
        }
    }

    public record SetEverything(BlockPos at, boolean everything) implements CustomPacketPayload {
        public static final Type<SetEverything> TYPE = new Type<>(OpenChannel.id("antenna_everything"));
        public static final StreamCodec<ByteBuf, SetEverything> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, SetEverything::at,
                ByteBufCodecs.BOOL, SetEverything::everything,
                SetEverything::new);

        @Override
        public Type<SetEverything> type() { return TYPE; }

        static void handle(SetEverything payload, IPayloadContext context) {
            AntennaBlockEntity antenna = editable(context, payload.at());
            if (antenna == null) return;
            antenna.setPassesEverything(payload.everything());
            done(context, payload.at());
        }
    }

    public record SetKey(BlockPos at, String key) implements CustomPacketPayload {
        public static final Type<SetKey> TYPE = new Type<>(OpenChannel.id("antenna_key"));
        public static final StreamCodec<ByteBuf, SetKey> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, SetKey::at,
                ByteBufCodecs.stringUtf8(AntennaBlockEntity.KEY_LIMIT), SetKey::key,
                SetKey::new);

        @Override
        public Type<SetKey> type() { return TYPE; }

        static void handle(SetKey payload, IPayloadContext context) {
            AntennaBlockEntity antenna = editable(context, payload.at());
            if (antenna == null) return;
            antenna.setKey(payload.key());
            done(context, payload.at());
        }
    }

    public record SetLocked(BlockPos at, boolean locked) implements CustomPacketPayload {
        public static final Type<SetLocked> TYPE = new Type<>(OpenChannel.id("antenna_locked"));
        public static final StreamCodec<ByteBuf, SetLocked> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, SetLocked::at,
                ByteBufCodecs.BOOL, SetLocked::locked,
                SetLocked::new);

        @Override
        public Type<SetLocked> type() { return TYPE; }

        static void handle(SetLocked payload, IPayloadContext context) {
            AntennaBlockEntity antenna = editable(context, payload.at());
            if (antenna == null) return;
            if (antenna.owner() != null && !antenna.owner().equals(context.player().getUUID())) {
                refuse(context, "message.openchannel.antenna_not_yours");
                return;
            }
            antenna.setLocked(payload.locked());
            done(context, payload.at());
        }
    }

    public record SetAim(BlockPos at, Optional<UUID> target) implements CustomPacketPayload {
        public static final Type<SetAim> TYPE = new Type<>(OpenChannel.id("antenna_aim"));
        public static final StreamCodec<ByteBuf, SetAim> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, SetAim::at,
                ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), SetAim::target,
                SetAim::new);

        @Override
        public Type<SetAim> type() { return TYPE; }

        static void handle(SetAim payload, IPayloadContext context) {
            AntennaBlockEntity antenna = editable(context, payload.at());
            if (antenna == null) return;
            antenna.toggleAim(payload.target().orElse(null));
            done(context, payload.at());
        }
    }

    public record CheckStructure(BlockPos at) implements CustomPacketPayload {
        public static final Type<CheckStructure> TYPE = new Type<>(OpenChannel.id("antenna_check"));
        public static final StreamCodec<ByteBuf, CheckStructure> STREAM_CODEC =
                BlockPos.STREAM_CODEC.map(CheckStructure::new, CheckStructure::at);

        @Override
        public Type<CheckStructure> type() { return TYPE; }

        static void handle(CheckStructure payload, IPayloadContext context) {
            AntennaBlockEntity antenna = reachable(context, payload.at());
            if (antenna == null) return;
            antenna.remeasure();
            done(context, payload.at());
        }
    }

    public record CloseWindow(BlockPos at) implements CustomPacketPayload {
        public static final Type<CloseWindow> TYPE = new Type<>(OpenChannel.id("antenna_close"));
        public static final StreamCodec<ByteBuf, CloseWindow> STREAM_CODEC =
                BlockPos.STREAM_CODEC.map(CloseWindow::new, CloseWindow::at);

        @Override
        public Type<CloseWindow> type() { return TYPE; }

        static void handle(CloseWindow payload, IPayloadContext context) {
            AntennaWindow.close(context.player().getUUID());
        }
    }

    @Nullable
    private static AntennaBlockEntity reachable(IPayloadContext context, BlockPos at) {
        if (!(context.player() instanceof ServerPlayer player)) return null;
        if (!RATE_LIMITER.tryAcquire(player.getUUID(), player.level().getGameTime())) return null;
        if (!dev.openchannel.world.BlockAnchors.within(player, at, REACH)) return null;
        return player.serverLevel().getBlockEntity(at) instanceof AntennaBlockEntity antenna ? antenna : null;
    }

    @Nullable
    private static AntennaBlockEntity editable(IPayloadContext context, BlockPos at) {
        AntennaBlockEntity antenna = reachable(context, at);
        if (antenna == null) return null;
        if (!antenna.mayChange(context.player().getUUID())) {
            refuse(context, "message.openchannel.antenna_locked");
            return null;
        }
        return antenna;
    }

    private static void refuse(IPayloadContext context, String key) {
        context.player().displayClientMessage(Component.translatable(key).withStyle(ChatFormatting.RED), true);
    }

    private static void done(IPayloadContext context, BlockPos at) {
        if (context.player() instanceof ServerPlayer player
                && player.serverLevel().getBlockEntity(at) instanceof AntennaBlockEntity antenna) {
            AntennaWindow.send(player, antenna);
        }
    }
}

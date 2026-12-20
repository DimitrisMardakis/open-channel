package dev.openchannel.network;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.rack.AntennaController;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.CommandRateLimiter;
import dev.openchannel.radio.ControllerWindow;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.FrequencyBand;
import dev.openchannel.signal.AntennaMode;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

public final class ControllerPayloads {
    static final CommandRateLimiter RATE_LIMITER = new CommandRateLimiter(20, 2.0);
    private static final double REACH = 8.0;

    private ControllerPayloads() {}

    public record Bind(BlockPos at, int bay, BlockPos base) implements CustomPacketPayload {
        public static final Type<Bind> TYPE = new Type<>(OpenChannel.id("controller_bind"));
        public static final StreamCodec<ByteBuf, Bind> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Bind::at,
                ByteBufCodecs.VAR_INT, Bind::bay,
                BlockPos.STREAM_CODEC, Bind::base,
                Bind::new);

        @Override
        public Type<Bind> type() { return TYPE; }

        static void handle(Bind payload, IPayloadContext context) {
            ServerPlayer player = editable(context, payload.at(), payload.bay());
            if (player == null) return;
            report(context, AntennaController.bind(player.serverLevel(), payload.at(), payload.bay(), payload.base()),
                    payload.at(), payload.bay());
        }
    }

    public record Clear(BlockPos at, int bay) implements CustomPacketPayload {
        public static final Type<Clear> TYPE = new Type<>(OpenChannel.id("controller_clear"));
        public static final StreamCodec<ByteBuf, Clear> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Clear::at,
                ByteBufCodecs.VAR_INT, Clear::bay,
                Clear::new);

        @Override
        public Type<Clear> type() { return TYPE; }

        static void handle(Clear payload, IPayloadContext context) {
            ServerPlayer player = editable(context, payload.at(), payload.bay());
            if (player == null) return;
            report(context, AntennaController.clear(player.serverLevel(), payload.at(), payload.bay()),
                    payload.at(), payload.bay());
        }
    }

    public record SetMode(BlockPos at, int bay, AntennaMode mode) implements CustomPacketPayload {
        public static final Type<SetMode> TYPE = new Type<>(OpenChannel.id("controller_mode"));
        public static final StreamCodec<ByteBuf, SetMode> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, SetMode::at,
                ByteBufCodecs.VAR_INT, SetMode::bay,
                ByteBufCodecs.VAR_INT.map(
                        i -> AntennaMode.values()[Math.clamp(i, 0, AntennaMode.values().length - 1)],
                        AntennaMode::ordinal), SetMode::mode,
                SetMode::new);

        @Override
        public Type<SetMode> type() { return TYPE; }

        static void handle(SetMode payload, IPayloadContext context) {
            ServerPlayer player = editable(context, payload.at(), payload.bay());
            if (player == null) return;
            report(context, AntennaController.setMode(player.serverLevel(), payload.at(), payload.bay(),
                    payload.mode()), payload.at(), payload.bay());
        }
    }

    public record Rename(BlockPos at, int bay, String name) implements CustomPacketPayload {
        public static final Type<Rename> TYPE = new Type<>(OpenChannel.id("controller_rename"));
        public static final StreamCodec<ByteBuf, Rename> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Rename::at,
                ByteBufCodecs.VAR_INT, Rename::bay,
                ByteBufCodecs.stringUtf8(AntennaController.NAME_LIMIT), Rename::name,
                Rename::new);

        @Override
        public Type<Rename> type() { return TYPE; }

        static void handle(Rename payload, IPayloadContext context) {
            ServerPlayer player = editable(context, payload.at(), payload.bay());
            if (player == null) return;
            report(context, AntennaController.rename(player.serverLevel(), payload.at(), payload.bay(),
                    payload.name()), payload.at(), payload.bay());
        }
    }

    public record PutFrequency(BlockPos at, int bay, Optional<Frequency> replacing, Frequency frequency)
            implements CustomPacketPayload {
        public static final Type<PutFrequency> TYPE = new Type<>(OpenChannel.id("controller_put_frequency"));
        public static final StreamCodec<ByteBuf, PutFrequency> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, PutFrequency::at,
                ByteBufCodecs.VAR_INT, PutFrequency::bay,
                ByteBufCodecs.optional(Frequency.STREAM_CODEC), PutFrequency::replacing,
                Frequency.STREAM_CODEC, PutFrequency::frequency,
                PutFrequency::new);

        @Override
        public Type<PutFrequency> type() { return TYPE; }

        static void handle(PutFrequency payload, IPayloadContext context) {
            ServerPlayer player = editable(context, payload.at(), payload.bay());
            if (player == null) return;
            FrequencyBand band = OpenChannelConfig.band();
            if (!band.contains(payload.frequency())) {
                context.player().displayClientMessage(Component.translatable("message.openchannel.out_of_band",
                        BandPlan.DEFAULT.format(band.minimum()), BandPlan.DEFAULT.format(band.maximum()))
                        .withStyle(ChatFormatting.RED), true);
                return;
            }
            report(context, AntennaController.putFrequency(player.serverLevel(), payload.at(), payload.bay(),
                    payload.replacing().orElse(null), payload.frequency()), payload.at(), payload.bay());
        }
    }

    public record RemoveFrequency(BlockPos at, int bay, Frequency frequency) implements CustomPacketPayload {
        public static final Type<RemoveFrequency> TYPE = new Type<>(OpenChannel.id("controller_remove_frequency"));
        public static final StreamCodec<ByteBuf, RemoveFrequency> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, RemoveFrequency::at,
                ByteBufCodecs.VAR_INT, RemoveFrequency::bay,
                Frequency.STREAM_CODEC, RemoveFrequency::frequency,
                RemoveFrequency::new);

        @Override
        public Type<RemoveFrequency> type() { return TYPE; }

        static void handle(RemoveFrequency payload, IPayloadContext context) {
            ServerPlayer player = editable(context, payload.at(), payload.bay());
            if (player == null) return;
            report(context, AntennaController.removeFrequency(player.serverLevel(), payload.at(), payload.bay(),
                    payload.frequency()), payload.at(), payload.bay());
        }
    }

    public record BlockFrequency(BlockPos at, int bay, Frequency frequency, boolean blocked)
            implements CustomPacketPayload {
        public static final Type<BlockFrequency> TYPE = new Type<>(OpenChannel.id("controller_block_frequency"));
        public static final StreamCodec<ByteBuf, BlockFrequency> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, BlockFrequency::at,
                ByteBufCodecs.VAR_INT, BlockFrequency::bay,
                Frequency.STREAM_CODEC, BlockFrequency::frequency,
                ByteBufCodecs.BOOL, BlockFrequency::blocked,
                BlockFrequency::new);

        @Override
        public Type<BlockFrequency> type() { return TYPE; }

        static void handle(BlockFrequency payload, IPayloadContext context) {
            ServerPlayer player = editable(context, payload.at(), payload.bay());
            if (player == null) return;
            report(context, AntennaController.blockFrequency(player.serverLevel(), payload.at(), payload.bay(),
                    payload.frequency(), payload.blocked()), payload.at(), payload.bay());
        }
    }

    public record SetEverything(BlockPos at, int bay, boolean everything) implements CustomPacketPayload {
        public static final Type<SetEverything> TYPE = new Type<>(OpenChannel.id("controller_everything"));
        public static final StreamCodec<ByteBuf, SetEverything> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, SetEverything::at,
                ByteBufCodecs.VAR_INT, SetEverything::bay,
                ByteBufCodecs.BOOL, SetEverything::everything,
                SetEverything::new);

        @Override
        public Type<SetEverything> type() { return TYPE; }

        static void handle(SetEverything payload, IPayloadContext context) {
            ServerPlayer player = editable(context, payload.at(), payload.bay());
            if (player == null) return;
            report(context, AntennaController.setEverything(player.serverLevel(), payload.at(), payload.bay(),
                    payload.everything()), payload.at(), payload.bay());
        }
    }

    public record SetKey(BlockPos at, int bay, String key) implements CustomPacketPayload {
        public static final Type<SetKey> TYPE = new Type<>(OpenChannel.id("controller_key"));
        public static final StreamCodec<ByteBuf, SetKey> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, SetKey::at,
                ByteBufCodecs.VAR_INT, SetKey::bay,
                ByteBufCodecs.stringUtf8(AntennaController.KEY_LIMIT), SetKey::key,
                SetKey::new);

        @Override
        public Type<SetKey> type() { return TYPE; }

        static void handle(SetKey payload, IPayloadContext context) {
            ServerPlayer player = editable(context, payload.at(), payload.bay());
            if (player == null) return;
            report(context, AntennaController.setKey(player.serverLevel(), payload.at(), payload.bay(),
                    payload.key()), payload.at(), payload.bay());
        }
    }

    public record SetLocked(BlockPos at, int bay, boolean locked) implements CustomPacketPayload {
        public static final Type<SetLocked> TYPE = new Type<>(OpenChannel.id("controller_locked"));
        public static final StreamCodec<ByteBuf, SetLocked> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, SetLocked::at,
                ByteBufCodecs.VAR_INT, SetLocked::bay,
                ByteBufCodecs.BOOL, SetLocked::locked,
                SetLocked::new);

        @Override
        public Type<SetLocked> type() { return TYPE; }

        static void handle(SetLocked payload, IPayloadContext context) {
            ServerPlayer player = editable(context, payload.at(), payload.bay());
            if (player == null) return;
            report(context, AntennaController.setLocked(player.serverLevel(), payload.at(), payload.bay(),
                    player.getUUID(), payload.locked()), payload.at(), payload.bay());
        }
    }

    public record CheckStructure(BlockPos at, int bay) implements CustomPacketPayload {
        public static final Type<CheckStructure> TYPE = new Type<>(OpenChannel.id("controller_check"));
        public static final StreamCodec<ByteBuf, CheckStructure> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, CheckStructure::at,
                ByteBufCodecs.VAR_INT, CheckStructure::bay,
                CheckStructure::new);

        @Override
        public Type<CheckStructure> type() { return TYPE; }

        static void handle(CheckStructure payload, IPayloadContext context) {
            if (!(context.player() instanceof ServerPlayer player)) return;
            if (!reachable(player, payload.at())) return;
            report(context, AntennaController.checkStructure(player.serverLevel(), payload.at(), payload.bay()),
                    payload.at(), payload.bay());
        }
    }

    public record CloseWindow(BlockPos at, int bay) implements CustomPacketPayload {
        public static final Type<CloseWindow> TYPE = new Type<>(OpenChannel.id("controller_close"));
        public static final StreamCodec<ByteBuf, CloseWindow> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, CloseWindow::at,
                ByteBufCodecs.VAR_INT, CloseWindow::bay,
                CloseWindow::new);

        @Override
        public Type<CloseWindow> type() { return TYPE; }

        static void handle(CloseWindow payload, IPayloadContext context) {
            ControllerWindow.close(context.player().getUUID());
        }
    }

    private static boolean reachable(ServerPlayer player, BlockPos at) {
        if (!RATE_LIMITER.tryAcquire(player.getUUID(), player.level().getGameTime())) return false;
        if (!dev.openchannel.world.BlockAnchors.within(player, at, REACH)) return false;
        return player.serverLevel().getBlockEntity(at) instanceof RackBlockEntity;
    }

    @Nullable
    private static ServerPlayer editable(IPayloadContext context, BlockPos at, int bay) {
        if (!(context.player() instanceof ServerPlayer player)) return null;
        if (!reachable(player, at)) return null;
        var stack = AntennaController.unit(player.serverLevel(), at, bay);
        if (stack == null) return null;
        if (!AntennaController.mayChange(stack, player.getUUID())) {
            refuse(context, "message.openchannel.antenna_locked");
            return null;
        }
        return player;
    }

    private static void report(IPayloadContext context, AntennaController.Result result, BlockPos at, int bay) {
        String key = switch (result) {
            case DONE, NOT_CONTROLLER -> null;
            case NO_SITE -> "message.openchannel.controller_no_site";
            case BASE_GONE -> "message.openchannel.controller_base_gone";
            case WRONG_SITE -> "message.openchannel.controller_wrong_site";
            case BASE_TAKEN -> "message.openchannel.controller_base_taken";
            case NOT_BOUND -> "message.openchannel.controller_not_bound";
            case ALREADY_LISTED -> "message.openchannel.antenna_already_listed";
            case FULL -> "message.openchannel.antenna_list_full";
            case LOCKED -> "message.openchannel.antenna_locked";
            case NOT_YOURS -> "message.openchannel.antenna_not_yours";
        };
        if (key != null) refuse(context, key);
        if (result != AntennaController.Result.NOT_CONTROLLER) done(context, at, bay);
    }

    private static void refuse(IPayloadContext context, String key) {
        context.player().displayClientMessage(Component.translatable(key).withStyle(ChatFormatting.RED), true);
    }

    private static void done(IPayloadContext context, BlockPos at, int bay) {
        if (context.player() instanceof ServerPlayer player) ControllerWindow.send(player, at, bay);
    }
}

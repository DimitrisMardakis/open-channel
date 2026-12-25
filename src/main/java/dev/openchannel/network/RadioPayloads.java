package dev.openchannel.network;

import dev.openchannel.OpenChannel;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.item.HandheldRadioItem;
import dev.openchannel.rack.Control;
import dev.openchannel.rack.Controls;
import dev.openchannel.radio.CommandRateLimiter;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.FrequencyBand;
import dev.openchannel.radio.HandheldFront;
import dev.openchannel.radio.RadioCommands;
import dev.openchannel.radio.RadioCommands.Result;
import dev.openchannel.radio.RadioTarget;
import dev.openchannel.radio.ScrambleCode;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;

public final class RadioPayloads {
    static final CommandRateLimiter RATE_LIMITER = new CommandRateLimiter(20, 1.0);

    private RadioPayloads() {}

    public record SetFrequency(RadioTarget target, boolean sending, Frequency frequency) implements CustomPacketPayload {
        public static final Type<SetFrequency> TYPE = new Type<>(OpenChannel.id("set_frequency"));
        public static final StreamCodec<ByteBuf, SetFrequency> STREAM_CODEC = StreamCodec.composite(
                RadioTarget.STREAM_CODEC, SetFrequency::target,
                ByteBufCodecs.BOOL, SetFrequency::sending,
                Frequency.STREAM_CODEC, SetFrequency::frequency,
                SetFrequency::new);

        @Override
        public Type<SetFrequency> type() { return TYPE; }

        static void handle(SetFrequency payload, IPayloadContext context) {
            Player player = context.player();
            if (!allowed(player)) return;
            FrequencyBand band = OpenChannelConfig.band();
            Result result = RadioCommands.setFrequency(player, payload.target(), payload.sending(), payload.frequency(), band);
            if (result == Result.OK) {
                player.displayClientMessage(Component.translatable("message.openchannel.tuned",
                        HandheldRadioItem.shown(RadioCommands.findCarried(player, payload.target().radioId()))).withStyle(ChatFormatting.AQUA), true);
            } else {
                report(player, result, band);
            }
        }
    }

    public record Step(RadioTarget target, int steps) implements CustomPacketPayload {
        public static final Type<Step> TYPE = new Type<>(OpenChannel.id("step_frequency"));
        public static final StreamCodec<ByteBuf, Step> STREAM_CODEC = StreamCodec.composite(
                RadioTarget.STREAM_CODEC, Step::target,
                ByteBufCodecs.VAR_INT, Step::steps,
                Step::new);

        @Override
        public Type<Step> type() { return TYPE; }

        static void handle(Step payload, IPayloadContext context) {
            Player player = context.player();
            if (!allowed(player)) return;
            FrequencyBand band = OpenChannelConfig.band();
            report(player, RadioCommands.step(player, payload.target(), payload.steps(), band), band);
        }
    }

    public record SetPreset(RadioTarget target, int slot, Optional<Frequency> frequency, Optional<Frequency> send) implements CustomPacketPayload {
        public static final Type<SetPreset> TYPE = new Type<>(OpenChannel.id("set_preset"));
        public static final StreamCodec<ByteBuf, SetPreset> STREAM_CODEC = StreamCodec.composite(
                RadioTarget.STREAM_CODEC, SetPreset::target,
                ByteBufCodecs.VAR_INT, SetPreset::slot,
                ByteBufCodecs.optional(Frequency.STREAM_CODEC), SetPreset::frequency,
                ByteBufCodecs.optional(Frequency.STREAM_CODEC), SetPreset::send,
                SetPreset::new);

        @Override
        public Type<SetPreset> type() { return TYPE; }

        static void handle(SetPreset payload, IPayloadContext context) {
            Player player = context.player();
            if (!allowed(player)) return;
            FrequencyBand band = OpenChannelConfig.band();
            Result result = RadioCommands.setPreset(player, payload.target(), payload.slot(), payload.frequency(),
                    payload.send(), band);
            if (result == Result.OK) {
                player.displayClientMessage(payload.frequency()
                        .map(f -> Component.translatable("message.openchannel.preset_saved", payload.slot() + 1,
                                HandheldRadioItem.presetShown(RadioCommands.findCarried(player, payload.target().radioId()),
                                        payload.slot(), "")))
                        .orElse(Component.translatable("message.openchannel.preset_cleared", payload.slot() + 1))
                        .withStyle(ChatFormatting.AQUA), true);
            } else {
                report(player, result, band);
            }
        }
    }

    public record NextPreset(RadioTarget target) implements CustomPacketPayload {
        public static final Type<NextPreset> TYPE = new Type<>(OpenChannel.id("next_preset"));
        public static final StreamCodec<ByteBuf, NextPreset> STREAM_CODEC =
                RadioTarget.STREAM_CODEC.map(NextPreset::new, NextPreset::target);

        @Override
        public Type<NextPreset> type() { return TYPE; }

        static void handle(NextPreset payload, IPayloadContext context) {
            Player player = context.player();
            if (!allowed(player)) return;
            FrequencyBand band = OpenChannelConfig.band();
            report(player, RadioCommands.nextPreset(player, payload.target(), band), band);
        }
    }

    public record SetPower(RadioTarget target, boolean on) implements CustomPacketPayload {
        public static final Type<SetPower> TYPE = new Type<>(OpenChannel.id("set_power"));
        public static final StreamCodec<ByteBuf, SetPower> STREAM_CODEC = StreamCodec.composite(
                RadioTarget.STREAM_CODEC, SetPower::target,
                ByteBufCodecs.BOOL, SetPower::on,
                SetPower::new);

        @Override
        public Type<SetPower> type() { return TYPE; }

        static void handle(SetPower payload, IPayloadContext context) {
            Player player = context.player();
            if (!allowed(player)) return;
            Result result = RadioCommands.setPower(player, payload.target(), payload.on());
            if (result == Result.OK) {
                player.displayClientMessage(payload.on()
                        ? Component.translatable("message.openchannel.radio_on_plain").withStyle(ChatFormatting.GREEN)
                        : Component.translatable("message.openchannel.radio_off").withStyle(ChatFormatting.GRAY), true);
            } else {
                report(player, result, OpenChannelConfig.band());
            }
        }
    }

    public record UseControl(RadioTarget target, int control, int steps) implements CustomPacketPayload {
        public static final Type<UseControl> TYPE = new Type<>(OpenChannel.id("use_handheld_control"));
        public static final StreamCodec<ByteBuf, UseControl> STREAM_CODEC = StreamCodec.composite(
                RadioTarget.STREAM_CODEC, UseControl::target,
                ByteBufCodecs.VAR_INT, UseControl::control,
                ByteBufCodecs.VAR_INT, UseControl::steps,
                UseControl::new);

        @Override
        public Type<UseControl> type() { return TYPE; }

        static void handle(UseControl payload, IPayloadContext context) {
            Player player = context.player();
            if (player.isSpectator() || !allowed(player)) return;
            if (RadioCommands.useControl(player, payload.target(), payload.control(), payload.steps()) != Result.OK) return;
            Control control = HandheldFront.CONTROLS.get(payload.control());
            double value = Controls.valueOf(RadioCommands.findCarried(player, payload.target().radioId()), control);
            Controls.click(player.level(), player.position(), control, value, SoundSource.PLAYERS);
        }
    }

    public record SetCode(RadioTarget target, ScrambleCode code) implements CustomPacketPayload {
        public static final Type<SetCode> TYPE = new Type<>(OpenChannel.id("set_scrambler_code"));
        public static final StreamCodec<ByteBuf, SetCode> STREAM_CODEC = StreamCodec.composite(
                RadioTarget.STREAM_CODEC, SetCode::target,
                ScrambleCode.STREAM_CODEC, SetCode::code,
                SetCode::new);

        @Override
        public Type<SetCode> type() { return TYPE; }

        static void handle(SetCode payload, IPayloadContext context) {
            Player player = context.player();
            if (!allowed(player)) return;
            report(player, RadioCommands.setCode(player, payload.target(), payload.code()), OpenChannelConfig.band());
        }
    }

    public record AskCode(RadioTarget target) implements CustomPacketPayload {
        public static final Type<AskCode> TYPE = new Type<>(OpenChannel.id("ask_scrambler_code"));
        public static final StreamCodec<ByteBuf, AskCode> STREAM_CODEC =
                RadioTarget.STREAM_CODEC.map(AskCode::new, AskCode::target);

        @Override
        public Type<AskCode> type() { return TYPE; }

        static void handle(AskCode payload, IPayloadContext context) {
            Player player = context.player();
            if (!allowed(player)) return;
            RadioCommands.codeOf(player, payload.target()).ifPresent(code ->
                    context.reply(new ShowCode(payload.target().radioId(), code)));
        }
    }

    public record ShowCode(UUID radioId, ScrambleCode code) implements CustomPacketPayload {
        public static BiConsumer<UUID, ScrambleCode> shown = (radioId, code) -> {};
        public static final Type<ShowCode> TYPE = new Type<>(OpenChannel.id("show_scrambler_code"));
        public static final StreamCodec<ByteBuf, ShowCode> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, ShowCode::radioId,
                ScrambleCode.STREAM_CODEC, ShowCode::code,
                ShowCode::new);

        @Override
        public Type<ShowCode> type() { return TYPE; }

        static void handle(ShowCode payload, IPayloadContext context) {
            shown.accept(payload.radioId(), payload.code());
        }
    }

    public record UseRsaKey(RadioTarget target) implements CustomPacketPayload {
        public static final Type<UseRsaKey> TYPE = new Type<>(OpenChannel.id("use_rsa_key"));
        public static final StreamCodec<ByteBuf, UseRsaKey> STREAM_CODEC =
                RadioTarget.STREAM_CODEC.map(UseRsaKey::new, UseRsaKey::target);

        @Override
        public Type<UseRsaKey> type() { return TYPE; }

        static void handle(UseRsaKey payload, IPayloadContext context) {
            Player player = context.player();
            if (!allowed(player)) return;
            Result result = RadioCommands.loadRsaKey(player, payload.target());
            if (result == Result.OK) {
                RadioCommands.codeOf(player, payload.target()).ifPresent(code ->
                        context.reply(new ShowCode(payload.target().radioId(), code)));
            } else {
                report(player, result, OpenChannelConfig.band());
            }
        }
    }

    private static boolean allowed(Player player) {
        return RATE_LIMITER.tryAcquire(player.getUUID(), player.level().getGameTime());
    }

    private static void report(Player player, Result result, FrequencyBand band) {
        Component message = switch (result) {
            case OUT_OF_BAND -> Component.translatable("message.openchannel.out_of_band",
                    BandPlan.DEFAULT.format(band.minimum()), BandPlan.DEFAULT.format(band.maximum()));
            case NO_PRESETS -> Component.translatable("message.openchannel.no_presets");
            case INVALID -> Component.translatable("message.openchannel.invalid");
            case NO_RSA_KEY -> Component.translatable("message.openchannel.no_rsa_key");
            case OK, RADIO_NOT_FOUND -> null;
        };
        if (message != null) player.displayClientMessage(message.copy().withStyle(ChatFormatting.RED), true);
    }
}

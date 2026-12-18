package dev.openchannel.station;

import dev.openchannel.OpenChannel;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.radio.CommandRateLimiter;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.FrequencyBand;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public final class StationPayloads {
    private static final CommandRateLimiter RATE_LIMITER = new CommandRateLimiter(20, 2.0);
    private static final double REACH = 8.0;

    private StationPayloads() {}

    public record Apply(BlockPos at, String name, Frequency frequency, String source, boolean on)
            implements CustomPacketPayload {
        public static final Type<Apply> TYPE = new Type<>(OpenChannel.id("station_apply"));
        public static final StreamCodec<ByteBuf, Apply> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Apply::at,
                ByteBufCodecs.stringUtf8(Station.NAME_LIMIT), Apply::name,
                Frequency.STREAM_CODEC, Apply::frequency,
                ByteBufCodecs.stringUtf8(Station.SOURCE_LIMIT), Apply::source,
                ByteBufCodecs.BOOL, Apply::on,
                Apply::new);

        @Override
        public Type<Apply> type() {
            return TYPE;
        }

        public static void handle(Apply payload, IPayloadContext context) {
            if (!(context.player() instanceof ServerPlayer player)) return;
            if (!RATE_LIMITER.tryAcquire(player.getUUID(), player.level().getGameTime())) return;
            if (!dev.openchannel.world.BlockAnchors.within(player, payload.at(), REACH)) return;
            if (!(player.serverLevel().getBlockEntity(payload.at()) instanceof StationBlockEntity station)) return;
            FrequencyBand band = OpenChannelConfig.band();
            Frequency frequency = payload.frequency();
            if (!band.contains(frequency)) {
                player.displayClientMessage(Component.translatable("message.openchannel.out_of_band",
                        BandPlan.DEFAULT.format(band.minimum()), BandPlan.DEFAULT.format(band.maximum()))
                        .withStyle(ChatFormatting.RED), true);
                frequency = station.frequency();
            }
            String source = payload.source().isBlank()
                    || StationStore.of(player.getServer()).knows(payload.source())
                    ? payload.source() : station.source();
            station.apply(payload.name(), frequency, source, payload.on());
            StationView.open(player, station);
        }
    }

    public record Peek(BlockPos at) implements CustomPacketPayload {
        public static final Type<Peek> TYPE = new Type<>(OpenChannel.id("station_peek"));
        public static final StreamCodec<ByteBuf, Peek> STREAM_CODEC = BlockPos.STREAM_CODEC.map(Peek::new, Peek::at);

        @Override
        public Type<Peek> type() {
            return TYPE;
        }

        public static void handle(Peek payload, IPayloadContext context) {
            if (!(context.player() instanceof ServerPlayer player)) return;
            if (!dev.openchannel.world.BlockAnchors.within(player, payload.at(), REACH)) return;
            if (player.serverLevel().getBlockEntity(payload.at()) instanceof StationBlockEntity station) {
                StationView.open(player, station);
            }
        }
    }

    public record Control(BlockPos at, boolean running, long positionMillis) implements CustomPacketPayload {
        public static final Type<Control> TYPE = new Type<>(OpenChannel.id("station_control"));
        public static final StreamCodec<ByteBuf, Control> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Control::at,
                ByteBufCodecs.BOOL, Control::running,
                ByteBufCodecs.VAR_LONG, Control::positionMillis,
                Control::new);

        @Override
        public Type<Control> type() {
            return TYPE;
        }

        public static void handle(Control payload, IPayloadContext context) {
            if (!(context.player() instanceof ServerPlayer player)) return;
            if (!RATE_LIMITER.tryAcquire(player.getUUID(), player.level().getGameTime())) return;
            if (!dev.openchannel.world.BlockAnchors.within(player, payload.at(), REACH)) return;
            if (!(player.serverLevel().getBlockEntity(payload.at()) instanceof StationBlockEntity station)) return;
            station.control(payload.running(), payload.positionMillis());
            StationView.open(player, station);
        }
    }

    public record Skip(BlockPos at, boolean forward) implements CustomPacketPayload {
        public static final Type<Skip> TYPE = new Type<>(OpenChannel.id("station_skip"));
        public static final StreamCodec<ByteBuf, Skip> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Skip::at,
                ByteBufCodecs.BOOL, Skip::forward,
                Skip::new);

        @Override
        public Type<Skip> type() {
            return TYPE;
        }

        public static void handle(Skip payload, IPayloadContext context) {
            StationBlockEntity station = reachable(payload.at(), context);
            if (station == null) return;
            station.skip(payload.forward());
            StationView.open((ServerPlayer) context.player(), station);
        }
    }

    public record Mode(BlockPos at, PlayMode mode) implements CustomPacketPayload {
        public static final Type<Mode> TYPE = new Type<>(OpenChannel.id("station_mode"));
        public static final StreamCodec<ByteBuf, Mode> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Mode::at,
                ByteBufCodecs.VAR_INT.map(i -> PlayMode.values()[Math.clamp(i, 0, PlayMode.values().length - 1)],
                        PlayMode::ordinal), Mode::mode,
                Mode::new);

        @Override
        public Type<Mode> type() {
            return TYPE;
        }

        public static void handle(Mode payload, IPayloadContext context) {
            StationBlockEntity station = reachable(payload.at(), context);
            if (station == null) return;
            station.setMode(payload.mode());
            StationView.open((ServerPlayer) context.player(), station);
        }
    }

    @org.jetbrains.annotations.Nullable
    private static StationBlockEntity reachable(BlockPos at, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return null;
        if (!RATE_LIMITER.tryAcquire(player.getUUID(), player.level().getGameTime())) return null;
        if (!dev.openchannel.world.BlockAnchors.within(player, at, REACH)) return null;
        return player.serverLevel().getBlockEntity(at) instanceof StationBlockEntity station ? station : null;
    }

    public record AddLink(BlockPos at, String url) implements CustomPacketPayload {
        public static final Type<AddLink> TYPE = new Type<>(OpenChannel.id("station_add_link"));
        public static final StreamCodec<ByteBuf, AddLink> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, AddLink::at,
                ByteBufCodecs.stringUtf8(Links.URL_LIMIT), AddLink::url,
                AddLink::new);

        @Override
        public Type<AddLink> type() {
            return TYPE;
        }

        public static void handle(AddLink payload, IPayloadContext context) {
            StationBlockEntity station = reachable(payload.at(), context);
            if (station == null) return;
            ServerPlayer player = (ServerPlayer) context.player();
            if (!player.hasPermissions(2)) {
                say(player, "message.openchannel.link_not_allowed", ChatFormatting.RED);
                return;
            }
            StationStore stations = StationStore.of(player.getServer());
            if (stations.links().size() >= Links.MOST_LINKS && stations.link(payload.url()) == null) {
                player.displayClientMessage(Component.translatable("message.openchannel.link_full", Links.MOST_LINKS)
                        .withStyle(ChatFormatting.RED), true);
                return;
            }
            say(player, "message.openchannel.link_checking", ChatFormatting.GRAY);
            String url = payload.url();
            java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                try {
                    return (Object) Links.check(url);
                } catch (Links.Refused refused) {
                    return refused;
                } catch (RuntimeException e) {
                    return new Links.Refused("failed", e.getClass().getSimpleName());
                }
            }, Links.CHECKS).thenAccept(result -> player.getServer().execute(() -> {
                if (result instanceof Links.Link link) {
                    if (!stations.addLink(link)) {
                        player.displayClientMessage(Component.translatable("message.openchannel.link_full",
                                Links.MOST_LINKS).withStyle(ChatFormatting.RED), true);
                        return;
                    }
                    player.displayClientMessage(Component.translatable(link.live()
                            ? "message.openchannel.link_added_live" : "message.openchannel.link_added", link.title())
                            .withStyle(ChatFormatting.GREEN), true);
                } else if (result instanceof Links.Refused refused) {
                    player.displayClientMessage(Component.translatable("message.openchannel.link_refused_"
                            + refused.reason(), refused.detail()).withStyle(ChatFormatting.RED), true);
                }
                if (!player.hasDisconnected() && dev.openchannel.world.BlockAnchors.within(player, payload.at(), REACH)
                        && player.serverLevel().getBlockEntity(payload.at()) instanceof StationBlockEntity here) {
                    StationView.open(player, here);
                }
            }));
        }
    }

    public record RemoveLink(BlockPos at, String url) implements CustomPacketPayload {
        public static final Type<RemoveLink> TYPE = new Type<>(OpenChannel.id("station_remove_link"));
        public static final StreamCodec<ByteBuf, RemoveLink> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, RemoveLink::at,
                ByteBufCodecs.stringUtf8(Links.URL_LIMIT), RemoveLink::url,
                RemoveLink::new);

        @Override
        public Type<RemoveLink> type() {
            return TYPE;
        }

        public static void handle(RemoveLink payload, IPayloadContext context) {
            StationBlockEntity station = reachable(payload.at(), context);
            if (station == null) return;
            ServerPlayer player = (ServerPlayer) context.player();
            if (!player.hasPermissions(2)) {
                say(player, "message.openchannel.link_not_allowed", ChatFormatting.RED);
                return;
            }
            StationStore.of(player.getServer()).removeLink(payload.url());
            StationView.open(player, station);
        }
    }

    private static void say(ServerPlayer player, String key, ChatFormatting colour) {
        player.displayClientMessage(Component.translatable(key).withStyle(colour), true);
    }
}

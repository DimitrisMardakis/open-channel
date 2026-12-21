package dev.openchannel.network;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.modules.AntennaController;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.modules.Transmitter;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.radio.CommandRateLimiter;
import dev.openchannel.station.StationBlockEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public final class TransmitterPayloads {
    static final CommandRateLimiter RATE_LIMITER = new CommandRateLimiter(20, 2.0);
    private static final double REACH = 8.0;
    private static final int LABEL_LIMIT = 128;
    private static final int MOST_CHOICES = 64;

    public enum Kind { STATION, TRANSMITTER }

    private static final StreamCodec<ByteBuf, Kind> KIND_CODEC = ByteBufCodecs.VAR_INT.map(
            i -> Kind.values()[Math.clamp(i, 0, Kind.values().length - 1)], Kind::ordinal);

    private TransmitterPayloads() {}

    public record Choice(BlockPos rack, int bay, String label, boolean bound, boolean taken) {
        static final StreamCodec<ByteBuf, Choice> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Choice::rack,
                ByteBufCodecs.VAR_INT, Choice::bay,
                ByteBufCodecs.stringUtf8(LABEL_LIMIT), Choice::label,
                ByteBufCodecs.BOOL, Choice::bound,
                ByteBufCodecs.BOOL, Choice::taken,
                Choice::new);
    }

    public record View(Kind kind, BlockPos at, int bay, String current, List<Choice> choices)
            implements CustomPacketPayload {
        public static final Type<View> TYPE = new Type<>(OpenChannel.id("transmitter_view"));
        public static final StreamCodec<ByteBuf, View> STREAM_CODEC = StreamCodec.composite(
                KIND_CODEC, View::kind,
                BlockPos.STREAM_CODEC, View::at,
                ByteBufCodecs.VAR_INT, View::bay,
                ByteBufCodecs.stringUtf8(LABEL_LIMIT), View::current,
                Choice.STREAM_CODEC.apply(ByteBufCodecs.list(MOST_CHOICES)), View::choices,
                View::new);

        @Override
        public Type<View> type() { return TYPE; }

        static void handle(View view, IPayloadContext context) {
            if (net.neoforged.fml.loading.FMLEnvironment.dist != net.neoforged.api.distmarker.Dist.CLIENT) return;
            dev.openchannel.client.TransmitterPickScreen.show(view);
        }
    }

    public record Bind(Kind kind, BlockPos at, int bay, BlockPos rack, int targetBay) implements CustomPacketPayload {
        public static final Type<Bind> TYPE = new Type<>(OpenChannel.id("transmitter_bind"));
        public static final StreamCodec<ByteBuf, Bind> STREAM_CODEC = StreamCodec.composite(
                KIND_CODEC, Bind::kind,
                BlockPos.STREAM_CODEC, Bind::at,
                ByteBufCodecs.VAR_INT, Bind::bay,
                BlockPos.STREAM_CODEC, Bind::rack,
                ByteBufCodecs.VAR_INT, Bind::targetBay,
                Bind::new);

        @Override
        public Type<Bind> type() { return TYPE; }

        static void handle(Bind payload, IPayloadContext context) {
            ServerPlayer player = allowed(context, payload.kind(), payload.at());
            if (player == null) return;
            ServerLevel level = player.serverLevel();
            ModuleNode.Id target = new ModuleNode.Id(payload.rack(), payload.targetBay());
            Transmitter.Result result = switch (payload.kind()) {
                case STATION -> level.getBlockEntity(payload.at()) instanceof StationBlockEntity station
                        ? Transmitter.bindSource(level, station, target) : Transmitter.Result.NOT_TRANSMITTER;
                case TRANSMITTER -> Transmitter.bindController(level, new ModuleNode.Id(payload.at(), payload.bay()),
                        target);
            };
            report(player, result);
            send(player, payload.kind(), payload.at(), payload.bay());
        }
    }

    public record Clear(Kind kind, BlockPos at, int bay) implements CustomPacketPayload {
        public static final Type<Clear> TYPE = new Type<>(OpenChannel.id("transmitter_clear"));
        public static final StreamCodec<ByteBuf, Clear> STREAM_CODEC = StreamCodec.composite(
                KIND_CODEC, Clear::kind,
                BlockPos.STREAM_CODEC, Clear::at,
                ByteBufCodecs.VAR_INT, Clear::bay,
                Clear::new);

        @Override
        public Type<Clear> type() { return TYPE; }

        static void handle(Clear payload, IPayloadContext context) {
            ServerPlayer player = allowed(context, payload.kind(), payload.at());
            if (player == null) return;
            ServerLevel level = player.serverLevel();
            switch (payload.kind()) {
                case STATION -> {
                    if (level.getBlockEntity(payload.at()) instanceof StationBlockEntity station) {
                        Transmitter.clearSource(station);
                    }
                }
                case TRANSMITTER -> Transmitter.clearController(level, new ModuleNode.Id(payload.at(), payload.bay()));
            }
            send(player, payload.kind(), payload.at(), payload.bay());
        }
    }

    public record Open(Kind kind, BlockPos at, int bay) implements CustomPacketPayload {
        public static final Type<Open> TYPE = new Type<>(OpenChannel.id("transmitter_open"));
        public static final StreamCodec<ByteBuf, Open> STREAM_CODEC = StreamCodec.composite(
                KIND_CODEC, Open::kind,
                BlockPos.STREAM_CODEC, Open::at,
                ByteBufCodecs.VAR_INT, Open::bay,
                Open::new);

        @Override
        public Type<Open> type() { return TYPE; }

        static void handle(Open payload, IPayloadContext context) {
            ServerPlayer player = allowed(context, payload.kind(), payload.at());
            if (player != null) send(player, payload.kind(), payload.at(), payload.bay());
        }
    }

    @Nullable
    private static ServerPlayer allowed(IPayloadContext context, Kind kind, BlockPos at) {
        if (!(context.player() instanceof ServerPlayer player)) return null;
        if (!RATE_LIMITER.tryAcquire(player.getUUID(), player.level().getGameTime())) return null;
        if (!dev.openchannel.world.BlockAnchors.within(player, at, REACH)) return null;
        var entity = player.serverLevel().getBlockEntity(at);
        boolean right = kind == Kind.STATION ? entity instanceof StationBlockEntity : entity instanceof RackBlockEntity;
        return right ? player : null;
    }

    private static void report(ServerPlayer player, Transmitter.Result result) {
        String key = switch (result) {
            case DONE, NOT_BOUND -> null;
            case NOT_TRANSMITTER -> "message.openchannel.transmitter_gone";
            case NOT_CONTROLLER -> "message.openchannel.transmitter_controller_gone";
            case NO_SITE -> "message.openchannel.transmitter_no_site";
            case WRONG_SITE -> "message.openchannel.transmitter_wrong_site";
            case TAKEN -> "message.openchannel.transmitter_taken";
        };
        if (key != null) {
            player.displayClientMessage(Component.translatable(key).withStyle(ChatFormatting.RED), true);
        }
    }

    public static void send(ServerPlayer player, Kind kind, BlockPos at, int bay) {
        View view = viewOf(player.serverLevel(), kind, at, bay);
        if (view != null) PacketDistributor.sendToPlayer(player, view);
    }

    private static String cut(String label) {
        return label.length() > LABEL_LIMIT ? label.substring(0, LABEL_LIMIT) : label;
    }

    @Nullable
    private static View viewOf(ServerLevel level, Kind kind, BlockPos at, int bay) {
        RackModuleStore store = RackModuleStore.of(level);
        List<Choice> choices = new ArrayList<>();
        String current = "";
        if (kind == Kind.STATION) {
            if (!(level.getBlockEntity(at) instanceof StationBlockEntity station)) return null;
            ModuleNode.Id bound = station.transmitter();
            if (bound != null) current = Transmitter.label(bound);
            UUID site = station.siteId();
            if (site != null) {
                for (RackModuleStore.Found found : store.installedOn(site)) {
                    if (!Transmitter.isTransmitter(found.stack())) continue;
                    ModuleNode.Id id = new ModuleNode.Id(found.rackAt(), found.bay());
                    UUID feeding = Transmitter.feeding(level, id);
                    choices.add(new Choice(found.rackAt(), found.bay(), cut(Transmitter.label(id)), id.equals(bound),
                            feeding != null && !feeding.equals(station.stationId())));
                }
            }
        } else {
            if (!(level.getBlockEntity(at) instanceof RackBlockEntity rack)) return null;
            ModuleNode.Id self = new ModuleNode.Id(at, bay);
            ModuleNode.Id bound = Transmitter.controllerOf(level, self);
            if (bound != null) current = Transmitter.controllerLabel(level, bound);
            UUID site = rack.siteId() != null ? rack.siteId() : store.siteOf(at);
            if (site != null) {
                for (RackModuleStore.Found found : store.installedOn(site)) {
                    if (!AntennaController.isController(found.stack())) continue;
                    ModuleNode.Id id = new ModuleNode.Id(found.rackAt(), found.bay());
                    choices.add(new Choice(found.rackAt(), found.bay(), cut(Transmitter.controllerLabel(level, id)),
                            id.equals(bound), false));
                }
            }
        }
        choices.sort(Comparator.comparing((Choice c) -> c.rack()).thenComparingInt(Choice::bay));
        if (choices.size() > MOST_CHOICES) choices = new ArrayList<>(choices.subList(0, MOST_CHOICES));
        return new View(kind, at, bay, cut(current), choices);
    }
}

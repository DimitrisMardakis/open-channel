package dev.openchannel.draft;

import dev.openchannel.OpenChannel;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.block.BlockRadioRegistry;
import dev.openchannel.block.RadioBlockEntity;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.modules.LandlineRack;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.CommandRateLimiter;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.signal.TerrainMemory;
import dev.openchannel.signal.WorldTerrain;
import dev.openchannel.station.Station;
import dev.openchannel.station.StationStore;
import dev.openchannel.world.BlockAnchors;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

public final class DraftPayloads {
    public static final int SHEETS_AT_ONCE = 16;
    private static final double REACH = 8.0;
    private static final int MOST_LIVE = 64;
    private static final int COARSE_KEPT_TICKS = 600;
    private static final int LOADED_KEPT_TICKS = 200;
    private static final int COARSE_KEPT = 512;
    private static final CommandRateLimiter EDITS = new CommandRateLimiter(40, 2.0);
    private static final CommandRateLimiter REFRESHES = new CommandRateLimiter(5, 0.1);
    private static final CommandRateLimiter SHEETS = new CommandRateLimiter(160, 2.0);
    private static final Map<SheetKey, Coarse> COARSE = new HashMap<>();
    private static final Map<SheetKey, Long> REMEMBERED = new HashMap<>();

    public static Consumer<Plan> planShown = plan -> {};
    public static Consumer<GroundSheet> groundShown = sheet -> {};
    public static Consumer<Towers> towersShown = towers -> {};

    private record SheetKey(ResourceKey<Level> dimension, GroundSheet.Key key) {}

    private record Coarse(GroundSheet sheet, long tick) {}

    private DraftPayloads() {}

    public static void register(PayloadRegistrar registrar) {
        registrar.playToClient(Plan.TYPE, Plan.STREAM_CODEC, (plan, context) -> planShown.accept(plan))
                .playToClient(Ground.TYPE, Ground.STREAM_CODEC, (ground, context) -> groundShown.accept(ground.sheet()))
                .playToClient(Towers.TYPE, Towers.STREAM_CODEC, (towers, context) -> towersShown.accept(towers))
                .playToServer(Put.TYPE, Put.STREAM_CODEC, Put::handle)
                .playToServer(Remove.TYPE, Remove.STREAM_CODEC, Remove::handle)
                .playToServer(Refresh.TYPE, Refresh.STREAM_CODEC, Refresh::handle)
                .playToServer(Ask.TYPE, Ask.STREAM_CODEC, Ask::handle);
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            EDITS.forget(event.getEntity().getUUID());
            REFRESHES.forget(event.getEntity().getUUID());
            SHEETS.forget(event.getEntity().getUUID());
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            EDITS.clear();
            SHEETS.clear();
            COARSE.clear();
            REMEMBERED.clear();
        });
    }

    public static void open(ServerPlayer player, DraftingTableBlockEntity table) {
        PacketDistributor.sendToPlayer(player, plan(player, table, true));
        PacketDistributor.sendToPlayer(player, new Towers(table.getBlockPos(),
                DraftTower.of(player.serverLevel(), player.getUUID(), player.position())));
    }

    private static Plan plan(ServerPlayer player, DraftingTableBlockEntity table, boolean open) {
        return new Plan(table.getBlockPos(), table.pins(), open, live(player.serverLevel(), player.getUUID()));
    }

    public static List<DraftLive> live(ServerLevel level, UUID player) {
        List<DraftLive> out = new ArrayList<>();
        Set<UUID> sites = RackModuleStore.of(level).sitesWith(rack -> LandlineRack.belongsTo(rack, player));
        for (Station station : StationStore.of(level.getServer()).all()) {
            if (out.size() >= MOST_LIVE) break;
            if (!station.dimension().equals(level.dimension()) || station.site() == null
                    || !sites.contains(station.site().siteId())) continue;
            boolean active = station.playing();
            out.add(new DraftLive(station.at().getX(), station.at().getZ(), station.name(),
                    DraftLive.Kind.STATION, active ? "ON AIR" : station.on() ? "NO SOURCE" : "OFF", active));
        }
        for (RadioNetwork.RadioDevice radio : RadioNetwork.snapshot().byId().values()) {
            if (out.size() >= MOST_LIVE) break;
            if (radio.holder() != null || !radio.dimension().equals(level.dimension())) continue;
            RadioBlockEntity placed = BlockRadioRegistry.get(radio.id());
            if (placed == null || !placed.belongsTo(player)) continue;
            out.add(new DraftLive((int) Math.floor(radio.position().x), (int) Math.floor(radio.position().z),
                    "Radio", DraftLive.Kind.RADIO, BandPlan.DEFAULT.display(radio.frequency()),
                    radio.transmits() || radio.receives()));
        }
        return List.copyOf(out);
    }

    public static void survey(ServerLevel level, TerrainMemory memory, GroundSheet.Key key, Consumer<GroundSheet> then) {
        if (key.scale() == 0) rememberLoaded(level, memory, key);
        memory.survey(key.x() * key.tiles(), key.z() * key.tiles(), key.tiles(), GroundSheet.CELLS,
                heights -> then.accept(new GroundSheet(key, heights)));
    }

    private static void rememberLoaded(ServerLevel level, TerrainMemory memory, GroundSheet.Key key) {
        SheetKey sheet = new SheetKey(level.dimension(), key);
        Long before = REMEMBERED.get(sheet);
        long now = level.getGameTime();
        if (before != null && now - before < LOADED_KEPT_TICKS) return;
        if (REMEMBERED.size() >= COARSE_KEPT) REMEMBERED.clear();
        REMEMBERED.put(sheet, now);
        int firstX = key.x() * TerrainMemory.TILE_CHUNKS, firstZ = key.z() * TerrainMemory.TILE_CHUNKS;
        for (int x = firstX; x < firstX + TerrainMemory.TILE_CHUNKS; x++) {
            for (int z = firstZ; z < firstZ + TerrainMemory.TILE_CHUNKS; z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk != null) memory.remember(chunk);
            }
        }
    }

    @Nullable
    private static DraftingTableBlockEntity tableFor(IPayloadContext context, BlockPos at) {
        if (!(context.player() instanceof ServerPlayer player) || !BlockAnchors.within(player, at, REACH)) return null;
        return player.serverLevel().getBlockEntity(at) instanceof DraftingTableBlockEntity table ? table : null;
    }

    private static boolean mayEdit(IPayloadContext context) {
        return EDITS.tryAcquire(context.player().getUUID(), context.player().level().getGameTime());
    }

    private static void show(IPayloadContext context, DraftingTableBlockEntity table) {
        for (ServerPlayer near : ((ServerLevel) context.player().level()).players()) {
            if (BlockAnchors.within(near, table.getBlockPos(), REACH)) {
                PacketDistributor.sendToPlayer(near, plan(near, table, false));
            }
        }
    }

    public record Plan(BlockPos at, List<DraftPin> pins, boolean open, List<DraftLive> live)
            implements CustomPacketPayload {
        public static final Type<Plan> TYPE = new Type<>(OpenChannel.id("draft_plan"));
        public static final StreamCodec<ByteBuf, Plan> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Plan::at,
                DraftPin.STREAM_CODEC.apply(ByteBufCodecs.list(DraftingTableBlockEntity.MOST_PINS)), Plan::pins,
                ByteBufCodecs.BOOL, Plan::open,
                DraftLive.STREAM_CODEC.apply(ByteBufCodecs.list(MOST_LIVE)), Plan::live,
                Plan::new);

        public Plan {
            pins = List.copyOf(pins);
            live = List.copyOf(live);
        }

        public Plan(BlockPos at, List<DraftPin> pins, boolean open) {
            this(at, pins, open, List.of());
        }

        @Override
        public Type<Plan> type() {
            return TYPE;
        }
    }

    public record Towers(BlockPos at, List<DraftTower> towers) implements CustomPacketPayload {
        public static final Type<Towers> TYPE = new Type<>(OpenChannel.id("draft_towers"));
        public static final StreamCodec<ByteBuf, Towers> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Towers::at,
                DraftTower.STREAM_CODEC.apply(ByteBufCodecs.list(DraftTower.MOST_TOWERS)), Towers::towers,
                Towers::new);

        public Towers {
            towers = List.copyOf(towers);
        }

        @Override
        public Type<Towers> type() {
            return TYPE;
        }
    }

    public record Ground(GroundSheet sheet) implements CustomPacketPayload {
        public static final Type<Ground> TYPE = new Type<>(OpenChannel.id("draft_ground"));
        public static final StreamCodec<ByteBuf, Ground> STREAM_CODEC =
                GroundSheet.STREAM_CODEC.map(Ground::new, Ground::sheet);

        @Override
        public Type<Ground> type() {
            return TYPE;
        }
    }

    public record Put(BlockPos at, DraftPin pin) implements CustomPacketPayload {
        public static final Type<Put> TYPE = new Type<>(OpenChannel.id("draft_put"));
        public static final StreamCodec<ByteBuf, Put> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Put::at, DraftPin.STREAM_CODEC, Put::pin, Put::new);

        @Override
        public Type<Put> type() {
            return TYPE;
        }

        private static void handle(Put payload, IPayloadContext context) {
            DraftingTableBlockEntity table = tableFor(context, payload.at());
            if (table == null || !mayEdit(context)) return;
            table.put(payload.pin().checked(OpenChannelConfig.bandOrDefault()));
            show(context, table);
        }
    }

    public record Remove(BlockPos at, UUID pin) implements CustomPacketPayload {
        public static final Type<Remove> TYPE = new Type<>(OpenChannel.id("draft_remove"));
        public static final StreamCodec<ByteBuf, Remove> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Remove::at, UUIDUtil.STREAM_CODEC, Remove::pin, Remove::new);

        @Override
        public Type<Remove> type() {
            return TYPE;
        }

        private static void handle(Remove payload, IPayloadContext context) {
            DraftingTableBlockEntity table = tableFor(context, payload.at());
            if (table == null || !mayEdit(context)) return;
            table.remove(payload.pin());
            show(context, table);
        }
    }

    public record Ask(BlockPos at, List<GroundSheet.Key> sheets) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(OpenChannel.id("draft_ask"));
        public static final StreamCodec<ByteBuf, Ask> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Ask::at,
                GroundSheet.Key.STREAM_CODEC.apply(ByteBufCodecs.list(SHEETS_AT_ONCE)), Ask::sheets,
                Ask::new);

        @Override
        public Type<Ask> type() {
            return TYPE;
        }

        private static void handle(Ask payload, IPayloadContext context) {
            if (tableFor(context, payload.at()) == null) return;
            ServerPlayer player = (ServerPlayer) context.player();
            ServerLevel level = player.serverLevel();
            TerrainMemory memory = level.dimensionType().hasCeiling() ? null : WorldTerrain.of(level);
            for (GroundSheet.Key key : payload.sheets()) {
                if (!key.inTheWorld()) continue;
                for (int cost = 0; cost < key.tiles(); cost++) {
                    if (!SHEETS.tryAcquire(player.getUUID(), level.getGameTime())) return;
                }
                send(player, level, memory, key);
            }
        }

        private static void send(ServerPlayer player, ServerLevel level, @Nullable TerrainMemory memory,
                                 GroundSheet.Key key) {
            if (memory == null) {
                PacketDistributor.sendToPlayer(player, new Ground(new GroundSheet(key, new short[0])));
                return;
            }
            SheetKey coarse = new SheetKey(level.dimension(), key);
            Coarse had = key.scale() == 0 ? null : COARSE.get(coarse);
            if (had != null && level.getGameTime() - had.tick() < COARSE_KEPT_TICKS) {
                PacketDistributor.sendToPlayer(player, new Ground(had.sheet()));
                return;
            }
            survey(level, memory, key, sheet -> level.getServer().execute(() -> {
                if (key.scale() > 0) {
                    if (COARSE.size() >= COARSE_KEPT) COARSE.clear();
                    COARSE.put(coarse, new Coarse(sheet, level.getGameTime()));
                }
                if (!player.hasDisconnected()) PacketDistributor.sendToPlayer(player, new Ground(sheet));
            }));
        }
    }

    public record Refresh(BlockPos at) implements CustomPacketPayload {
        public static final Type<Refresh> TYPE = new Type<>(OpenChannel.id("draft_refresh"));
        public static final StreamCodec<ByteBuf, Refresh> STREAM_CODEC =
                BlockPos.STREAM_CODEC.map(Refresh::new, Refresh::at);

        @Override
        public Type<Refresh> type() {
            return TYPE;
        }

        private static void handle(Refresh payload, IPayloadContext context) {
            DraftingTableBlockEntity table = tableFor(context, payload.at());
            if (table == null) return;
            ServerPlayer player = (ServerPlayer) context.player();
            if (!REFRESHES.tryAcquire(player.getUUID(), player.level().getGameTime())) return;
            PacketDistributor.sendToPlayer(player, plan(player, table, false));
        }
    }
}

package dev.openchannel.radio;

import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.AntennaController;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.signal.AntennaMode;
import dev.openchannel.signal.Feeder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class ControllerWindow {
    private static final int REFRESH_TICKS = 20;

    private record Watch(BlockPos at, int bay) {}

    private static final Map<UUID, Watch> WATCHING = new HashMap<>();

    private ControllerWindow() {}

    public static void open(ServerPlayer player, RackBlockEntity rack, int bay) {
        BlockPos at = rack.getBlockPos().immutable();
        AntennaController.claim(player.serverLevel(), at, bay, player.getUUID());
        WATCHING.put(player.getUUID(), new Watch(at, bay));
        send(player, at, bay);
    }

    public static void close(UUID player) {
        WATCHING.remove(player);
    }

    public static void clear() {
        WATCHING.clear();
    }

    public static void send(ServerPlayer player, BlockPos at, int bay) {
        PacketDistributor.sendToPlayer(player, viewOf(player, at, bay));
    }

    public static void tick(MinecraftServer server) {
        if (WATCHING.isEmpty() || server.getTickCount() % REFRESH_TICKS != 0) return;
        List<UUID> gone = new ArrayList<>();
        for (Map.Entry<UUID, Watch> watching : WATCHING.entrySet()) {
            ServerPlayer player = server.getPlayerList().getPlayer(watching.getKey());
            if (player == null) {
                gone.add(watching.getKey());
                continue;
            }
            Watch watch = watching.getValue();
            PacketDistributor.sendToPlayer(player, viewOf(player, watch.at(), watch.bay()));
        }
        gone.forEach(WATCHING::remove);
    }

    private static ControllerView gone(BlockPos at, int bay) {
        return new ControllerView(at, bay, false, false, "", false, false, null, false, 0, Feeder.NONE, "",
                AntennaMode.RELAYING, List.of(), List.of(), true, false, false, 0, List.of());
    }

    private static ControllerView viewOf(ServerPlayer player, BlockPos at, int bay) {
        ServerLevel level = player.serverLevel();
        ItemStack stack = AntennaController.unit(level, at, bay);
        if (stack == null) return gone(at, bay);
        UUID site = level.getBlockEntity(at) instanceof RackBlockEntity rack ? rack.siteId() : null;
        if (site == null) site = RackModuleStore.of(level).siteOf(at);
        AntennaStore store = AntennaStore.of(level);
        BlockPos bound = AntennaController.bound(stack);
        AntennaStore.Snapshot base = bound == null ? null : store.snapshotOf(bound);
        List<ControllerView.Base> bases = new ArrayList<>();
        if (site != null) {
            Set<BlockPos> taken = new HashSet<>();
            for (RackModuleStore.Found found : RackModuleStore.of(level).installedOn(site)) {
                if (found.rackAt().equals(at) && found.bay() == bay) continue;
                if (!AntennaController.isController(found.stack())) continue;
                BlockPos one = AntennaController.bound(found.stack());
                if (one != null) taken.add(one);
            }
            for (AntennaStore.Base one : store.basesOnSite(site)) {
                bases.add(new ControllerView.Base(one.at(), one.name(), one.mastBlocks(), one.feeder(),
                        taken.contains(one.at())));
            }
        }
        boolean standing = base != null;
        boolean onSite = base != null && base.cabled() != null && site != null
                && base.cabled().siteId().equals(site);
        int siteWired = site == null ? 0 : store.wiredTo(site);
        return new ControllerView(at, bay, true,
                AntennaController.owner(stack) != null, AntennaController.key(stack),
                AntennaController.locked(stack), AntennaController.mayChange(stack, player.getUUID()),
                bound, standing,
                base == null ? 0 : base.mastBlocks(), base == null ? Feeder.NONE : base.feeder(),
                base == null ? "" : base.name(), base == null ? AntennaMode.RELAYING : base.mode(),
                base == null ? List.of() : base.frequencies(), base == null ? List.of() : base.blocked(),
                base == null || base.everything(), base != null && base.siteList(), onSite, siteWired, bases);
    }
}

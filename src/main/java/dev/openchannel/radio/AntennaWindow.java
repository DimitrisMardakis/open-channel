package dev.openchannel.radio;

import dev.openchannel.block.AntennaBlockEntity;
import dev.openchannel.block.AntennaMast;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.Relay;
import dev.openchannel.signal.SignalModel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class AntennaWindow {
    private static final int REFRESH_TICKS = 20;

    private static final Map<UUID, BlockPos> WATCHING = new java.util.HashMap<>();

    private AntennaWindow() {}

    public static void open(ServerPlayer player, AntennaBlockEntity antenna) {
        WATCHING.put(player.getUUID(), antenna.getBlockPos().immutable());
        send(player, antenna);
    }

    public static void close(UUID player) {
        WATCHING.remove(player);
    }

    public static void send(ServerPlayer player, AntennaBlockEntity antenna) {
        AntennaView view = viewOf(player, antenna);
        if (view != null) PacketDistributor.sendToPlayer(player, view);
    }

    public static void refresh(ServerLevel level, BlockPos at) {
        if (WATCHING.isEmpty()) return;
        for (Map.Entry<UUID, BlockPos> watching : WATCHING.entrySet()) {
            if (!watching.getValue().equals(at)) continue;
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(watching.getKey());
            if (player != null && level.getBlockEntity(at) instanceof AntennaBlockEntity antenna) {
                send(player, antenna);
            }
        }
    }

    public static void tick(net.minecraft.server.MinecraftServer server) {
        if (WATCHING.isEmpty() || server.getTickCount() % REFRESH_TICKS != 0) return;
        List<UUID> gone = new ArrayList<>();
        for (Map.Entry<UUID, BlockPos> watching : WATCHING.entrySet()) {
            ServerPlayer player = server.getPlayerList().getPlayer(watching.getKey());
            if (player == null) {
                gone.add(watching.getKey());
                continue;
            }
            AntennaView view = viewOf(player, player.serverLevel().getBlockEntity(watching.getValue())
                    instanceof AntennaBlockEntity antenna ? antenna : null, watching.getValue());
            if (view != null) PacketDistributor.sendToPlayer(player, view);
        }
        gone.forEach(WATCHING::remove);
    }

    @Nullable
    private static AntennaView viewOf(ServerPlayer player, AntennaBlockEntity antenna) {
        return viewOf(player, antenna, antenna.getBlockPos());
    }

    @Nullable
    private static AntennaView viewOf(ServerPlayer player, @Nullable AntennaBlockEntity antenna, BlockPos at) {
        SignalModel signal = OpenChannelConfig.signalModel();
        if (antenna == null) {
            return new AntennaView(at, "", dev.openchannel.signal.AntennaMode.OFF, 0, Feeder.NONE, 0, 0, 0,
                    List.of(), false, "", false, false, false, false, AntennaView.Structure.GONE, List.of());
        }
        ServerLevel level = player.serverLevel();
        AntennaMast.Measure mast = AntennaMast.measure(level, at);
        AntennaView.Structure structure = mast.counted() == 0 ? AntennaView.Structure.NO_MAST
                : mast.held() ? AntennaView.Structure.GOOD
                : AntennaView.Structure.NEEDS_STAY;

        List<AntennaView.Neighbour> neighbours = new ArrayList<>();
        UUID id = AntennaStore.of(level).idAt(at);
        Relay built = RadioNetwork.snapshot().relays().get(level.dimension());
        if (id != null && built != null) {
            for (Relay.Neighbour one : built.neighbours(id)) {
                if (neighbours.size() >= AntennaView.MAX_NEIGHBOURS) break;
                neighbours.add(new AntennaView.Neighbour(one.id(), one.name(), one.mode(), one.mastBlocks(),
                        one.distanceBlocks(), one.quality()));
            }
        }

        double feedline = antenna.feeder().lossDb(antenna.mastBlocks());
        double gain = Antenna.gainOf(antenna.mastBlocks()) - feedline
                - (antenna.cabled() == null ? 0.0 : antenna.cabled().lossDb())
                - (antenna.duplexed() ? Antenna.DUPLEXER_DB : 0.0);
        boolean canRelay = antenna.duplexed() || antenna.cabled() != null;
        double reach = Math.pow(10, (signal.transmitPowerDb() + 2 * gain - signal.clearMarginDb()) / 20);
        return new AntennaView(at, antenna.antennaName(), antenna.mode(), antenna.mastBlocks(), antenna.feeder(),
                gain, feedline, reach,
                List.copyOf(new java.util.TreeSet<>(antenna.frequencies())), antenna.passesEverything(),
                antenna.key(), antenna.locked(), antenna.owner() != null,
                antenna.mayChange(player.getUUID()), canRelay, structure, neighbours);
    }
}

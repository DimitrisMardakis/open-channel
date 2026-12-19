package dev.openchannel.signal;

import dev.openchannel.network.SignalAudioPayload;
import dev.openchannel.network.SignalPayload;
import dev.openchannel.network.SignalFilterPayload;
import dev.openchannel.network.SignalPitchPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class SignalSync {
    public static final int INTERVAL_TICKS = 4;

    public static final SignalReports REPORTS = new SignalReports();

    private SignalSync() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
            if (event.getServer().getTickCount() % INTERVAL_TICKS == 0) send(event.getServer());
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event ->
                REPORTS.forget(event.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> REPORTS.clear());
    }

    private static void send(MinecraftServer server) {
        Map<UUID, List<SignalReports.Update>> updates = REPORTS.collectUpdates(System.currentTimeMillis());
        updates.forEach((listener, list) -> {
            ServerPlayer player = server.getPlayerList().getPlayer(listener);
            if (player == null) return;
            for (int from = 0; from < list.size(); from += SignalPayload.MAX_UPDATES) {
                List<SignalReports.Update> part = list.subList(from, Math.min(list.size(), from + SignalPayload.MAX_UPDATES));
                PacketDistributor.sendToPlayer(player, new SignalPayload(List.copyOf(part)));
            }
        });
        Map<UUID, List<SignalReports.PitchUpdate>> pitches = REPORTS.collectPitchUpdates(System.currentTimeMillis());
        pitches.forEach((listener, list) -> {
            ServerPlayer player = server.getPlayerList().getPlayer(listener);
            if (player == null) return;
            for (int from = 0; from < list.size(); from += SignalPitchPayload.MAX_UPDATES) {
                List<SignalReports.PitchUpdate> part =
                        list.subList(from, Math.min(list.size(), from + SignalPitchPayload.MAX_UPDATES));
                PacketDistributor.sendToPlayer(player, new SignalPitchPayload(List.copyOf(part)));
            }
        });
        Map<UUID, List<SignalReports.AudioUpdate>> audio = REPORTS.collectAudioUpdates(System.currentTimeMillis());
        audio.forEach((listener, list) -> {
            ServerPlayer player = server.getPlayerList().getPlayer(listener);
            if (player == null) return;
            for (int from = 0; from < list.size(); from += SignalAudioPayload.MAX_UPDATES) {
                List<SignalReports.AudioUpdate> part =
                        list.subList(from, Math.min(list.size(), from + SignalAudioPayload.MAX_UPDATES));
                PacketDistributor.sendToPlayer(player, new SignalAudioPayload(List.copyOf(part)));
            }
        });
        Map<UUID, List<SignalReports.FilterUpdate>> filters = REPORTS.collectFilterUpdates(System.currentTimeMillis());
        filters.forEach((listener, list) -> {
            ServerPlayer player = server.getPlayerList().getPlayer(listener);
            if (player == null) return;
            for (int from = 0; from < list.size(); from += SignalFilterPayload.MAX_UPDATES) {
                List<SignalReports.FilterUpdate> part =
                        list.subList(from, Math.min(list.size(), from + SignalFilterPayload.MAX_UPDATES));
                PacketDistributor.sendToPlayer(player, new SignalFilterPayload(List.copyOf(part)));
            }
        });
    }
}

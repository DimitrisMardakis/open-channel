package dev.openchannel.radio;

import dev.openchannel.radio.RadioNetwork.RadioDevice;
import dev.openchannel.radio.RadioNetwork.Snapshot;
import dev.openchannel.signal.Relay;
import dev.openchannel.station.StationBroadcaster;
import dev.openchannel.station.StationRouting;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

public final class Hearing {
    private static final int KEEP_TICKS = 20;

    public record Heard(ScrambleCode code, float quality) {}

    private record Kept(long at, Hearing hearing) {}

    private static final Map<ResourceKey<Level>, Kept> KEPT = new HashMap<>();

    @Nullable
    private final Relay relay;
    private final List<Repeaters.Start<UUID>> starts = new ArrayList<>();
    private final List<Repeaters.Carry<UUID>> carried;

    public Hearing(Snapshot snapshot, ResourceKey<Level> dimension, List<StationRouting.Airing> airings,
                   Predicate<UUID> speaking) {
        relay = snapshot.relays().get(dimension);
        if (relay == null || relay.isEmpty()) {
            carried = List.of();
            return;
        }
        snapshot.byHolder().forEach((holder, radios) -> {
            if (!speaking.test(holder)) return;
            for (RadioDevice from : radios) {
                if (!from.transmits() || !from.dimension().equals(dimension)) continue;
                starts.add(new Repeaters.Start<>(holder, from.frequency(), snapshot.reachOf(from, relay), 1f, List.of(),
                        from.code()));
            }
        });
        for (StationRouting.Airing airing : airings) {
            if (!airing.station().sounding() || !airing.station().dimension().equals(dimension)) continue;
            Repeaters.Start<UUID> start = StationRouting.sendingOf(snapshot, airing);
            if (start != null) starts.add(start);
        }
        carried = Repeaters.carry(relay, starts);
    }

    public static Hearing now(ServerLevel level) {
        long at = level.getGameTime();
        Kept kept = KEPT.get(level.dimension());
        if (kept != null && at >= kept.at() && at - kept.at() < KEEP_TICKS) return kept.hearing();
        long now = System.currentTimeMillis();
        Hearing hearing = new Hearing(RadioNetwork.snapshot(), level.dimension(), StationBroadcaster.airings(),
                holder -> RadioNetwork.SPEAKERS.isActive(holder, now));
        KEPT.put(level.dimension(), new Kept(at, hearing));
        return hearing;
    }

    static void clear() {
        KEPT.clear();
    }

    public boolean at(UUID antenna, Frequency frequency) {
        return heardAt(antenna, frequency) != null;
    }

    @Nullable
    public ScrambleCode soundAt(UUID antenna, Frequency frequency) {
        Heard heard = heardAt(antenna, frequency);
        return heard == null ? null : heard.code();
    }

    @Nullable
    public Heard heardAt(UUID antenna, Frequency frequency) {
        if (relay == null || starts.isEmpty()) return null;
        int tower = relay.indexOf(antenna);
        if (tower < 0) return null;
        float loudest = 0f;
        ScrambleCode sound = null;
        for (Repeaters.Start<UUID> start : starts) {
            float heard = start.frequency().equals(frequency) ? start.reach().at(tower) : 0f;
            if (heard <= loudest) continue;
            loudest = heard;
            sound = start.code();
        }
        for (Repeaters.Carry<UUID> carry : carried) {
            if (!carry.repeater().sends().equals(frequency)) continue;
            float heard = carry.heard() * relay.reachOf(carry.repeater()).at(tower);
            if (heard <= loudest) continue;
            loudest = heard;
            sound = carry.code();
        }
        return sound == null ? null : new Heard(sound, loudest);
    }
}

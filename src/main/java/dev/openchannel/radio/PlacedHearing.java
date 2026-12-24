package dev.openchannel.radio;

import dev.openchannel.radio.RadioNetwork.Link;
import dev.openchannel.station.StationBroadcaster;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

public final class PlacedHearing {
    public static final int NOTHING = 0;
    public static final int CLEAR = 1;
    public static final int SCRAMBLED = 2;
    private static final int KEEP_TICKS = 20;

    private static Map<UUID, Integer> kept = Map.of();
    private static long keptAt = Long.MIN_VALUE;

    private PlacedHearing() {}

    public static int of(UUID radio, long gameTime) {
        if (keptAt == Long.MIN_VALUE || gameTime < keptAt || gameTime - keptAt >= KEEP_TICKS) {
            long now = System.currentTimeMillis();
            kept = heard(RadioNetwork.snapshot(), StationBroadcaster.placedHeard(),
                    holder -> RadioNetwork.SPEAKERS.isActive(holder, now));
            keptAt = gameTime;
        }
        return kept.getOrDefault(radio, NOTHING);
    }

    public static Map<UUID, Integer> heard(RadioNetwork.Snapshot snapshot, Map<UUID, Integer> stations,
                                           Predicate<UUID> speaking) {
        Map<UUID, Integer> heard = new HashMap<>(stations);
        for (UUID holder : snapshot.byHolder().keySet()) {
            if (speaking.test(holder)) add(heard, snapshot.linksOf(holder));
        }
        return heard;
    }

    public static void add(Map<UUID, Integer> heard, Collection<Link> links) {
        for (Link link : links) {
            if (link.receiver().holder() != null) continue;
            heard.merge(link.receiver().id(), link.garbled() ? SCRAMBLED : CLEAR, Math::min);
        }
    }

    static void clear() {
        kept = Map.of();
        keptAt = Long.MIN_VALUE;
    }
}

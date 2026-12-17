package dev.openchannel.signal;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class SignalReports {
    public static final int MIN_CHANGE_PERCENT = 2;
    public static final long FORGET_AFTER_MILLIS = 5_000;

    private record Key(UUID listener, UUID channel) {}

    private record Report(float quality, long millis) {}

    public record Update(UUID channel, int percent) {}

    private final Map<Key, Report> latest = new ConcurrentHashMap<>();
    private final Map<Key, Integer> sent = new HashMap<>();

    public void report(UUID listener, UUID channel, float quality, long nowMillis) {
        latest.put(new Key(listener, channel), new Report(quality, nowMillis));
    }

    public static int percent(float quality) {
        return Math.clamp(Math.round(quality * 100f), 1, 100);
    }

    public Map<UUID, List<Update>> collectUpdates(long nowMillis) {
        Map<UUID, List<Update>> updates = new HashMap<>();
        Iterator<Map.Entry<Key, Report>> it = latest.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Key, Report> entry = it.next();
            Key key = entry.getKey();
            Report report = entry.getValue();
            if (nowMillis - report.millis() > FORGET_AFTER_MILLIS) {
                it.remove();
                sent.remove(key);
                continue;
            }
            int percent = percent(report.quality());
            Integer last = sent.get(key);
            if (last != null && Math.abs(last - percent) < MIN_CHANGE_PERCENT) continue;
            sent.put(key, percent);
            updates.computeIfAbsent(key.listener(), l -> new ArrayList<>()).add(new Update(key.channel(), percent));
        }
        sent.keySet().retainAll(latest.keySet());
        return updates;
    }

    public void forget(UUID listener) {
        latest.keySet().removeIf(key -> key.listener().equals(listener));
        sent.keySet().removeIf(key -> key.listener().equals(listener));
    }

    public void clear() {
        latest.clear();
        sent.clear();
    }
}

package dev.openchannel.signal;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class SpeakerActivity {
    public static final long ACTIVE_MILLIS = 3_000;

    private final Map<UUID, Long> lastSpoke = new ConcurrentHashMap<>();

    public void mark(UUID speaker, long nowMillis) {
        lastSpoke.put(speaker, nowMillis);
    }

    public boolean isActive(UUID speaker, long nowMillis) {
        return isActive(speaker, nowMillis, ACTIVE_MILLIS);
    }

    public boolean isActive(UUID speaker, long nowMillis, long withinMillis) {
        Long last = lastSpoke.get(speaker);
        return last != null && nowMillis - last < withinMillis;
    }

    public void prune(long nowMillis) {
        lastSpoke.values().removeIf(last -> nowMillis - last >= ACTIVE_MILLIS);
    }

    public void forget(UUID speaker) {
        lastSpoke.remove(speaker);
    }

    public void clear() {
        lastSpoke.clear();
    }
}

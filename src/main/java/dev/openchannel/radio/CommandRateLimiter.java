package dev.openchannel.radio;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class CommandRateLimiter {
    private record Bucket(double tokens, long tick) {}

    private final double burst;
    private final double perTick;
    private final Map<UUID, Bucket> buckets = new HashMap<>();

    public CommandRateLimiter(int burst, double perTick) {
        this.burst = burst;
        this.perTick = perTick;
    }

    public boolean tryAcquire(UUID player, long tick) {
        Bucket bucket = buckets.get(player);
        double tokens = bucket == null ? burst : Math.min(burst, bucket.tokens + (tick - bucket.tick) * perTick);
        if (tokens < 1) {
            buckets.put(player, new Bucket(tokens, tick));
            return false;
        }
        buckets.put(player, new Bucket(tokens - 1, tick));
        return true;
    }

    public void forget(UUID player) {
        buckets.remove(player);
    }

    public void clear() {
        buckets.clear();
    }
}

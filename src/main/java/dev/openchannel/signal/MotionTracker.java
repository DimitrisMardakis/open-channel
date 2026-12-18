package dev.openchannel.signal;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * world-space velocity tracker.
 */
public final class MotionTracker {
    private static final double MIN_SECONDS = 0.001;
    private static final double MAX_SECONDS = 0.75;
    private static final double MAX_STEP = 512.0;
    private static final int PRUNE_EVERY = 200;

    private record Sample(ResourceKey<Level> dimension, long nanos, Vec3 position, Vec3 velocity) {}

    private static final Map<UUID, Sample> SAMPLES = new ConcurrentHashMap<>();
    private static volatile long lastPrune;

    private MotionTracker() {}

    public static Vec3 velocity(UUID id, ResourceKey<Level> dimension, Vec3 position) {
        long now = System.nanoTime();
        Sample last = SAMPLES.get(id);
        Vec3 velocity = last != null && last.dimension().equals(dimension) ? last.velocity() : Vec3.ZERO;
        if (last != null && last.dimension().equals(dimension)) {
            double seconds = (now - last.nanos()) / 1.0e9;
            if (seconds > MIN_SECONDS && seconds < MAX_SECONDS) {
                Vec3 step = position.subtract(last.position());
                velocity = step.lengthSqr() <= MAX_STEP * MAX_STEP ? step.scale(1.0 / seconds) : Vec3.ZERO;
            }
        }
        SAMPLES.put(id, new Sample(dimension, now, position, velocity));
        prune(now);
        return velocity;
    }

    private static void prune(long now) {
        long last = lastPrune;
        if (now - last < 10_000_000_000L) return;
        if (!lastPrune(last, now)) return;
        SAMPLES.entrySet().removeIf(entry -> now - entry.getValue().nanos() > 5_000_000_000L);
    }

    private static boolean lastPrune(long expected, long now) {
        if (lastPrune != expected) return false;
        lastPrune = now;
        return true;
    }

    public static void clear() {
        SAMPLES.clear();
        lastPrune = System.nanoTime();
    }
}

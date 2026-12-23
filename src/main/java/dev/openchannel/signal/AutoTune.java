package dev.openchannel.signal;

import dev.openchannel.radio.Frequency;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

public final class AutoTune {
    public static final long CALIBRATION_MILLIS = 3_000L;
    private static final Map<UUID, State> STATES = new ConcurrentHashMap<>();
    private static final AtomicLong GENERATION = new AtomicLong();
    private static volatile LongSupplier clock = System::currentTimeMillis;

    private static final class State {
        private Frequency target;
        private Frequency tuned;
        private long startedAt;
    }

    private AutoTune() {}

    public static double lossDb(UUID id, Frequency frequency) {
        if (!AntennaMatching.mediumWave(frequency)) return 0.0;
        State state = STATES.computeIfAbsent(id, key -> new State());
        long now = clock.getAsLong();
        synchronized (state) {
            if (!frequency.equals(state.target)) {
                state.target = frequency;
                state.tuned = null;
                state.startedAt = now;
                GENERATION.incrementAndGet();
            }
            if (now - state.startedAt >= CALIBRATION_MILLIS) {
                if (!state.target.equals(state.tuned)) {
                    state.tuned = state.target;
                    GENERATION.incrementAndGet();
                }
                return AntennaMatching.AUTO_CENTER_LOSS_DB;
            }
            return AntennaMatching.AUTO_CALIBRATION_LOSS_DB;
        }
    }

    public static boolean calibrated(UUID id, Frequency frequency) {
        State state = STATES.get(id);
        if (state == null) return false;
        synchronized (state) {
            return frequency.equals(state.target) && frequency.equals(state.tuned);
        }
    }

    public static UUID branchOf(UUID id, int branch) {
        return new UUID(id.getMostSignificantBits(), id.getLeastSignificantBits() ^ (branch + 1L));
    }

    public static void forget(UUID id) {
        boolean known = STATES.remove(id) != null;
        for (int branch = 0; branch < 2; branch++) known |= STATES.remove(branchOf(id, branch)) != null;
        if (known) GENERATION.incrementAndGet();
    }

    public static long generation() {
        return GENERATION.get();
    }

    public static void setClock(LongSupplier source) {
        clock = source == null ? System::currentTimeMillis : source;
    }
}

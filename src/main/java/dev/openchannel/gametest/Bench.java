package dev.openchannel.gametest;

import net.minecraft.util.Mth;

import java.util.Random;
import java.util.UUID;

public final class Bench {
    public static final long UNIT_REFERENCE_NS = 41_000;

    private static final double MOST = 6.0;

    private static final int WORDS = 1 << 23;
    private static final int STEPS = 6_000;

    private static final int[] WALK = new int[WORDS];

    static {
        Random random = new Random(1);
        for (int i = 0; i < WORDS; i++) WALK[i] = random.nextInt(WORDS);
    }

    private static volatile int sink;

    private Bench() {}

    private static void unit() {
        int at = sink & (WORDS - 1);
        for (int i = 0; i < STEPS; i++) at = WALK[at];
        sink = at;
    }

    public static final class Ids {
        private final Random random;

        public Ids(long seed) {
            this.random = new Random(seed);
        }

        public UUID next() {
            return new UUID(random.nextLong(), random.nextLong());
        }
    }

    public static final class Load {
        private long nanos;
        private int samples;

        public void sample(boolean count) {
            long start = System.nanoTime();
            unit();
            long elapsed = System.nanoTime() - start;
            if (count) {
                nanos += elapsed;
                samples++;
            }
        }

        public double factor() {
            if (samples == 0) return 1.0;
            return Mth.clamp((double) nanos / samples / UNIT_REFERENCE_NS, 1.0, MOST);
        }

        public double allowance(double referenceMs) {
            return referenceMs * factor();
        }

        @Override
        public String toString() {
            return String.format("%.2fx", factor());
        }
    }
}

package dev.openchannel.voice;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class Howl {
    public record Settings(double loudness, double pitchHz, double ringSeconds, double quietest) {
        public static final Settings DEFAULTS = new Settings(0.25, 650.0, 1.0, 0.01);

        public Settings at(double volume) {
            return new Settings(loudness * volume, pitchHz, ringSeconds, quietest);
        }
    }

    private static final double SAMPLE_RATE = 48_000.0;
    private static final int DELAY = 2_880;
    private static final double LEAST_GAIN = 0.35;
    private static final double MOST_GAIN = 1.25;
    private static final double SEND_FULL_AT = 0.2;
    private static final double SHARPNESS = 1.5;
    private static final double PITCH_SPREAD = 0.15;
    private static final double RISE = perSample(0.3);
    private static final double FALL = perSample(0.12);
    private static final double GATE = perSample(0.005);
    private static final int HOLD_SAMPLES = 4_800;
    private static final long PAUSE_NANOS = 300_000_000L;
    private static final int MAX_CHANNELS = 4096;
    private static final Map<UUID, Loop> LOOPS = new ConcurrentHashMap<>();

    private static final class Loop {
        private final double[] line = new double[DELAY];
        private int at;
        private double level;
        private double open;
        private int hold;
        private double x1, x2, y1, y2;
        private long last;

        private void reset() {
            java.util.Arrays.fill(line, 0.0);
            level = open = x1 = x2 = y1 = y2 = 0.0;
            hold = 0;
        }

        private double loudest() {
            double most = 0.0;
            for (double sample : line) most = Math.max(most, Math.abs(sample));
            return most;
        }
    }

    private Howl() {}

    private static double perSample(double seconds) {
        return 1.0 - Math.exp(-1.0 / (seconds * SAMPLE_RATE));
    }

    public static short[] apply(UUID channel, short[] audio, float feedback, Settings settings, long nowNanos) {
        if (channel == null || audio.length == 0) return audio;
        if (settings.loudness() <= 0.0) {
            LOOPS.remove(channel);
            return audio;
        }
        Loop loop = LOOPS.get(channel);
        if (loop == null) {
            if (feedback <= 0f) return audio;
            if (LOOPS.size() >= MAX_CHANNELS) LOOPS.clear();
            loop = LOOPS.computeIfAbsent(channel, id -> new Loop());
            loop.last = nowNanos;
        }
        synchronized (loop) {
            if (nowNanos - loop.last > PAUSE_NANOS) loop.reset();
            loop.last = nowNanos;
            short[] out = run(loop, channel, audio, feedback, settings);
            if (feedback <= 0f && loop.loudest() < 1.0) LOOPS.remove(channel, loop);
            return out;
        }
    }

    private static short[] run(Loop loop, UUID channel, short[] audio, float feedback, Settings settings) {
        double energy = 0.0;
        for (short sample : audio) energy += (double) sample * sample;
        boolean voice = Math.sqrt(energy / audio.length) >= Math.max(1.0, settings.quietest() * Short.MAX_VALUE);
        if (voice) loop.hold = HOLD_SAMPLES;

        double spread = (Math.floorMod(channel.hashCode(), 1_001) / 500.0 - 1.0) * PITCH_SPREAD;
        double turn = 2.0 * Math.PI * settings.pitchHz() * (1.0 + spread) / SAMPLE_RATE;
        double alpha = Math.sin(turn) / (2.0 * SHARPNESS);
        double b = alpha / (1.0 + alpha), a1 = -2.0 * Math.cos(turn) / (1.0 + alpha), a2 = (1.0 - alpha) / (1.0 + alpha);
        double dying = Math.pow(10.0, -3.0 * DELAY / SAMPLE_RATE / settings.ringSeconds());
        double limit = settings.loudness() * Short.MAX_VALUE;

        short[] out = new short[audio.length];
        for (int i = 0; i < audio.length; i++) {
            loop.level += (feedback - loop.level) * (feedback > loop.level ? RISE : FALL);
            loop.open += ((loop.hold > 0 ? 1.0 : 0.0) - loop.open) * GATE;
            if (!voice && loop.hold > 0) loop.hold--;
            double ringing = LEAST_GAIN + (MOST_GAIN - LEAST_GAIN) * loop.level;
            double gain = Math.min(ringing, dying + (ringing - dying) * loop.open);
            double heard = loop.line[loop.at];
            double sent = audio[i] * loop.open * Math.min(1.0, loop.level / SEND_FULL_AT) + heard * gain;
            double passed = b * (sent - loop.x2) - a1 * loop.y1 - a2 * loop.y2;
            loop.x2 = loop.x1;
            loop.x1 = sent;
            loop.y2 = loop.y1;
            loop.y1 = passed;
            loop.line[loop.at] = limit * Math.tanh(passed / limit);
            loop.at = (loop.at + 1) % DELAY;
            out[i] = (short) Math.clamp(Math.round(audio[i] + heard), Short.MIN_VALUE, Short.MAX_VALUE);
        }
        return out;
    }

    public static void clear() {
        LOOPS.clear();
    }
}

package dev.openchannel.voice;

import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.radio.Modulation;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class RadioAudio {
    private static final double SAMPLE_RATE = 48_000.0;
    private static final double Q = 0.7071067811865476;
    private static final int MAX_FILTERS = 4096;
    private static final Map<UUID, Filter> FILTERS = new ConcurrentHashMap<>();

    private RadioAudio() {}

    public static short[] apply(UUID channel, short[] audio, float startQuality, float endQuality,
                                float pitch, Modulation modulation) {
        Modulation mode = modulation == null ? Modulation.FM : modulation;
        short[] processed = RadioStatic.apply(audio, startQuality, endQuality, pitch, mode);
        if (channel == null) return processed;
        Filter filter = FILTERS.get(channel);
        if (filter == null || filter.modulation != mode) {
            if (FILTERS.size() >= MAX_FILTERS) FILTERS.clear();
            filter = new Filter(mode);
            FILTERS.put(channel, filter);
        }
        return filter.apply(processed);
    }

    public static short[] atVolume(short[] audio, float start, float end) {
        if (start == 1f && end == 1f) return audio;
        short[] out = new short[audio.length];
        for (int i = 0; i < audio.length; i++) {
            out[i] = (short) Math.round(audio[i] * (start + (end - start) * i / audio.length));
        }
        return out;
    }

    public static void clear() {
        FILTERS.clear();
    }

    private static final class Filter {
        private final Modulation modulation;
        private final Biquad high;
        private final Biquad low;

        private Filter(Modulation modulation) {
            this.modulation = modulation;
            if (modulation == Modulation.AM) {
                high = Biquad.highPass(OpenChannelConfig.amHighPassHz(), SAMPLE_RATE, Q);
                low = Biquad.lowPass(OpenChannelConfig.amLowPassHz(), SAMPLE_RATE, Q);
            } else {
                high = Biquad.highPass(OpenChannelConfig.fmHighPassHz(), SAMPLE_RATE, Q);
                low = Biquad.lowPass(OpenChannelConfig.fmLowPassHz(), SAMPLE_RATE, Q);
            }
        }

        private short[] apply(short[] audio) {
            short[] out = new short[audio.length];
            for (int i = 0; i < audio.length; i++) {
                double sample = low.apply(high.apply(audio[i]));
                out[i] = (short) Math.clamp(Math.round(sample), Short.MIN_VALUE, Short.MAX_VALUE);
            }
            return out;
        }
    }

    private static final class Biquad {
        private final double b0;
        private final double b1;
        private final double b2;
        private final double a1;
        private final double a2;
        private double z1;
        private double z2;

        private Biquad(double b0, double b1, double b2, double a0, double a1, double a2) {
            this.b0 = b0 / a0;
            this.b1 = b1 / a0;
            this.b2 = b2 / a0;
            this.a1 = a1 / a0;
            this.a2 = a2 / a0;
        }

        private double apply(double x) {
            double y = b0 * x + z1;
            z1 = b1 * x - a1 * y + z2;
            z2 = b2 * x - a2 * y;
            return y;
        }

        private static Biquad lowPass(double hz, double sampleRate, double q) {
            double w0 = 2.0 * Math.PI * hz / sampleRate;
            double alpha = Math.sin(w0) / (2.0 * q);
            double cosine = Math.cos(w0);
            return new Biquad((1.0 - cosine) / 2.0, 1.0 - cosine, (1.0 - cosine) / 2.0,
                    1.0 + alpha, -2.0 * cosine, 1.0 - alpha);
        }

        private static Biquad highPass(double hz, double sampleRate, double q) {
            double w0 = 2.0 * Math.PI * hz / sampleRate;
            double alpha = Math.sin(w0) / (2.0 * q);
            double cosine = Math.cos(w0);
            return new Biquad((1.0 + cosine) / 2.0, -(1.0 + cosine), (1.0 + cosine) / 2.0,
                    1.0 + alpha, -2.0 * cosine, 1.0 - alpha);
        }
    }
}

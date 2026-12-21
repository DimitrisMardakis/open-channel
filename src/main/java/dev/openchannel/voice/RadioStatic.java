package dev.openchannel.voice;

import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.radio.Modulation;

import java.util.concurrent.ThreadLocalRandom;

public final class RadioStatic {
    static final float MIN_VOICE_GAIN = 0.35f;
    static final float MAX_NOISE = 0.18f;

    private RadioStatic() {}

    public static short[] apply(short[] audio, float quality) {
        return apply(audio, quality, quality);
    }

    public static short[] apply(short[] audio, float startQuality, float endQuality) {
        if (startQuality >= 1f && endQuality >= 1f) return audio;
        float q0 = Math.clamp(startQuality, 0f, 1f), q1 = Math.clamp(endQuality, 0f, 1f);

        ThreadLocalRandom random = ThreadLocalRandom.current();
        short[] out = new short[audio.length];
        float hiss = 0f;
        float last = Math.max(1, audio.length - 1);
        for (int i = 0; i < audio.length; i++) {
            float q = q0 + (q1 - q0) * (i / last);
            float voiceGain = MIN_VOICE_GAIN + (1f - MIN_VOICE_GAIN) * q;
            float weakness = 1f - q;
            float noiseLevel = MAX_NOISE * 32767f * weakness * (float) Math.sqrt(weakness);
            hiss = hiss * 0.55f + (random.nextFloat() * 2f - 1f) * 0.45f;
            float sample = audio[i] * voiceGain + hiss * noiseLevel;
            out[i] = (short) Math.clamp(Math.round(sample), Short.MIN_VALUE, Short.MAX_VALUE);
        }
        return out;
    }

    public static short[] apply(short[] audio, float startQuality, float endQuality, float pitch) {
        boolean clear = startQuality >= 1f && endQuality >= 1f;
        boolean unity = Math.abs(pitch - 1f) < 0.0001f;
        if (clear && unity) return audio;
        short[] source = unity ? audio : resample(audio, pitch);
        return clear ? source : apply(source, startQuality, endQuality);
    }

    public static short[] apply(short[] audio, float startQuality, float endQuality, float pitch,
                                Modulation modulation) {
        boolean clear = startQuality >= 1f && endQuality >= 1f;
        boolean unity = Math.abs(pitch - 1f) < 0.0001f;
        if (clear && unity) return audio;
        short[] source = unity ? audio : resample(audio, pitch);
        if (clear) return source;
        if (modulation != Modulation.AM) return fmCutouts(source, endQuality);
        float noiseGain = (float) OpenChannelConfig.amNoiseGain();
        float crackleRate = (float) OpenChannelConfig.amCrackleRate();
        float q0 = Math.clamp(startQuality, 0f, 1f), q1 = Math.clamp(endQuality, 0f, 1f);
        ThreadLocalRandom random = ThreadLocalRandom.current();
        short[] out = new short[source.length];
        float hiss = 0f;
        float crackle = 0f;
        float last = Math.max(1, source.length - 1);
        for (int i = 0; i < source.length; i++) {
            float q = q0 + (q1 - q0) * (i / last);
            float weakness = 1f - q;
            float voiceGain = q * q;
            hiss = hiss * 0.55f + (random.nextFloat() * 2f - 1f) * 0.45f;
            float noiseLevel = noiseGain * 32767f * (float) Math.pow(weakness, 1.25);
            float pop = 0f;
            if (random.nextFloat() < crackleRate * weakness) {
                crackle = (random.nextFloat() * 2f - 1f) * (0.4f + 0.6f * random.nextFloat());
            } else {
                crackle *= 0.82f;
            }
            pop = crackle * (0.15f + 0.45f * weakness) * 32767f;
            float sample = source[i] * voiceGain + hiss * noiseLevel + pop;
            out[i] = (short) Math.clamp(Math.round(sample), Short.MIN_VALUE, Short.MAX_VALUE);
        }
        return out;
    }

    private static short[] fmCutouts(short[] source, float quality) {
        float floor = (float) OpenChannelConfig.fmCutoutFloor();
        float ceil = (float) OpenChannelConfig.fmCutoutCeil();
        float q = Math.clamp(quality, 0f, 1f);
        if (q <= floor) return new short[source.length];
        if (q >= ceil) return source;
        float pass = (q - floor) / (ceil - floor);
        ThreadLocalRandom random = ThreadLocalRandom.current();
        short[] out = new short[source.length];
        for (int from = 0; from < source.length; from += 480) {
            if (random.nextFloat() < pass) {
                System.arraycopy(source, from, out, from, Math.min(480, source.length - from));
            }
        }
        return out;
    }

    private static short[] resample(short[] audio, float pitch) {
        int length = audio.length;
        short[] out = new short[length];
        if (length == 0) return out;
        double position = 0.0;
        for (int i = 0; i < length; i++) {
            int index = (int) position;
            if (index >= length - 1) {
                out[i] = 0;
            } else {
                double fraction = position - index;
                double sample = audio[index] + (audio[index + 1] - audio[index]) * fraction;
                out[i] = (short) Math.clamp(Math.round(sample), Short.MIN_VALUE, Short.MAX_VALUE);
            }
            position += pitch;
        }
        return out;
    }
}

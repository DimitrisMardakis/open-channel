package dev.openchannel.voice;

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

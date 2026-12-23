package dev.openchannel.voice;

import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.opus.OpusEncoder;
import de.maxhenkel.voicechat.api.opus.OpusEncoderMode;
import dev.openchannel.OpenChannel;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

public final class Garble {
    public static final int FRAME = 960;
    public static final int FRAMES = 200;
    private static final long FRAME_MILLIS = 20;
    private static final double RATE = 48_000.0;
    private static final int VOICES = 3;
    private static final double AMPLITUDE = 3_200.0;
    private static final long SEED = 0x0C6A4B1EL;

    private static volatile List<byte[]> frames = List.of();

    private Garble() {}

    public static short[] samples() {
        Random random = new Random(SEED);
        double[] mixed = new double[FRAME * FRAMES];
        for (int voice = 0; voice < VOICES; voice++) {
            double phase = 0;
            for (int at = 0; at < mixed.length; ) {
                int length = (int) (RATE * (0.025 + random.nextDouble() * 0.09));
                double from = 350 + random.nextDouble() * 2_100, to = 350 + random.nextDouble() * 2_100;
                double loud = random.nextInt(5) == 0 ? 0 : 0.4 + random.nextDouble() * 0.6;
                for (int i = 0; i < length && at < mixed.length; i++, at++) {
                    double way = i / (double) length;
                    phase += 2 * Math.PI * (from + (to - from) * way) / RATE;
                    mixed[at] += Math.sin(phase) * Math.sin(Math.PI * way) * loud;
                }
            }
        }
        short[] out = new short[mixed.length];
        for (int i = 0; i < out.length; i++) out[i] = (short) Math.round(mixed[i] * AMPLITUDE);
        return out;
    }

    static void prepare(VoicechatServerApi api) {
        OpusEncoder encoder = api.createEncoder(OpusEncoderMode.VOIP);
        if (encoder == null) {
            OpenChannel.LOGGER.warn("No voice encoder; scrambled voices will be silent instead of garbled");
            return;
        }
        try {
            short[] all = samples();
            List<byte[]> made = new ArrayList<>(FRAMES);
            for (int i = 0; i < FRAMES; i++) made.add(encoder.encode(Arrays.copyOfRange(all, i * FRAME, (i + 1) * FRAME)));
            frames = List.copyOf(made);
        } finally {
            encoder.close();
        }
    }

    static void clear() {
        frames = List.of();
    }

    @Nullable
    public static byte[] inPlaceOf(byte[] voice) {
        return inPlaceOf(voice, frames, System.currentTimeMillis() / FRAME_MILLIS);
    }

    @Nullable
    public static byte[] inPlaceOf(byte[] voice, List<byte[]> garble, long frame) {
        if (voice.length == 0) return voice;
        return garble.isEmpty() ? null : garble.get((int) Math.floorMod(frame, (long) garble.size()));
    }
}

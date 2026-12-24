package dev.openchannel.voice;

import java.util.function.Function;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.opus.OpusEncoder;
import de.maxhenkel.voicechat.api.opus.OpusEncoderMode;
import dev.openchannel.OpenChannel;
import dev.openchannel.radio.ScrambleCode;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

public final class Garble {
    public static final int FRAME = 960;
    public static final int FRAMES = 200;
    private static final long FRAME_MILLIS = 20;
    private static final double RATE = 48_000.0;
    private static final int VOICES = 3;
    private static final double AMPLITUDE = 3_200.0;
    private static final long SEED = 0x0C6A4B1EL;

    private static volatile Map<Integer, List<byte[]>> frames = Map.of();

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

    public static short[] samples(int tier) {
        short[] plain = samples();
        if (tier == ScrambleCode.SCRAMBLER) return plain;
        short[] out = new short[plain.length];
        for (int i = 0; i < FRAMES; i++) {
            ScrambleCode code = tier == ScrambleCode.CIPHER ? ScrambleCode.cipher(i + 1)
                    : ScrambleCode.rsa(new UUID(SEED, i));
            short[] frame = ScrambleAudio.scramble(Arrays.copyOfRange(plain, i * FRAME, (i + 1) * FRAME), code);
            System.arraycopy(frame, 0, out, i * FRAME, FRAME);
        }
        double level = loudness(plain) / Math.max(1, loudness(out));
        for (int i = 0; i < out.length; i++) out[i] = (short) Math.round(out[i] * Math.min(1, level));
        return out;
    }

    public static double loudness(short[] samples) {
        double sum = 0;
        for (short sample : samples) sum += (double) sample * sample;
        return Math.sqrt(sum / Math.max(1, samples.length));
    }

    public static int tierOf(@Nullable ScrambleCode code) {
        if (code == null) return ScrambleCode.SCRAMBLER;
        return code.isChain() ? tierOf(code.chain().getLast()) : code.tier();
    }

    static void prepare(VoicechatServerApi api) {
        Map<Integer, List<byte[]>> made = new HashMap<>();
        for (int tier : new int[]{ScrambleCode.SCRAMBLER, ScrambleCode.CIPHER, ScrambleCode.RSA}) {
            OpusEncoder encoder = api.createEncoder(OpusEncoderMode.VOIP);
            if (encoder == null) {
                OpenChannel.LOGGER.warn("No voice encoder; scrambled voices will be silent instead of garbled");
                return;
            }
            try {
                short[] all = samples(tier);
                List<byte[]> own = new ArrayList<>(FRAMES);
                for (int i = 0; i < FRAMES; i++) {
                    own.add(encoder.encode(Arrays.copyOfRange(all, i * FRAME, (i + 1) * FRAME)));
                }
                made.put(tier, List.copyOf(own));
            } finally {
                encoder.close();
            }
        }
        frames = Map.copyOf(made);
    }

    static void clear() {
        frames = Map.of();
    }

    public static Function<ScrambleCode, byte[]> of(@Nullable VoicechatServerApi api, byte[] voice) {
        Map<ScrambleCode, byte[]> made = new HashMap<>();
        return code -> made.computeIfAbsent(code, one -> {
            byte[] scrambled = ScrambleAudio.usesTheVoice(one) ? ScrambleAudio.transform(api, voice, one) : null;
            return scrambled == null ? inPlaceOf(voice, one) : scrambled;
        });
    }

    @Nullable
    public static byte[] inPlaceOf(byte[] voice, @Nullable ScrambleCode code) {
        return inPlaceOf(voice, frames.getOrDefault(tierOf(code), List.of()), System.currentTimeMillis() / FRAME_MILLIS);
    }

    @Nullable
    public static byte[] inPlaceOf(byte[] voice, List<byte[]> garble, long frame) {
        if (voice.length == 0) return voice;
        return garble.isEmpty() ? null : garble.get((int) Math.floorMod(frame, (long) garble.size()));
    }
}

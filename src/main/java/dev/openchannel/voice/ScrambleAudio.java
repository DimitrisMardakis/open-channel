package dev.openchannel.voice;

import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.opus.OpusDecoder;
import de.maxhenkel.voicechat.api.opus.OpusEncoder;
import de.maxhenkel.voicechat.api.opus.OpusEncoderMode;
import org.jetbrains.annotations.Nullable;
import dev.openchannel.radio.ScrambleCode;

import java.util.Random;
import java.util.UUID;

public final class ScrambleAudio {
    private ScrambleAudio() {}

    public static boolean usesTheVoice(@Nullable ScrambleCode code) {
        if (code == null || code.isNone()) return false;
        if (code.isChain()) return code.chain().stream().allMatch(ScrambleAudio::usesTheVoice);
        return code.tier() == ScrambleCode.SCRAMBLER;
    }

    @Nullable
    static byte[] transform(@Nullable VoicechatServerApi api, byte[] opus, ScrambleCode code) {
        if (api == null || opus.length == 0) return null;
        OpusDecoder decoder = null;
        OpusEncoder encoder = null;
        try {
            decoder = api.createDecoder();
            encoder = api.createEncoder(OpusEncoderMode.AUDIO);
            if (decoder == null || encoder == null) return null;
            short[] sound = decoder.decode(opus);
            return sound == null || sound.length == 0 ? null : encoder.encode(scramble(sound, code));
        } catch (RuntimeException | LinkageError e) {
            return null;
        } finally {
            if (decoder != null) decoder.close();
            if (encoder != null) encoder.close();
        }
    }

    public static short[] scramble(short[] pcm, ScrambleCode code) {
        if (code == null || code.isNone()) return pcm.clone();
        if (code.isChain()) {
            short[] out = pcm.clone();
            for (ScrambleCode step : code.chain()) {
                out = scramble(out, step);
            }
            return out;
        }
        if (code.isRsa()) return rsaScramble(pcm, code.key());
        return code.tier() == ScrambleCode.CIPHER ? cipher(pcm, code.value()) : scrambler(pcm, code.value());
    }

    public static short[] unscramble(short[] pcm, ScrambleCode code) {
        if (code == null || code.isNone()) return pcm.clone();
        if (code.isChain()) {
            short[] out = pcm.clone();
            for (int i = code.chain().size() - 1; i >= 0; i--) {
                ScrambleCode step = code.chain().get(i);
                out = unscramble(out, step);
            }
            return out;
        }
        if (code.isRsa()) return rsaUnscramble(pcm, code.key());
        return code.tier() == ScrambleCode.CIPHER ? uncipher(pcm, code.value()) : unscrambler(pcm, code.value());
    }

    private static short[] rsaScramble(short[] pcm, UUID key) {
        int seed = key.hashCode();
        short[] out = cipher(pcm, seed);
        int state = seed ^ (int) (key.getMostSignificantBits() >>> 32) ^ (int) key.getLeastSignificantBits();
        for (int i = 0; i < out.length; i++) {
            state = state * 0x9E3779B1 + 0x85EBCA6B;
            int mask = (state >>> 7) ^ (state << 13) ^ (state >>> 19);
            out[i] = (short) (out[i] ^ (short) mask);
        }
        return out;
    }

    private static short[] rsaUnscramble(short[] pcm, UUID key) {
        int seed = key.hashCode();
        short[] out = pcm.clone();
        int state = seed ^ (int) (key.getMostSignificantBits() >>> 32) ^ (int) key.getLeastSignificantBits();
        for (int i = 0; i < out.length; i++) {
            state = state * 0x9E3779B1 + 0x85EBCA6B;
            int mask = (state >>> 7) ^ (state << 13) ^ (state >>> 19);
            out[i] = (short) (out[i] ^ (short) mask);
        }
        return uncipher(out, seed);
    }

    private static short[] scrambler(short[] pcm, int value) {
        int length = pcm.length;
        if (length == 0) return pcm.clone();
        if (length % 16 != 0) {
            short[] out = pcm.clone();
            if ((value & 1) == 1) for (int i = 0; i < length; i++) out[i] = (short) -out[i];
            return rotate(out, value);
        }
        short[] rotated = rotate(pcm, value);
        int[] order = order(16, value);
        int slot = length / 16;
        short[] out = new short[length];
        for (int i = 0; i < 16; i++) {
            int src = order[i] * slot, dst = i * slot;
            boolean flip = ((i + value) & 1) == 1;
            for (int j = 0; j < slot; j++) {
                short sample = rotated[src + (flip ? slot - 1 - j : j)];
                out[dst + j] = (value & 1) == 1 ? (short) -sample : sample;
            }
        }
        return out;
    }

    private static short[] unscrambler(short[] pcm, int value) {
        int length = pcm.length;
        if (length == 0) return pcm.clone();
        if (length % 16 != 0) {
            short[] out = unrotate(pcm, value);
            if ((value & 1) == 1) for (int i = 0; i < length; i++) out[i] = (short) -out[i];
            return out;
        }
        int[] order = order(16, value);
        int slot = length / 16;
        short[] rotated = new short[length];
        for (int i = 0; i < 16; i++) {
            int src = order[i] * slot, dst = i * slot;
            boolean flip = ((i + value) & 1) == 1;
            for (int j = 0; j < slot; j++) {
                short sample = pcm[dst + j];
                if ((value & 1) == 1) sample = (short) -sample;
                rotated[src + (flip ? slot - 1 - j : j)] = sample;
            }
        }
        return unrotate(rotated, value);
    }

    private static short[] rotate(short[] pcm, int value) {
        int length = pcm.length;
        short[] out = new short[length];
        int shift = Math.floorMod(value, length);
        for (int i = 0; i < length; i++) out[i] = pcm[Math.floorMod(i + shift, length)];
        return out;
    }

    private static short[] unrotate(short[] pcm, int value) {
        int length = pcm.length;
        short[] plain = new short[length];
        int shift = Math.floorMod(value, length);
        for (int i = 0; i < length; i++) plain[i] = pcm[Math.floorMod(i - shift, length)];
        return plain;
    }

    private static short[] cipher(short[] pcm, int value) {
        int[] order = order(pcm.length, value);
        short[] out = new short[pcm.length];
        for (int i = 0; i < order.length; i++) out[i] = pcm[order[i]];
        return out;
    }

    private static short[] uncipher(short[] pcm, int value) {
        int[] order = order(pcm.length, value);
        short[] out = new short[pcm.length];
        for (int i = 0; i < order.length; i++) out[order[i]] = pcm[i];
        return out;
    }

    private static int[] order(int length, int value) {
        int[] order = new int[length];
        for (int i = 0; i < length; i++) order[i] = i;
        Random random = new Random(value);
        for (int i = length - 1; i > 0; i--) {
            int swap = random.nextInt(i + 1);
            int one = order[i];
            order[i] = order[swap];
            order[swap] = one;
        }
        return order;
    }
}

package dev.openchannel.radio;

import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public record ScrambleCode(int value, int tier, @Nullable UUID key, List<ScrambleCode> chain) {
    public static final int SCRAMBLER = 1;
    public static final int CIPHER = 2;
    public static final int RSA = 3;
    public static final int CHAIN = 4;
    public static final int WHEELS = 4;
    public static final int CIPHER_WHEELS = 5;
    public static final int DIGITS = 10;
    public static final int LETTERS = 26;
    public static final int MOST_CHAINED = 64;
    public static final int MOST = 9999;
    public static final int CIPHER_MOST = 11_881_375;
    public static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    public static final ScrambleCode NONE = new ScrambleCode(0, SCRAMBLER, null);
    public static final StreamCodec<ByteBuf, ScrambleCode> STREAM_CODEC = StreamCodec.of(
            ScrambleCode::write, ScrambleCode::read);

    public ScrambleCode(int value) {
        this(value, SCRAMBLER, null);
    }

    public ScrambleCode(int value, int tier, @Nullable UUID key) {
        this(value, tier, key, List.of());
    }

    public ScrambleCode {
        chain = chain == null ? List.of() : List.copyOf(chain);
        if (tier != SCRAMBLER && tier != CIPHER && tier != RSA && tier != CHAIN) {
            throw new IllegalArgumentException("Unknown scrambler tier: " + tier);
        }
        if (tier == CHAIN) {
            if (value != 0 || key != null || chain.isEmpty() || chain.size() > MOST_CHAINED) {
                throw new IllegalArgumentException("A chain needs one to sixty-four codes");
            }
        } else if (!chain.isEmpty()) {
            throw new IllegalArgumentException("Only a chain can carry more codes");
        } else if (tier == RSA) {
            if (value != 0 || key == null) throw new IllegalArgumentException("An RSA key needs a key id");
        } else if (value < 0 || value > most(tier)) {
            throw new IllegalArgumentException("Not a code of " + wheels(tier) + " wheels");
        }
    }

    public static ScrambleCode scrambler(int value) {
        return new ScrambleCode(value, SCRAMBLER, null);
    }

    public static ScrambleCode cipher(int value) {
        return new ScrambleCode(value, CIPHER, null);
    }

    public static ScrambleCode rsa(UUID key) {
        return new ScrambleCode(0, RSA, key);
    }

    public static ScrambleCode chained(List<ScrambleCode> codes) {
        if (codes.isEmpty()) return NONE;
        if (codes.size() == 1) return codes.getFirst();
        return new ScrambleCode(0, CHAIN, null, codes);
    }

    public static int wheels(int tier) {
        return tier == CIPHER ? CIPHER_WHEELS : tier == SCRAMBLER ? WHEELS : 0;
    }

    public static int most(int tier) {
        return tier == CIPHER ? CIPHER_MOST : tier == SCRAMBLER ? MOST : 0;
    }

    public static int radix(int tier) {
        return tier == CIPHER ? LETTERS : tier == SCRAMBLER ? DIGITS : 0;
    }

    public int radix() {
        return radix(tier);
    }

    public int wheels() {
        return wheels(tier);
    }

    public boolean isRsa() {
        return tier == RSA;
    }

    public boolean isChain() {
        return tier == CHAIN;
    }

    public boolean isNone() {
        return tier != RSA && tier != CHAIN && value == 0;
    }

    public boolean opens(ScrambleCode sound) {
        if (sound.isChain()) {
            if (sound.chain().size() == 1) return opens(sound.chain().getFirst());
            if (isChain()) {
                if (chain.size() != sound.chain().size()) return false;
                for (int i = 0; i < chain.size(); i++) {
                    if (!chain.get(i).opens(sound.chain().get(i))) return false;
                }
                return true;
            }
            return false;
        }
        if (isChain()) {
            if (chain.size() == 1) return chain.getFirst().opens(sound);
            return false;
        }
        if (sound.isNone()) return true;
        if (tier != sound.tier) return false;
        return tier == RSA ? key.equals(sound.key) : value == sound.value;
    }

    public ScrambleCode unlock(ScrambleCode sound) {
        return opens(sound) ? NONE : sound;
    }

    public ScrambleCode lock(ScrambleCode sound) {
        if (isNone()) return sound;
        if (sound.isNone()) return this;
        List<ScrambleCode> codes = new ArrayList<>(sound.isChain() ? sound.chain() : List.of(sound));
        codes.addAll(isChain() ? chain : List.of(this));
        return codes.size() > MOST_CHAINED ? sound : chained(codes);
    }

    public ScrambleCode pass(ScrambleCode sound) {
        return sound.isNone() ? this : unlock(sound);
    }

    public static ScrambleCode unlockAll(List<ScrambleCode> codes, ScrambleCode sound) {
        if (sound.isChain()) {
            ScrambleCode keys = chained(codes);
            return keys.opens(sound) ? NONE : sound;
        }
        for (ScrambleCode code : codes) sound = code.unlock(sound);
        return sound;
    }

    public static ScrambleCode passAll(List<ScrambleCode> codes, ScrambleCode sound) {
        for (ScrambleCode code : codes) sound = code.pass(sound);
        return sound;
    }

    public int digit(int wheel) {
        if (tier == RSA) return 0;
        return value / place(wheel) % radix();
    }

    public ScrambleCode turned(int wheel, int steps) {
        if (tier == RSA || wheel < 0 || wheel >= wheels()) return this;
        int radix = radix();
        int was = digit(wheel), now = Math.floorMod(was + steps % radix, radix);
        return new ScrambleCode(value + (now - was) * place(wheel), tier, null);
    }

    private int place(int wheel) {
        int place = 1;
        for (int i = wheel; i < wheels() - 1; i++) place *= radix();
        return place;
    }

    public String symbol(int wheel) {
        int digit = digit(wheel);
        if (tier == CIPHER) return String.valueOf(ALPHABET.charAt(digit));
        return Integer.toString(digit);
    }

    public String digits() {
        if (tier == RSA) return "RSA";
        if (tier == CHAIN) return "CHAIN";
        if (tier == CIPHER) {
            StringBuilder text = new StringBuilder(wheels());
            for (int wheel = 0; wheel < wheels(); wheel++) text.append(symbol(wheel));
            return text.toString();
        }
        return String.format(Locale.ROOT, "%0" + wheels() + "d", value);
    }

    @Override
    public String toString() {
        return isNone() ? "ScrambleCode[off]" : "ScrambleCode[set]";
    }

    private static void write(ByteBuf buffer, ScrambleCode code) {
        buffer.writeByte(code.tier);
        if (code.tier == RSA) {
            UUIDUtil.STREAM_CODEC.encode(buffer, code.key);
        } else if (code.tier == CHAIN) {
            ByteBufCodecs.VAR_INT.encode(buffer, code.chain.size());
            for (ScrambleCode one : code.chain) write(buffer, one);
        } else {
            ByteBufCodecs.VAR_INT.encode(buffer, code.value);
        }
    }

    private static ScrambleCode read(ByteBuf buffer) {
        return read(buffer, true);
    }

    private static ScrambleCode read(ByteBuf buffer, boolean mayChain) {
        int tier = buffer.readUnsignedByte();
        if (tier == RSA) return rsa(UUIDUtil.STREAM_CODEC.decode(buffer));
        if (tier == CHAIN) {
            if (!mayChain) throw new DecoderException("A chain of codes can't hold another chain");
            int count = ByteBufCodecs.VAR_INT.decode(buffer);
            if (count < 1 || count > MOST_CHAINED) throw new DecoderException("Not a chain of codes: " + count);
            List<ScrambleCode> codes = new ArrayList<>(count);
            for (int i = 0; i < count; i++) codes.add(read(buffer, false));
            return chained(codes);
        }
        return new ScrambleCode(ByteBufCodecs.VAR_INT.decode(buffer), tier, null);
    }
}

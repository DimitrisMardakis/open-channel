package dev.openchannel.radio;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.List;
import java.util.Locale;

public record ScrambleCode(int value) {
    public static final int WHEELS = 4;
    public static final int DIGITS = 10;
    public static final int MOST = 9999;
    public static final ScrambleCode NONE = new ScrambleCode(0);
    public static final StreamCodec<ByteBuf, ScrambleCode> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(sent -> new ScrambleCode(Math.clamp(sent, 0, MOST)), ScrambleCode::value);

    public ScrambleCode {
        if (value < 0 || value > MOST) throw new IllegalArgumentException("Not a code of " + WHEELS + " wheels");
    }

    public boolean isNone() {
        return value == 0;
    }

    public boolean opens(ScrambleCode sound) {
        return sound.isNone() || sound.equals(this);
    }

    public ScrambleCode unlock(ScrambleCode sound) {
        return opens(sound) ? NONE : sound;
    }

    public ScrambleCode pass(ScrambleCode sound) {
        return sound.isNone() ? this : unlock(sound);
    }

    public static ScrambleCode unlockAll(List<ScrambleCode> codes, ScrambleCode sound) {
        for (ScrambleCode code : codes) sound = code.unlock(sound);
        return sound;
    }

    public static ScrambleCode passAll(List<ScrambleCode> codes, ScrambleCode sound) {
        for (ScrambleCode code : codes) sound = code.pass(sound);
        return sound;
    }

    public int digit(int wheel) {
        return value / place(wheel) % DIGITS;
    }

    public ScrambleCode turned(int wheel, int steps) {
        int was = digit(wheel), now = Math.floorMod(was + steps % DIGITS, DIGITS);
        return new ScrambleCode(value + (now - was) * place(wheel));
    }

    private static int place(int wheel) {
        int place = 1;
        for (int i = wheel; i < WHEELS - 1; i++) place *= DIGITS;
        return place;
    }

    public String digits() {
        return String.format(Locale.ROOT, "%0" + WHEELS + "d", value);
    }

    @Override
    public String toString() {
        return isNone() ? "ScrambleCode[off]" : "ScrambleCode[set]";
    }
}

package dev.openchannel.radio;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.Optional;
import java.util.regex.Pattern;

public record Frequency(int hundredths) implements Comparable<Frequency> {
    private static final Pattern FORMAT = Pattern.compile("^(\\d{1,4})(?:\\.(\\d{1,2}))?$");

    public static final Codec<Frequency> CODEC = Codec.INT.xmap(Frequency::new, Frequency::hundredths);
    public static final StreamCodec<ByteBuf, Frequency> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(Frequency::new, Frequency::hundredths);

    public Frequency {
        if (hundredths < 0) throw new IllegalArgumentException("Frequency cannot be negative: " + hundredths);
    }

    public static Frequency ofHundredths(int hundredths) {
        return new Frequency(hundredths);
    }

    public static Optional<Frequency> parse(String text) {
        if (text == null) return Optional.empty();
        var matcher = FORMAT.matcher(text.trim());
        if (!matcher.matches()) return Optional.empty();

        int whole = Integer.parseInt(matcher.group(1));
        String decimals = matcher.group(2) == null ? "0" : matcher.group(2);
        int fraction = decimals.length() == 1 ? Integer.parseInt(decimals) * 10 : Integer.parseInt(decimals);
        return Optional.of(new Frequency(whole * 100 + fraction));
    }

    @Override
    public int compareTo(Frequency other) {
        return Integer.compare(this.hundredths, other.hundredths);
    }

    public String format(int wholeDigits) {
        String whole = Integer.toString(hundredths / 100);
        if (whole.length() < wholeDigits) whole = "0".repeat(wholeDigits - whole.length()) + whole;
        int fraction = hundredths % 100;
        return whole + "." + (fraction < 10 ? "0" : "") + fraction;
    }

    @Override
    public String toString() {
        return format(1);
    }
}

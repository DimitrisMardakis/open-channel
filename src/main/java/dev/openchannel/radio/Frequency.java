package dev.openchannel.radio;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.Optional;
import java.util.regex.Pattern;

public record Frequency(int hundredths) implements Comparable<Frequency> {
    private static final Pattern FORMAT = Pattern.compile("^(\\d{1,4})(?:\\.(\\d{1,2}))?$");
    public static final double SPEED_OF_LIGHT_BLOCKS_PER_SECOND = 299_792_458.0;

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

    public double megahertz() {
        return hundredths / 100.0;
    }

    public double hertz() {
        return hundredths * 10_000.0;
    }

    public double wavelengthBlocks() {
        double megahertz = megahertz();
        return megahertz > 0.0 ? SPEED_OF_LIGHT_BLOCKS_PER_SECOND / (megahertz * 1_000_000.0) : Double.POSITIVE_INFINITY;
    }

    public double dopplerRatio(double radialVelocityMetersPerSecond) {
        if (!Double.isFinite(radialVelocityMetersPerSecond)
                || Math.abs(radialVelocityMetersPerSecond) >= SPEED_OF_LIGHT_BLOCKS_PER_SECOND) {
            return 1.0;
        }
        return (SPEED_OF_LIGHT_BLOCKS_PER_SECOND - radialVelocityMetersPerSecond)
                / SPEED_OF_LIGHT_BLOCKS_PER_SECOND;
    }

    public double dopplerShiftHz(double radialVelocityMetersPerSecond) {
        return hertz() * (dopplerRatio(radialVelocityMetersPerSecond) - 1.0);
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

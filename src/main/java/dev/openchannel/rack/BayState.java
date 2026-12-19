package dev.openchannel.rack;

import net.minecraft.util.StringRepresentable;

import java.util.Locale;

public enum BayState implements StringRepresentable {
    EMPTY,
    QUARTER,
    HALF,
    FULL,
    COVERED;

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}

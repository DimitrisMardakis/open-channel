package dev.openchannel.block;

import net.minecraft.util.StringRepresentable;

import java.util.Locale;

public enum LatticeStyle implements StringRepresentable {
    ANGLE, TUBE;

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}

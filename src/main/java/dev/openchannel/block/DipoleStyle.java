package dev.openchannel.block;

import net.minecraft.util.StringRepresentable;

import java.util.Locale;

public enum DipoleStyle implements StringRepresentable {
    CROSSED, RING;

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}

package dev.openchannel.block;

import net.minecraft.util.StringRepresentable;

import java.util.Locale;

public enum BaseStyle implements StringRepresentable {
    CONCRETE, ROUND, CABINET;

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}

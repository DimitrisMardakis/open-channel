package dev.openchannel.block;

import net.minecraft.util.StringRepresentable;

import java.util.Locale;

public enum SurgeStyle implements StringRepresentable {
    POST, CABINET, GAP;

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}

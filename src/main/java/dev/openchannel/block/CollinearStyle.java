package dev.openchannel.block;

import net.minecraft.util.StringRepresentable;

import java.util.Locale;

public enum CollinearStyle implements StringRepresentable {
    TUBE, DIPOLES, WHIP;

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}

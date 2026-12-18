package dev.openchannel.block;

import net.minecraft.util.StringRepresentable;

public enum LatticeCable implements StringRepresentable {
    NONE("none"),
    THIN("thin"),
    SHIELDED("shielded"),
    HARDLINE("hardline");

    private final String id;

    LatticeCable(String id) {
        this.id = id;
    }

    @Override
    public String getSerializedName() {
        return id;
    }
}

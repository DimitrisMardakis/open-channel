package dev.openchannel.block;

import dev.openchannel.signal.Feeder;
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

    public Feeder feeder() {
        return switch (this) {
            case NONE -> Feeder.NONE;
            case THIN -> Feeder.THIN;
            case SHIELDED -> Feeder.SHIELDED;
            case HARDLINE -> Feeder.HARDLINE;
        };
    }
}

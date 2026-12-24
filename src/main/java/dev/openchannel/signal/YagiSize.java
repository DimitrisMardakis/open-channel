package dev.openchannel.signal;

import net.minecraft.util.StringRepresentable;

public enum YagiSize implements StringRepresentable {
    SHORT("short", 5, 64.0),
    LONG("long", 7, 45.0);

    private final String id;
    private final int rods;
    private final double beamDegrees;

    YagiSize(String id, int rods, double beamDegrees) {
        this.id = id;
        this.rods = rods;
        this.beamDegrees = beamDegrees;
    }

    public int rods() {
        return rods;
    }

    public double beamDegrees() {
        return beamDegrees;
    }

    @Override
    public String getSerializedName() {
        return id;
    }
}

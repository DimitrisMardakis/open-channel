package dev.openchannel.signal;

public enum Feeder {
    NONE(0.0, "none"),
    THIN(0.271, "thin"),
    SHIELDED(0.136, "shielded"),
    HARDLINE(0.068, "hardline");

    private final double dbPerBlock;
    private final String id;

    Feeder(double dbPerBlock, String id) {
        this.dbPerBlock = dbPerBlock;
        this.id = id;
    }

    public double dbPerBlock() {
        return dbPerBlock;
    }

    public String id() {
        return id;
    }

    public double lossDb(int mastBlocks) {
        return dbPerBlock * Math.max(0, mastBlocks);
    }

    public int bestMastBlocks() {
        if (dbPerBlock <= 0) return Integer.MAX_VALUE;
        return (int) Math.round(20.0 / Math.log(10) / dbPerBlock);
    }

    public Feeder orWorse(Feeder other) {
        return other.dbPerBlock > this.dbPerBlock ? other : this;
    }

    public static Feeder byId(String id) {
        for (Feeder feeder : values()) if (feeder.id.equals(id)) return feeder;
        return NONE;
    }

    public String translationKey() {
        return "feeder.openchannel." + id;
    }
}

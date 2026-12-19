package dev.openchannel.radio;

public enum Modulation {
    AM(6.0, Double.POSITIVE_INFINITY),
    FM(8.0, 6.0);

    private final double minimumSnrDb;
    private final double captureThresholdDb;

    Modulation(double minimumSnrDb, double captureThresholdDb) {
        this.minimumSnrDb = minimumSnrDb;
        this.captureThresholdDb = captureThresholdDb;
    }

    public double minimumSnrDb() {
        return minimumSnrDb;
    }

    public double captureThresholdDb() {
        return captureThresholdDb;
    }

    public boolean captures() {
        return this == FM;
    }

    public float quality(double marginDb, double clearMarginDb) {
        if (!(marginDb > 0.0)) return 0f;
        if (clearMarginDb <= 0.0) return 1f;
        if (marginDb >= clearMarginDb) return 1f;
        float t = (float) (marginDb / clearMarginDb);
        if (this == FM) return t * t * (3f - 2f * t);
        return t;
    }

    public double marginOf(float quality) {
        double q = Math.clamp(quality, 0.0, 1.0);
        if (this == FM) return 0.5 - Math.sin(Math.asin(1.0 - 2.0 * q) / 3.0);
        return q;
    }
}

package dev.openchannel.block;

public record AntennaAim(double swing, double tilt) {
    public static final double MOST_DEGREES = 45.0;
    public static final double STEP_DEGREES = 5.0;
    public static final double FINE_STEP_DEGREES = 1.0;
    public static final double OLD_STEP_DEGREES = 22.5;
    public static final AntennaAim STRAIGHT = new AntennaAim(0, 0);

    public AntennaAim {
        swing = kept(swing);
        tilt = kept(tilt);
    }

    public static AntennaAim ofHalves(int swing, int tilt) {
        return new AntennaAim(swing / 2.0, tilt / 2.0);
    }

    public int swingHalves() {
        return (int) Math.round(swing * 2);
    }

    public int tiltHalves() {
        return (int) Math.round(tilt * 2);
    }

    public AntennaAim level() {
        return new AntennaAim(swing, 0);
    }

    public static double nearest(double degrees, double step) {
        return kept(Math.round(degrees / step) * step);
    }

    private static double kept(double degrees) {
        return Math.round(Math.clamp(Double.isNaN(degrees) ? 0 : degrees, -MOST_DEGREES, MOST_DEGREES) * 2) / 2.0;
    }
}

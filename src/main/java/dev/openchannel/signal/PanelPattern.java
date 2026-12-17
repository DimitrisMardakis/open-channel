package dev.openchannel.signal;

public final class PanelPattern {
    public static final double BEAMWIDTH_DEGREES = 90.0;
    public static final double ELEVATION_BEAMWIDTH_DEGREES = 65.0;
    public static final double FRONT_TO_BACK_DB = 25.0;
    public static final double ELEVATION_SIDE_LOBE_DB = 20.0;
    public static final double STEP_DEGREES = 22.5;

    private PanelPattern() {}

    public static double boresightDb() {
        return 10.0 * Math.log10(360.0 / BEAMWIDTH_DEGREES);
    }

    public static double relativeDb(double azimuthOffDegrees, double elevationOffDegrees) {
        double across = Math.min(12.0 * square(azimuthOffDegrees / BEAMWIDTH_DEGREES), FRONT_TO_BACK_DB);
        double upDown = Math.min(12.0 * square(elevationOffDegrees / ELEVATION_BEAMWIDTH_DEGREES),
                ELEVATION_SIDE_LOBE_DB);
        return -Math.min(across + upDown, FRONT_TO_BACK_DB);
    }

    private static double square(double x) {
        return x * x;
    }
}

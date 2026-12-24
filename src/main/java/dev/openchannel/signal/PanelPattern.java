package dev.openchannel.signal;

public final class PanelPattern {
    public static final double BEAMWIDTH_DEGREES = 90.0;
    public static final double ELEVATION_BEAMWIDTH_DEGREES = BeamGain.DIPOLE_ELEVATION_DEGREES;
    public static final double FRONT_TO_BACK_DB = 25.0;
    public static final double ELEVATION_SIDE_LOBE_DB = 20.0;
    public static final double STEP_DEGREES = 22.5;

    private PanelPattern() {}

    public static double boresightDb() {
        return BeamGain.overDipoleDb(BEAMWIDTH_DEGREES, ELEVATION_BEAMWIDTH_DEGREES);
    }

    public static double relativeDb(double azimuthOffDegrees, double elevationOffDegrees) {
        return relativeDb(azimuthOffDegrees, elevationOffDegrees, BEAMWIDTH_DEGREES);
    }

    public static double relativeDb(double azimuthOffDegrees, double elevationOffDegrees, double beamDegrees) {
        double across = BeamGain.fallOffDb(azimuthOffDegrees, beamDegrees, FRONT_TO_BACK_DB);
        double upDown = BeamGain.fallOffDb(elevationOffDegrees, ELEVATION_BEAMWIDTH_DEGREES, ELEVATION_SIDE_LOBE_DB);
        return -Math.min(across + upDown, FRONT_TO_BACK_DB);
    }
}

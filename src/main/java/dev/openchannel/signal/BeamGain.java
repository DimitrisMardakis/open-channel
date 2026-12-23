package dev.openchannel.signal;

public final class BeamGain {
    public static final double AROUND_DEGREES = 360.0;
    public static final double DIPOLE_ELEVATION_DEGREES = 65.0;

    private BeamGain() {}

    public static double overDipoleDb(double azimuthDegrees, double elevationDegrees) {
        return 10.0 * Math.log10(AROUND_DEGREES / azimuthDegrees)
                + 10.0 * Math.log10(DIPOLE_ELEVATION_DEGREES / elevationDegrees);
    }

    public static double fallOffDb(double offDegrees, double beamDegrees, double mostDb) {
        double beams = offDegrees / beamDegrees;
        return Math.min(12.0 * beams * beams, mostDb);
    }
}

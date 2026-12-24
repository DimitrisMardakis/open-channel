package dev.openchannel.signal;

public interface Beam extends Covers {
    double beamDegrees();

    boolean turns();

    default double boresightDb() {
        return BeamGain.overDipoleDb(beamDegrees(), BeamGain.DIPOLE_ELEVATION_DEGREES);
    }

    default double relativeDb(double azimuthOffDegrees, double elevationOffDegrees) {
        return PanelPattern.relativeDb(azimuthOffDegrees, elevationOffDegrees, beamDegrees());
    }
}

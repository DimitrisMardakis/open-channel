package dev.openchannel.signal;

import dev.openchannel.radio.Frequency;

public record Yagi(YagiSize size, int cut) implements CutAntenna {
    public static final int LOWEST_CUT_MEGAHERTZ = 88;
    public static final int CUT_STEP_MEGAHERTZ = 2;
    public static final int CUTS = 11;
    public static final int USUAL_CUT = 5;
    public static final double SPREAD = 0.10;

    public Yagi {
        cut = Math.clamp(cut, 0, CUTS - 1);
    }

    public static Yagi cutFor(YagiSize size, Frequency frequency) {
        return new Yagi(size, (int) Math.clamp(Math.round((frequency.megahertz() - LOWEST_CUT_MEGAHERTZ)
                / CUT_STEP_MEGAHERTZ), 0L, CUTS - 1L));
    }

    @Override
    public int cutMegahertz() {
        return LOWEST_CUT_MEGAHERTZ + cut * CUT_STEP_MEGAHERTZ;
    }

    @Override
    public double spread() {
        return SPREAD / size.rods();
    }

    public double boresightDb() {
        return BeamGain.overDipoleDb(size.beamDegrees(), BeamGain.DIPOLE_ELEVATION_DEGREES);
    }

    public double relativeDb(double azimuthOffDegrees, double elevationOffDegrees) {
        return PanelPattern.relativeDb(azimuthOffDegrees, elevationOffDegrees, size.beamDegrees());
    }
}

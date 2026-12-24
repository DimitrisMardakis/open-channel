package dev.openchannel.signal;

import dev.openchannel.radio.Frequency;

import java.util.List;

public record Collinear(int sections, int cut) implements CutAntenna {
    public static final int MOST_SECTIONS = 3;
    public static final List<Integer> CUTS_MEGAHERTZ = List.of(90, 94, 98, 102, 106);
    public static final int USUAL_CUT = 2;
    public static final double SPREAD = 0.10;
    public static final double SIDE_LOBE_DB = 20.0;

    public Collinear {
        sections = Math.clamp(sections, 1, MOST_SECTIONS);
        cut = Math.clamp(cut, 0, CUTS_MEGAHERTZ.size() - 1);
    }

    public static Collinear cutFor(int sections, Frequency frequency) {
        int nearest = 0;
        for (int i = 1; i < CUTS_MEGAHERTZ.size(); i++) {
            if (Math.abs(CUTS_MEGAHERTZ.get(i) - frequency.megahertz())
                    < Math.abs(CUTS_MEGAHERTZ.get(nearest) - frequency.megahertz())) nearest = i;
        }
        return new Collinear(sections, nearest);
    }

    @Override
    public int cutMegahertz() {
        return CUTS_MEGAHERTZ.get(cut);
    }

    @Override
    public double spread() {
        return SPREAD / sections;
    }

    public double elevationBeamDegrees() {
        return BeamGain.DIPOLE_ELEVATION_DEGREES / sections;
    }

    public double boresightDb() {
        return BeamGain.overDipoleDb(BeamGain.AROUND_DEGREES, elevationBeamDegrees());
    }

    public double overDipoleDb(double elevationDegrees) {
        return boresightDb() - BeamGain.fallOffDb(elevationDegrees, elevationBeamDegrees(), SIDE_LOBE_DB);
    }
}

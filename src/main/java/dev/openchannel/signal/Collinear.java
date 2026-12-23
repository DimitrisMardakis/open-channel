package dev.openchannel.signal;

import dev.openchannel.radio.Frequency;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

public record Collinear(int sections, int cut) {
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

    public double lowestMegahertz() {
        return CUTS_MEGAHERTZ.get(cut) * (1.0 - SPREAD / sections);
    }

    public double highestMegahertz() {
        return CUTS_MEGAHERTZ.get(cut) * (1.0 + SPREAD / sections);
    }

    public boolean carries(@Nullable Frequency frequency) {
        return AntennaMatching.fmBroadcast(frequency) && frequency.megahertz() >= lowestMegahertz()
                && frequency.megahertz() <= highestMegahertz();
    }

    public String lowest() {
        return String.format(Locale.ROOT, "%.1f", Math.max(88.0, Math.ceil(lowestMegahertz() * 10.0 - 1e-6) / 10.0));
    }

    public String highest() {
        return String.format(Locale.ROOT, "%.1f", Math.min(108.0, Math.floor(highestMegahertz() * 10.0 + 1e-6) / 10.0));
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

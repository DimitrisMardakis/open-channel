package dev.openchannel.signal;

import dev.openchannel.radio.Frequency;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

public interface CutAntenna extends Covers {
    int cutMegahertz();

    double spread();

    default double lowestMegahertz() {
        return cutMegahertz() * (1.0 - spread());
    }

    default double highestMegahertz() {
        return cutMegahertz() * (1.0 + spread());
    }

    @Override
    default boolean carries(@Nullable Frequency frequency) {
        return AntennaMatching.fmBroadcast(frequency) && frequency.megahertz() >= lowestMegahertz()
                && frequency.megahertz() <= highestMegahertz();
    }

    @Override
    default String lowest() {
        return String.format(Locale.ROOT, "%.1f", Math.max(88.0, Math.ceil(lowestMegahertz() * 10.0 - 1e-6) / 10.0));
    }

    @Override
    default String highest() {
        return String.format(Locale.ROOT, "%.1f", Math.min(108.0, Math.floor(highestMegahertz() * 10.0 + 1e-6) / 10.0));
    }
}

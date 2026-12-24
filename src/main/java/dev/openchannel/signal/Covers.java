package dev.openchannel.signal;

import dev.openchannel.radio.Frequency;
import org.jetbrains.annotations.Nullable;

public interface Covers {
    boolean carries(@Nullable Frequency frequency);

    String lowest();

    String highest();
}

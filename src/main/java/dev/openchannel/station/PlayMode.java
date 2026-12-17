package dev.openchannel.station;

import java.util.Locale;

public enum PlayMode {
    LOOP_ALL,
    LOOP_SAME,
    RANDOM;

    public String translationKey() {
        return "screen.openchannel.station_mode_" + name().toLowerCase(Locale.ROOT);
    }

    public static PlayMode byName(String name) {
        for (PlayMode mode : values()) {
            if (mode.name().equalsIgnoreCase(name)) return mode;
        }
        return LOOP_ALL;
    }
}

package dev.openchannel.signal;

import java.util.Locale;

public enum AntennaMatch {
    NONE,
    WIDE,
    HIGH_Q,
    AUTO;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static AntennaMatch byId(String id) {
        for (AntennaMatch match : values()) {
            if (match.id().equals(id)) return match;
        }
        return NONE;
    }

    public String translationKey() {
        return "match.openchannel." + id();
    }
}

package dev.openchannel.signal;

public enum AntennaRole {
    NOTHING,
    RECEIVES,
    TRANSMITS,
    BOTH;

    public static AntennaRole of(boolean receives, boolean sends) {
        if (receives) return sends ? BOTH : RECEIVES;
        return sends ? TRANSMITS : NOTHING;
    }

    public boolean receives() {
        return this == RECEIVES || this == BOTH;
    }

    public boolean sends() {
        return this == TRANSMITS || this == BOTH;
    }

    public String translationKey() {
        return "role.openchannel." + name().toLowerCase(java.util.Locale.ROOT);
    }
}

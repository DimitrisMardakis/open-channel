package dev.openchannel.signal;

public enum FmDipole {
    WORKS, MISSING, NOT_CABLED, NOT_BRACED, OUTSIDE, TOO_LOW;

    public String translationKey() {
        return "dipole.openchannel." + name().toLowerCase(java.util.Locale.ROOT);
    }
}

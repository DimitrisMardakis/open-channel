package dev.openchannel.signal;

public enum AntennaMode {
    OFF,
    LISTENING,
    TRANSMITTING,
    ENDPOINT,
    RELAYING;

    public boolean carriesOnward() {
        return this == RELAYING || this == LISTENING || this == TRANSMITTING;
    }

    public boolean hearsFromAir() {
        return this != OFF && this != TRANSMITTING;
    }

    public boolean sendsOutward() {
        return this == RELAYING || this == TRANSMITTING;
    }

    public boolean takesFromRadio() {
        return hearsFromAir();
    }

    public boolean givesToRadio() {
        return this != OFF && this != TRANSMITTING;
    }

    public String translationKey() {
        return "mode.openchannel." + name().toLowerCase(java.util.Locale.ROOT);
    }
}

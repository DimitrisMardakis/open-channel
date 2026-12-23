package dev.openchannel.signal;

public enum TowerClash {
    NONE,
    TOO_CLOSE,
    NEEDS_DIPLEXER,
    NEEDS_DUPLEXER,
    TWO_TRANSMITTERS,
    SAME_CHANNEL;

    public String translationKey() {
        return "clash.openchannel." + name().toLowerCase(java.util.Locale.ROOT);
    }
}

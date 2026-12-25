package dev.openchannel.radio;

public enum SoundMode {
    AM(Modulation.AM, true),
    FM(Modulation.FM, false),
    AM_OVER_FM(Modulation.FM, true);

    private final Modulation fading;
    private final boolean narrow;

    SoundMode(Modulation fading, boolean narrow) {
        this.fading = fading;
        this.narrow = narrow;
    }

    public static SoundMode of(Modulation heardOn, boolean throughAm) {
        if (heardOn == Modulation.AM) return AM;
        return throughAm ? AM_OVER_FM : FM;
    }

    public Modulation fading() {
        return fading;
    }

    public boolean narrow() {
        return narrow;
    }
}

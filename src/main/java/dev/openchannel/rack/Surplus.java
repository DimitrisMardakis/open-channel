package dev.openchannel.rack;

public final class Surplus {
    public static final float SIZE = 0.7f;
    public static final float KNOB_SIZE = 0.6f;
    public static final float DIAL_SIZE = 0.85f;

    private Surplus() {}

    public static Control fitted(Control control) {
        return switch (control.kind()) {
            case LABEL, POWER, SCREEN, SLOT, SELECTOR -> control;
            case KNOB -> control.sized(KNOB_SIZE);
            case BUTTON, SWITCH, WHEEL, SLIDER -> control.sized(SIZE);
        };
    }
}

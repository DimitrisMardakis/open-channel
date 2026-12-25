package dev.openchannel.rack;

import dev.openchannel.radio.ScrambleCode;
import org.jetbrains.annotations.Nullable;

import java.util.function.DoubleFunction;

public record Control(Kind kind, String key, String name, float u, float v, double min, double max, double step,
                      double start, DoubleFunction<String> label, @Nullable ControlAction action,
                      @Nullable ControlLink link, float size) {
    public static final float SELECTOR_TRAVEL = 0.72f;

    public enum Kind {
        BUTTON(0.75f, 0f, 0f),
        SWITCH(1f, 0f, 0f),
        KNOB(1.25f, 0f, 0f),
        WHEEL(1.1f, 0f, 0f),
        SLIDER(0.5f, 0f, 1.6f),
        LABEL(0.85f, 5.15f, 0f),
        POWER(0.85f, 0f, 0f),
        SCREEN(3.3f, 2.9f, 0f),
        SLOT(0.6f, 3.5f, 0f),
        SELECTOR(0.6f, 0.55f, 0f);

        private final float half;
        private final float stretch;
        private final float rise;

        Kind(float half, float stretch, float rise) {
            this.half = half;
            this.stretch = stretch;
            this.rise = rise;
        }

        public float rise() {
            return rise;
        }

        public float stretch() {
            return stretch;
        }

        public float half() {
            return half;
        }
    }

    public Control(Kind kind, String key, String name, float u, float v, double min, double max, double step,
                   double start, DoubleFunction<String> label, @Nullable ControlAction action,
                   @Nullable ControlLink link) {
        this(kind, key, name, u, v, min, max, step, start, label, action, link, 1f);
    }

    public Control sized(float size) {
        return new Control(kind, key, name, u, v, min, max, step, start, label, action, link, size);
    }

    public float half() {
        return kind.half() * size;
    }

    public float rise() {
        return kind.rise() * size;
    }

    public float reach() {
        return half() + 0.35f;
    }

    public Control {
        if (link == null && (kind == Kind.BUTTON ? action == null : key.isEmpty())) {
            throw new IllegalArgumentException("Control " + name + " has nothing to change");
        }
        if (kind == Kind.KNOB && link == null && (step <= 0 || max <= min)) {
            throw new IllegalArgumentException("Knob " + name + " can't turn from " + min + " to " + max);
        }
    }

    public static Control button(String name, float u, float v, ControlAction action) {
        return new Control(Kind.BUTTON, "", name, u, v, 0, 0, 0, 0, value -> "", action, null);
    }

    public static Control linked(Kind kind, String name, float u, float v, ControlLink link) {
        return new Control(kind, "", name, u, v, 0, 0, 0, 0, value -> "", null, link);
    }

    public static Control slider(String name, float u, float v, int steps, ControlLink link) {
        return new Control(Kind.SLIDER, "", name, u, v, 0, steps, 1, 0, value -> "", null, link);
    }

    public static Control steppedKnob(String name, float u, float v, int steps, ControlLink link) {
        return new Control(Kind.KNOB, "", name, u, v, 0, steps, 1, 0, value -> "", null, link);
    }

    public static Control selector(String name, float u, float v, ControlLink link) {
        return new Control(Kind.SELECTOR, "", name, u, v, 0, 2, 1, 0, value -> "", null, link);
    }

    public int positionAt(float u) {
        return Math.abs(u - this.u) < SELECTOR_TRAVEL / 2 ? 1 : u < this.u ? 0 : 2;
    }

    public boolean pushes() {
        return kind == Kind.BUTTON || kind == Kind.POWER;
    }

    public boolean typed() {
        return kind == Kind.LABEL || kind == Kind.SCREEN;
    }

    public boolean turns() {
        return kind == Kind.KNOB || kind == Kind.WHEEL || kind == Kind.SLIDER;
    }

    public boolean endless() {
        return turns() && kind != Kind.SLIDER && link != null && max <= min;
    }

    public double notch() {
        if (kind != Kind.WHEEL) return 20;
        return 360.0 / (link instanceof WheelLink wheel ? wheel.notches() : ScrambleCode.DIGITS);
    }

    public static Control toggle(String key, String name, float u, float v, boolean start) {
        return new Control(Kind.SWITCH, key, name, u, v, 0, 1, 1, start ? 1 : 0, value -> "", null, null);
    }

    public static Control knob(String key, String name, float u, float v, double min, double max, double step,
                               double start, DoubleFunction<String> label) {
        return new Control(Kind.KNOB, key, name, u, v, min, max, step, start, label, null, null);
    }

    public float distanceTo(float u, float v) {
        return (float) Math.hypot(Math.max(0, Math.abs(this.u - u) - kind.stretch()),
                Math.max(0, Math.abs(this.v - v) - rise()));
    }

    public double slidTo(double v) {
        double up = Math.clamp((this.v + rise() - v) / (2 * rise()), 0.0, 1.0);
        return min + Math.round(up * (max - min) / step) * step;
    }

    public double turned(double from, int steps) {
        long last = Math.round((max - min) / step);
        long now = Math.round((Math.clamp(from, min, max) - min) / step);
        return Math.min(max, min + Math.clamp(now + steps, 0L, last) * step);
    }

    public double fraction(double value) {
        return max <= min ? 0 : Math.clamp((value - min) / (max - min), 0.0, 1.0);
    }
}

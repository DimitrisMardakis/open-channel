package dev.openchannel.rack;

import dev.openchannel.radio.ScrambleCode;
import org.jetbrains.annotations.Nullable;

import java.util.function.DoubleFunction;

public record Control(Kind kind, String key, String name, float u, float v, double min, double max, double step,
                      double start, DoubleFunction<String> label, @Nullable ControlAction action,
                      @Nullable ControlLink link) {
    public enum Kind {
        BUTTON(0.75f, 0f),
        SWITCH(1f, 0f),
        KNOB(1.25f, 0f),
        WHEEL(1.1f, 0f),
        LABEL(0.85f, 4.65f);

        private final float half;
        private final float stretch;

        Kind(float half, float stretch) {
            this.half = half;
            this.stretch = stretch;
        }

        public float stretch() {
            return stretch;
        }

        public float half() {
            return half;
        }

        public float reach() {
            return half + 0.35f;
        }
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

    public boolean turns() {
        return kind == Kind.KNOB || kind == Kind.WHEEL;
    }

    public boolean endless() {
        return turns() && link != null;
    }

    public double notch() {
        return kind == Kind.WHEEL && link instanceof WheelLink wheel ? 360.0 / wheel.notches() : 20;
    }

    public static Control toggle(String key, String name, float u, float v, boolean start) {
        return new Control(Kind.SWITCH, key, name, u, v, 0, 1, 1, start ? 1 : 0, value -> "", null, null);
    }

    public static Control knob(String key, String name, float u, float v, double min, double max, double step,
                               double start, DoubleFunction<String> label) {
        return new Control(Kind.KNOB, key, name, u, v, min, max, step, start, label, null, null);
    }

    public float distanceTo(float u, float v) {
        return (float) Math.hypot(Math.max(0, Math.abs(this.u - u) - kind.stretch()), this.v - v);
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

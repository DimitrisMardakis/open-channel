package dev.openchannel.rack;

public record Port(Type type, int in, int out, float u, float v, String name) {
    public enum Type { IN, OUT, JACK }

    public static final float FACE_LEFT = 1f;
    public static final float FACE_RIGHT = 15f;
    public static final float REACH = 1.75f;

    public Port {
        u = Math.clamp(u, FACE_LEFT, FACE_RIGHT);
        v = Math.max(0f, v);
        name = name == null ? "" : name;
    }

    public boolean takesIn() {
        return type != Type.OUT;
    }

    public boolean sendsOut() {
        return type != Type.IN;
    }

    public float distanceTo(float u, float v) {
        return (float) Math.hypot(this.u - u, this.v - v);
    }
}

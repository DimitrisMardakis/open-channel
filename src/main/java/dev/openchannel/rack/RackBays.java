package dev.openchannel.rack;

public final class RackBays {
    public static final int COUNT = 4;
    public static final int PIXELS = 16 / COUNT;

    private RackBays() {}

    public static int atHeight(double localY) {
        int fromBottom = (int) Math.floor(localY * COUNT);
        return COUNT - 1 - Math.max(0, Math.min(COUNT - 1, fromBottom));
    }

    public static int startFor(int clicked, ModuleSize size) {
        return Math.max(0, Math.min(clicked, COUNT - size.bays()));
    }

    public static int lowest(int start, ModuleSize size) {
        return start + size.bays() - 1;
    }
}

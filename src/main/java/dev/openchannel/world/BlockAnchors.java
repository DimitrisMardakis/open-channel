package dev.openchannel.world;

public final class BlockAnchors {
    private static volatile BlockAnchor current = BlockAnchor.FIXED;

    private BlockAnchors() {}

    public static BlockAnchor current() {
        return current;
    }

    public static void install(BlockAnchor anchor) {
        current = anchor;
    }

    public static void reset() {
        current = BlockAnchor.FIXED;
    }
}

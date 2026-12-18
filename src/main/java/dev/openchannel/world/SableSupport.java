package dev.openchannel.world;

import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

//sable compat
public final class SableSupport {
    private static final boolean ENABLED = ModList.get() != null && ModList.get().isLoaded("sable");

    private SableSupport() {}

    public static boolean enabled() {
        return ENABLED;
    }

    public static void install() {
        if (!ENABLED) return;
        BlockAnchors.install((level, at) -> project(level, at.getCenter()));
    }

    public static Vec3 project(Level level, Vec3 position) {
        if (!ENABLED) return position;
        try {
            return SableBridge.project(level, position);
        } catch (RuntimeException | LinkageError exception) {
            return position;
        }
    }
}

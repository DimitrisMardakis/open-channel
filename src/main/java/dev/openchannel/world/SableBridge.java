package dev.openchannel.world;

import dev.ryanhcode.sable.companion.SableCompanion;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

//more sable compat
final class SableBridge {
    private SableBridge() {}

    static Vec3 project(Level level, Vec3 position) {
        return SableCompanion.INSTANCE.projectOutOfSubLevel(level, position);
    }
}

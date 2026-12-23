package dev.openchannel.cable;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

public record CableSocket(Vec3 at, Direction facing) {
    public Vec3 out(double distance) {
        return at.add(facing.getStepX() * distance, facing.getStepY() * distance, facing.getStepZ() * distance);
    }
}

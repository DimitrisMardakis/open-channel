package dev.openchannel.rack;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

public final class RackFace {
    public static final double PIXEL = 1.0 / 16.0;

    private RackFace() {}

    public static Direction socketSide(Direction facing) {
        return facing.getOpposite();
    }

    public static Vec3 point(BlockPos rack, Direction facing, double u, double fromTop, double out) {
        Vec3 center = Vec3.atCenterOf(rack);
        Direction left = facing.getClockWise();
        return center
                .add(Vec3.atLowerCornerOf(facing.getNormal()).scale(0.5 + out))
                .add(Vec3.atLowerCornerOf(left.getNormal()).scale(0.5 - u * PIXEL))
                .add(0, 0.5 - fromTop * PIXEL, 0);
    }

    public static Vec3 portPoint(BlockPos rack, Direction facing, int start, Port port, double out) {
        return point(rack, facing, port.u(), RackBays.PIXELS * start + port.v(), out);
    }

    public static double u(BlockPos rack, Direction facing, Vec3 hit) {
        Vec3 offset = hit.subtract(Vec3.atCenterOf(rack));
        Direction left = facing.getClockWise();
        double along = offset.x * left.getStepX() + offset.z * left.getStepZ();
        return (0.5 - along) / PIXEL;
    }

    public static double fromTop(BlockPos rack, Vec3 hit) {
        return (rack.getY() + 1.0 - hit.y) / PIXEL;
    }
}

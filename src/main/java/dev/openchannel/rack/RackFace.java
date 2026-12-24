package dev.openchannel.rack;

import dev.openchannel.world.BlockAnchors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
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

    public static boolean visible(ServerLevel level, BlockPos at, Direction side, double fromTop, double out, Vec3 eye,
                                  Entity looking) {
        Vec3 where = BlockAnchors.current().worldPosition(level, at);
        if (where == null) return false;
        if (where.distanceToSqr(at.getCenter()) > 1) return true;
        Vec3 front = point(at, side, 8, fromTop, out + 0.02);
        return eye.subtract(front).dot(Vec3.atLowerCornerOf(side.getNormal())) > 0
                && level.clip(new ClipContext(eye, front, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, looking))
                .getType() == HitResult.Type.MISS;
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

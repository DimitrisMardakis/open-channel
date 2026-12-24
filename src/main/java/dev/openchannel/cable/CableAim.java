package dev.openchannel.cable;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public final class CableAim {
    public static final double MISSED = -1;
    private static final double EASIER = 0.03;

    private CableAim() {}

    public static double at(List<Vec3> path, double half, Vec3 eye, Vec3 way, double far) {
        double wide = half + EASIER, nearest = Double.MAX_VALUE;
        for (int i = 1; i < path.size(); i++) {
            double hit = at(path.get(i - 1), path.get(i), wide, eye, way);
            if (hit >= 0 && hit <= far) nearest = Math.min(nearest, hit);
        }
        return nearest == Double.MAX_VALUE ? MISSED : nearest;
    }

    private static double at(Vec3 a, Vec3 b, double wide, Vec3 eye, Vec3 way) {
        Vec3 piece = b.subtract(a), off = eye.subtract(a);
        double length = piece.lengthSqr(), slant = way.dot(piece), along = piece.dot(off), ahead = way.dot(off);
        double apart = length - slant * slant;
        double t = apart < 1.0e-9 ? 0 : (along - slant * ahead) / apart;
        t = Mth.clamp(t, 0, 1);
        Vec3 there = a.add(piece.scale(t));
        double forward = there.subtract(eye).dot(way);
        double beside = eye.add(way.scale(forward)).distanceToSqr(there);
        if (forward < 0 || beside > wide * wide) return MISSED;
        return Math.max(0, forward - Math.sqrt(wide * wide - beside));
    }
}

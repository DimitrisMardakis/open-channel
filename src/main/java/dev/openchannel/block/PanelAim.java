package dev.openchannel.block;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public final class PanelAim {
    private PanelAim() {}

    public record Advice(double bearing, double tilt, double turnDegrees, boolean linedUp, boolean reachable, boolean tilts,
                         Direction betterFace, double errorDegrees) {}

    public static double bearingOf(Direction facing) {
        return switch (facing) {
            case EAST -> 90;
            case SOUTH -> 180;
            case WEST -> 270;
            default -> 0;
        };
    }

    public static double bearingOf(Direction facing, double swing) {
        return normalise(bearingOf(facing) + swing);
    }

    public static double bearingOf(AntennaMast.MountedPanel panel) {
        return bearingOf(panel.facing(), panel.aim().swing());
    }

    public static double bearing(Vec3 from, Vec3 to) {
        return normalise(Math.toDegrees(Math.atan2(to.x - from.x, -(to.z - from.z))));
    }

    public static double elevation(Vec3 from, Vec3 to) {
        double flat = Math.hypot(to.x - from.x, to.z - from.z);
        return Math.toDegrees(Math.atan2(to.y - from.y, flat));
    }

    public static double turn(double from, double to) {
        double d = normalise(to - from);
        return d > 180 ? d - 360 : d;
    }

    public static Advice advise(AntennaMast.MountedPanel panel, double bearing, double elevation) {
        boolean fixed = panel.beam() != null && !panel.beam().turns();
        AntennaAim now = panel.aim();
        double most = AntennaAim.MOST_DEGREES, step = AntennaAim.STEP_DEGREES;
        double wantSwing = turn(bearingOf(panel.facing()), bearing);
        double wantTilt = panel.beam() != null ? now.tilt() : Math.clamp(elevation, -most, most);
        boolean reachable = Math.abs(wantSwing) <= most + (fixed ? 0 : step / 2);
        double swing = fixed ? 0 : settled(now.swing(), wantSwing), tilt = settled(now.tilt(), wantTilt);
        double turned = Math.abs(swing - now.swing()) + Math.abs(tilt - now.tilt());
        double reached = bearingOf(panel.facing(), swing);
        return new Advice(reached, tilt, turned, turned == 0, reachable, panel.beam() == null, faceFor(bearing), Math.abs(turn(reached, bearing)));
    }

    private static double settled(double now, double want) {
        double step = AntennaAim.STEP_DEGREES;
        return Math.abs(now - want) <= step / 2 ? now : AntennaAim.nearest(want, step);
    }

    public static Advice best(List<AntennaMast.MountedPanel> panels, double bearing, double elevation) {
        Advice best = null;
        for (AntennaMast.MountedPanel panel : panels) {
            Advice one = advise(panel, bearing, elevation);
            if (best == null || score(one) < score(best)) best = one;
        }
        return best;
    }

    public static int[] assign(List<AntennaMast.MountedPanel> panels, List<double[]> wants) {
        int[] panelOf = new int[wants.size()];
        java.util.Arrays.fill(panelOf, -1);
        boolean[] taken = new boolean[panels.size()];
        for (int k = 0; k < wants.size(); k++) {
            int best = -1;
            double bestScore = Double.MAX_VALUE;
            for (int i = 0; i < panels.size(); i++) {
                if (taken[i]) continue;
                double score = score(advise(panels.get(i), wants.get(k)[0], wants.get(k)[1]));
                if (score < bestScore) {
                    best = i;
                    bestScore = score;
                }
            }
            if (best >= 0) {
                taken[best] = true;
                panelOf[k] = best;
            }
        }
        return panelOf;
    }

    private static double score(Advice advice) {
        return (advice.reachable() ? 0 : 1000) + advice.turnDegrees();
    }

    public static Direction faceFor(double bearing) {
        return Direction.from2DDataValue(((int) Math.round(normalise(bearing) / 90.0) + 2) % 4);
    }

    private static double normalise(double degrees) {
        double d = degrees % 360.0;
        return d < 0 ? d + 360.0 : d;
    }
}

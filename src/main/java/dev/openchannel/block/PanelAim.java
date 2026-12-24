package dev.openchannel.block;

import dev.openchannel.signal.PanelPattern;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public final class PanelAim {
    private PanelAim() {}

    public record Advice(int swingUses, int tiltUses, boolean reachable, Direction betterFace,
                         double errorDegrees) {
        public boolean linedUp() {
            return swingUses == 0 && tiltUses == 0;
        }
    }

    public static double bearingOf(Direction facing) {
        return switch (facing) {
            case EAST -> 90;
            case SOUTH -> 180;
            case WEST -> 270;
            default -> 0;
        };
    }

    public static double bearingOf(AntennaMast.MountedPanel panel) {
        return normalise(bearingOf(panel.facing()) + panel.swing() * PanelPattern.STEP_DEGREES);
    }

    public static double tiltOf(AntennaMast.MountedPanel panel) {
        return panel.tilt() * PanelPattern.STEP_DEGREES;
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
        int most = fixed ? 0 : PanelBlock.MIDDLE;
        double fromFace = turn(bearingOf(panel.facing()), bearing);
        int wantSwing = fixed ? (int) Math.round(fromFace / 90.0) : (int) Math.round(fromFace / PanelPattern.STEP_DEGREES);
        int wantTilt = panel.beam() != null ? panel.tilt() : (int) Math.clamp(Math.round(elevation / PanelPattern.STEP_DEGREES), -most, most);
        Direction better = faceFor(bearing);
        boolean reachable = Math.abs(wantSwing) <= most;
        int swing = Math.clamp(wantSwing, -most, most);
        double error = Math.abs(turn(normalise(bearingOf(panel.facing()) + swing * PanelPattern.STEP_DEGREES),
                bearing));
        return new Advice(uses(panel.swing(), swing), uses(panel.tilt(), wantTilt), reachable, better, error);
    }

    private static int uses(int from, int to) {
        return Math.floorMod(to - from, 2 * PanelBlock.MIDDLE + 1);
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
            int best = -1, bestScore = Integer.MAX_VALUE;
            for (int i = 0; i < panels.size(); i++) {
                if (taken[i]) continue;
                int score = score(advise(panels.get(i), wants.get(k)[0], wants.get(k)[1]));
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

    private static int score(Advice advice) {
        return (advice.reachable() ? 0 : 1000) + advice.swingUses() + advice.tiltUses();
    }

    public static Direction faceFor(double bearing) {
        return Direction.from2DDataValue(((int) Math.round(normalise(bearing) / 90.0) + 2) % 4);
    }

    public static Component describe(Advice advice) {
        Component swing = uses("swing", advice.swingUses());
        Component tilt = uses("tilt", advice.tiltUses());
        if (advice.swingUses() == 0) return tilt;
        if (advice.tiltUses() == 0) return swing;
        return Component.translatable("message.openchannel.panel_and", swing, tilt);
    }

    private static Component uses(String what, int many) {
        return Component.translatable("message.openchannel.panel_" + what + (many == 1 ? "_one" : ""), many);
    }

    private static double normalise(double degrees) {
        double d = degrees % 360.0;
        return d < 0 ? d + 360.0 : d;
    }
}

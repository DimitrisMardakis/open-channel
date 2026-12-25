package dev.openchannel.block;

import net.minecraft.core.Direction;
import org.joml.Matrix4f;

public final class AntennaPose {
    public static final float PIPE = 14.6f / 16, BACK = 12.5f / 16, LOW = 1.4f / 16, HIGH = 14.2f / 16;
    public static final float ARM = 13.8f / 16, REST = 0.3f / 16, APART = HIGH - LOW;
    private static final float LONGEST_ARM = armLength(AntennaAim.MOST_DEGREES);

    private AntennaPose() {}

    public static Matrix4f swung(Direction facing, AntennaAim aim) {
        return new Matrix4f().translate(0.5f, 0, 0.5f).rotateY((float) Math.toRadians(180 - facing.toYRot()))
                .translate(-0.5f, 0, -0.5f)
                .translate(0.5f, 0, PIPE).rotateY((float) -Math.toRadians(aim.swing())).translate(-0.5f, 0, -PIPE);
    }

    public static Matrix4f cover(AntennaAim aim) {
        float hinge = aim.tilt() > 0 ? HIGH : LOW;
        return new Matrix4f().translate(0, hinge, BACK).rotateX((float) Math.toRadians(aim.tilt()))
                .translate(0, -hinge, -BACK);
    }

    public static Matrix4f pivot(AntennaAim aim) {
        return new Matrix4f().translate(0, aim.tilt() > 0 ? APART : 0, 0);
    }

    public static Matrix4f arm(AntennaAim aim) {
        float hinge = aim.tilt() > 0 ? LOW : HIGH;
        double up = drop(aim.tilt()) * (aim.tilt() > 0 ? 1 : -1);
        return new Matrix4f().translate(0, hinge, ARM).rotateX((float) Math.atan2(up, out(aim.tilt())))
                .scale(1, 1, armLength(aim.tilt()) / LONGEST_ARM).translate(0, -HIGH, -ARM);
    }

    private static double drop(double tilt) {
        return APART * (1 - Math.cos(Math.toRadians(tilt)));
    }

    private static double out(double tilt) {
        return ARM - BACK - REST + APART * Math.sin(Math.toRadians(Math.abs(tilt)));
    }

    private static float armLength(double tilt) {
        return (float) Math.hypot(out(tilt), drop(tilt));
    }
}

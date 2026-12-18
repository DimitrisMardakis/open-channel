package dev.openchannel.signal;

import dev.openchannel.radio.Frequency;
import net.minecraft.world.phys.Vec3;

/** Non-relativistic radio Doppler . */
public final class RadioDoppler {
    private static final double C = Frequency.SPEED_OF_LIGHT_BLOCKS_PER_SECOND;
    private static final double MIN_PITCH = 0.5;
    private static final double MAX_PITCH = 1.5;

    private RadioDoppler() {}

    public static double receivedOverEmitted(Vec3 emitter, Vec3 emitterVelocity,
                                             Vec3 receiver, Vec3 receiverVelocity) {
        Vec3 delta = receiver.subtract(emitter);
        double distance = delta.length();
        if (!(distance > 1.0e-9)) return 1.0;
        Vec3 direction = delta.scale(1.0 / distance);
        double emitterRadial = emitterVelocity.dot(direction);
        double receiverRadial = receiverVelocity.dot(direction);
        if (Math.abs(emitterRadial) >= C || Math.abs(receiverRadial) >= C) return 1.0;
        return (C - receiverRadial) / (C - emitterRadial);
    }

    /** Signed radial velocity */
    public static double radialVelocity(Vec3 emitter, Vec3 emitterVelocity,
                                        Vec3 receiver, Vec3 receiverVelocity) {
        Vec3 delta = receiver.subtract(emitter);
        double distance = delta.length();
        if (!(distance > 1.0e-9)) return 0.0;
        Vec3 direction = delta.scale(1.0 / distance);
        return receiverVelocity.dot(direction) - emitterVelocity.dot(direction);
    }

    public static double shiftHz(Frequency frequency, Vec3 emitter, Vec3 emitterVelocity,
                                 Vec3 receiver, Vec3 receiverVelocity) {
        return frequency.hertz() * (receivedOverEmitted(emitter, emitterVelocity, receiver, receiverVelocity) - 1.0);
    }

    /**
     * Audio pitch factor. 
     */
    public static float audioPitch(Vec3 emitter, Vec3 emitterVelocity,
                                   Vec3 receiver, Vec3 receiverVelocity, double exaggeration) {
        if (!(exaggeration > 0.0) || !Double.isFinite(exaggeration)) return 1.0f;
        double ratio = receivedOverEmitted(emitter, emitterVelocity, receiver, receiverVelocity);
        double exaggerated = 1.0 + (ratio - 1.0) * exaggeration;
        return (float) Math.clamp(exaggerated, MIN_PITCH, MAX_PITCH);
    }
}

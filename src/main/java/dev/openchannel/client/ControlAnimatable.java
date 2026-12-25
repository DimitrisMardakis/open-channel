package dev.openchannel.client;

import dev.openchannel.rack.Control;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;
import software.bernie.geckolib.util.RenderUtil;

final class ControlAnimatable implements GeoAnimatable {
    private static final RawAnimation PRESS = RawAnimation.begin().thenPlay("press");
    private static final RawAnimation ON = RawAnimation.begin().thenLoop("on");
    private static final RawAnimation OFF = RawAnimation.begin().thenLoop("off");
    private static final int FLIP_TICKS = 3;
    private static final double SWEEP = Math.toRadians(270);
    private static final double CATCH_UP_PER_TICK = 0.45;

    private final Control control;
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private double value;
    private double angle = Double.NaN;
    private double angleAt;

    ControlAnimatable(Control control) {
        this.control = control;
    }

    Control control() {
        return control;
    }

    void show(double value) {
        this.value = value;
    }

    boolean on() {
        return value != 0;
    }

    void press() {
        cache.getManagerForId(hashCode()).tryTriggerAnimation("press", "press");
    }

    double angle() {
        double now = getTick(this);
        double target = control.endless() ? value * Math.toRadians(control.notch()) : control.kind() == Control.Kind.SLIDER || control.kind() == Control.Kind.SELECTOR ? control.fraction(value) - 0.5 : (control.fraction(value) - 0.5) * SWEEP;
        double behind = control.endless() ? Math.IEEEremainder(angle - target, 2 * Math.PI) : angle - target;
        angle = Double.isNaN(angle) ? target
                : target + behind * Math.pow(1 - CATCH_UP_PER_TICK, Math.max(0, now - angleAt));
        angleAt = now;
        return angle;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        switch (control.kind()) {
            case BUTTON, POWER -> controllers.add(new AnimationController<>(this, "press", 0, state -> PlayState.STOP)
                    .triggerableAnim("press", PRESS));
            case SWITCH -> controllers.add(new AnimationController<>(this, "flip", FLIP_TICKS,
                    state -> state.setAndContinue(value != 0 ? ON : OFF)));
            case KNOB, WHEEL, SLIDER, LABEL, SCREEN, SLOT, SELECTOR -> {}
        }
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    @Override
    public double getTick(Object animatable) {
        return RenderUtil.getCurrentTick();
    }
}

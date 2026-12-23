package dev.openchannel.client;

import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;
import software.bernie.geckolib.util.RenderUtil;

final class PanelPart implements GeoAnimatable {
    private final String bone;
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    PanelPart(String bone) {
        this.bone = bone;
    }

    String bone() {
        return bone;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {}

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    @Override
    public double getTick(Object animatable) {
        return RenderUtil.getCurrentTick();
    }
}

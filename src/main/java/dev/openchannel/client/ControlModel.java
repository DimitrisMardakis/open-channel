package dev.openchannel.client;

import dev.openchannel.OpenChannel;
import dev.openchannel.rack.Control;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

import java.util.Locale;

final class ControlModel extends GeoModel<ControlAnimatable> {
    static final ResourceLocation TEXTURE = OpenChannel.id("textures/control/control.png");
    private static final ResourceLocation DIGITS = OpenChannel.id("textures/control/wheel.png");

    private final Control.Kind kind;
    private final ResourceLocation model;
    private final ResourceLocation animation;

    ControlModel(Control.Kind kind) {
        String name = kind.name().toLowerCase(Locale.ROOT);
        this.kind = kind;
        this.model = OpenChannel.id("geo/control/" + name + ".geo.json");
        this.animation = OpenChannel.id("animations/control/" + name + ".animation.json");
    }

    @Override
    public ResourceLocation getModelResource(ControlAnimatable control) {
        return model;
    }

    @Override
    public ResourceLocation getTextureResource(ControlAnimatable control) {
        return kind == Control.Kind.WHEEL ? DIGITS : TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(ControlAnimatable control) {
        return animation;
    }

    @Override
    public void setCustomAnimations(ControlAnimatable control, long instanceId, AnimationState<ControlAnimatable> state) {
        if (kind == Control.Kind.KNOB) getBone("knob").ifPresent(bone -> bone.setRotZ((float) control.angle()));
        if (kind == Control.Kind.WHEEL) getBone("wheel").ifPresent(bone -> bone.setRotX((float) control.angle()));
    }
}

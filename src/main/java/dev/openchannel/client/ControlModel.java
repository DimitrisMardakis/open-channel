package dev.openchannel.client;

import dev.openchannel.OpenChannel;
import dev.openchannel.rack.Control;
import dev.openchannel.rack.WheelLink;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

import java.util.Locale;

final class ControlModel extends GeoModel<ControlAnimatable> {
    static final ResourceLocation TEXTURE = OpenChannel.id("textures/control/control.png");
    private static final ResourceLocation DIGITS = OpenChannel.id("textures/control/wheel.png");
    private static final ResourceLocation LETTERS = OpenChannel.id("textures/control/wheel_letters.png");
    private static final ResourceLocation LETTERS_MODEL = OpenChannel.id("geo/control/wheel_letters.geo.json");

    private final Control.Kind kind;
    private final boolean letters;
    private final ResourceLocation model;
    private final ResourceLocation animation;

    ControlModel(Control.Kind kind, boolean letters) {
        String name = kind.name().toLowerCase(Locale.ROOT);
        this.kind = kind;
        this.letters = letters && kind == Control.Kind.WHEEL;
        this.model = this.letters ? LETTERS_MODEL : OpenChannel.id("geo/control/" + name + ".geo.json");
        this.animation = OpenChannel.id("animations/control/" + name + ".animation.json");
    }

    @Override
    public ResourceLocation getModelResource(ControlAnimatable control) {
        return model;
    }

    @Override
    public ResourceLocation getTextureResource(ControlAnimatable control) {
        if (kind != Control.Kind.WHEEL) return TEXTURE;
        return letters ? LETTERS : DIGITS;
    }

    @Override
    public ResourceLocation getAnimationResource(ControlAnimatable control) {
        return animation;
    }

    @Override
    public void setCustomAnimations(ControlAnimatable control, long instanceId, AnimationState<ControlAnimatable> state) {
        if (kind == Control.Kind.KNOB) getBone("knob").ifPresent(bone -> bone.setRotZ((float) control.angle()));
        if (kind == Control.Kind.WHEEL && !letters) getBone("wheel").ifPresent(bone -> bone.setRotX((float) control.angle()));
    }
}

package dev.openchannel.client;

import dev.openchannel.OpenChannel;
import dev.openchannel.rack.Control;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

import java.util.Locale;

final class ControlModel extends GeoModel<ControlAnimatable> {
    static final ResourceLocation TEXTURE = OpenChannel.id("textures/control/control.png");
    static final ResourceLocation PAPER = OpenChannel.id("textures/control/paper.png");
    private static final ResourceLocation POWER = OpenChannel.id("textures/control/power.png");
    private static final ResourceLocation DIGITS = OpenChannel.id("textures/control/wheel.png");
    private static final ResourceLocation LETTERS = OpenChannel.id("textures/control/wheel_letters.png");
    private static final ResourceLocation LETTERS_MODEL = OpenChannel.id("geo/control/wheel_letters.geo.json");

    private final Control.Kind kind;
    private final boolean letters;
    private final ResourceLocation model;
    private final ResourceLocation animation;

    ControlModel(Control.Kind kind, boolean plain, boolean letters) {
        String name = kind.name().toLowerCase(Locale.ROOT);
        this.kind = kind;
        this.letters = letters && kind == Control.Kind.WHEEL;
        this.model = this.letters ? LETTERS_MODEL : OpenChannel.id("geo/control/" + name + (plain && (kind == Control.Kind.BUTTON || kind == Control.Kind.SWITCH) ? "_plain" : "") + ".geo.json");
        this.animation = OpenChannel.id("animations/control/" + name + ".animation.json");
    }

    @Override
    public ResourceLocation getModelResource(ControlAnimatable control) {
        return model;
    }

    @Override
    public ResourceLocation getTextureResource(ControlAnimatable control) {
        return switch (kind) {
            case WHEEL -> letters ? LETTERS : DIGITS;
            case LABEL -> PAPER;
            case POWER -> POWER;
            default -> TEXTURE;
        };
    }

    @Override
    public ResourceLocation getAnimationResource(ControlAnimatable control) {
        return animation;
    }

    @Override
    public void setCustomAnimations(ControlAnimatable control, long instanceId, AnimationState<ControlAnimatable> state) {
        if (kind == Control.Kind.KNOB) getBone("knob").ifPresent(bone -> bone.setRotZ((float) control.angle()));
        if (kind == Control.Kind.SLIDER) {
            getBone("cap").ifPresent(bone -> bone.setPosY((float) control.angle() * 2 * kind.rise()));
        }
        if (kind == Control.Kind.SELECTOR) {
            getBone("lever").ifPresent(bone -> bone.setPosX((float) control.angle() * 2 * Control.SELECTOR_TRAVEL));
        }
        if (kind == Control.Kind.LABEL || kind == Control.Kind.POWER) {
            getBone("on").ifPresent(bone -> bone.setHidden(!control.on()));
            getBone("off").ifPresent(bone -> bone.setHidden(control.on()));
        }
        if (kind == Control.Kind.WHEEL && !letters) getBone("wheel").ifPresent(bone -> bone.setRotX((float) control.angle()));
    }
}

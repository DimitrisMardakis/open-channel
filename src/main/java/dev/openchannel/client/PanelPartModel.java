package dev.openchannel.client;

import dev.openchannel.OpenChannel;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

import java.util.List;

final class PanelPartModel extends GeoModel<PanelPart> {
    private final ResourceLocation model;
    private final ResourceLocation texture;
    private final ResourceLocation animation;
    private final List<String> choices;

    PanelPartModel(String name, List<String> choices) {
        this(name, choices, ControlModel.TEXTURE);
    }

    PanelPartModel(String name, List<String> choices, ResourceLocation texture) {
        this.texture = texture;
        this.model = OpenChannel.id("geo/control/" + name + ".geo.json");
        this.animation = OpenChannel.id("animations/control/" + name + ".animation.json");
        this.choices = choices;
    }

    @Override
    public ResourceLocation getModelResource(PanelPart part) {
        return model;
    }

    @Override
    public ResourceLocation getTextureResource(PanelPart part) {
        return texture;
    }

    @Override
    public ResourceLocation getAnimationResource(PanelPart part) {
        return animation;
    }

    @Override
    public void setCustomAnimations(PanelPart part, long instanceId, AnimationState<PanelPart> state) {
        for (String choice : choices) {
            getBone(choice).ifPresent(bone -> bone.setHidden(!choice.equals(part.bone())));
        }
    }
}

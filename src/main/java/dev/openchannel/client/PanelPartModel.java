package dev.openchannel.client;

import dev.openchannel.OpenChannel;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

import java.util.List;

final class PanelPartModel extends GeoModel<PanelPart> {
    private final ResourceLocation model;
    private final ResourceLocation animation;
    private final List<String> choices;

    PanelPartModel(String name, List<String> choices) {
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
        return ControlModel.TEXTURE;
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

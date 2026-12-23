package dev.openchannel.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.openchannel.OpenChannel;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.Gauge;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoObjectRenderer;
import software.bernie.geckolib.util.GeckoLibUtil;
import software.bernie.geckolib.util.RenderUtil;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

final class GaugeRenderer {
    private static final double SWEEP = Math.toRadians(100);
    private static final double CATCH_UP_PER_TICK = 0.25;

    private record Slot(int bay, int gauge) {}

    private static final Map<BlockEntity, Map<Slot, Needle>> SHOWN = new WeakHashMap<>();
    private static final GeoObjectRenderer<Needle> RENDERER = new GeoObjectRenderer<>(new Model());

    private GaugeRenderer() {}

    static void render(RackBlockEntity rack, Direction facing, int start, List<Gauge> gauges, ItemStack stack,
                       PoseStack pose, MultiBufferSource buffers, int light, float partialTick) {
        for (int i = 0; i < gauges.size(); i++) {
            Gauge gauge = gauges.get(i);
            pose.pushPose();
            ControlRenderer.moveTo(pose, rack.getBlockPos(), facing, start, gauge.u(), gauge.v(), gauge.size());
            draw(rack, start, i, gauge.scale(), gauge.fraction(stack, rack.statusOf(start)), pose, buffers, light, partialTick);
            pose.popPose();
        }
    }

    static void draw(BlockEntity owner, int bay, int index, Gauge.Scale scale, double fraction, PoseStack pose,
                     MultiBufferSource buffers, int light, float partialTick) {
        Needle needle = SHOWN.computeIfAbsent(owner, key -> new HashMap<>())
                .computeIfAbsent(new Slot(bay, index), key -> new Needle());
        needle.target = (fraction - 0.5) * SWEEP;
        needle.scale = scale;
        RENDERER.render(pose, needle, buffers, null, null, light, partialTick);
    }

    private static final class Needle implements GeoAnimatable {
        private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
        private Gauge.Scale scale;
        private double target;
        private double angle = Double.NaN;
        private double angleAt;

        private double angle() {
            double now = getTick(this);
            angle = Double.isNaN(angle) ? target
                    : target + (angle - target) * Math.pow(1 - CATCH_UP_PER_TICK, Math.max(0, now - angleAt));
            angleAt = now;
            return angle;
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

    private static final class Model extends GeoModel<Needle> {
        private static final ResourceLocation MODEL = OpenChannel.id("geo/control/gauge.geo.json");
        private static final ResourceLocation TEXTURE = OpenChannel.id("textures/control/gauge.png");
        private static final ResourceLocation ANIMATION = OpenChannel.id("animations/control/gauge.animation.json");

        @Override
        public ResourceLocation getModelResource(Needle needle) {
            return MODEL;
        }

        @Override
        public ResourceLocation getTextureResource(Needle needle) {
            return TEXTURE;
        }

        @Override
        public ResourceLocation getAnimationResource(Needle needle) {
            return ANIMATION;
        }

        @Override
        public void setCustomAnimations(Needle needle, long instanceId, AnimationState<Needle> state) {
            for (Gauge.Scale scale : Gauge.Scale.values()) {
                getBone(scale.name().toLowerCase(Locale.ROOT)).ifPresent(bone -> bone.setHidden(scale != needle.scale));
            }
            getBone("needle").ifPresent(bone -> {
                bone.setHidden(needle.scale == Gauge.Scale.SIGNAL);
                bone.setRotZ((float) needle.angle());
            });
            getBone("red_needle").ifPresent(bone -> bone.setRotZ((float) needle.angle()));
        }
    }
}

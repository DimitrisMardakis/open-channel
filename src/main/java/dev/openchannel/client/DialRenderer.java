package dev.openchannel.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.openchannel.OpenChannel;
import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.Surplus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoObjectRenderer;
import software.bernie.geckolib.util.GeckoLibUtil;
import software.bernie.geckolib.util.RenderUtil;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

final class DialRenderer {
    private static final double TEXT_DISTANCE = 16;
    private static final double TEXT_OUT = 0.2 * RackFace.PIXEL;
    private static final float TEXT_ABOVE = 0.4f;
    private static final float TEXT_HEIGHT = 0.8f;
    private static final float WIDEST_TEXT = 6.3f;
    static final int INK = 0xFF2A2926;
    private static final float NEEDLE_TRAVEL = 6.4f;
    private static final int LETTER_HEIGHT = 7;

    private static final Map<Object, Map<Integer, Dial>> DIALS = new WeakHashMap<>();
    private static final GeoObjectRenderer<Dial> DIAL = new GeoObjectRenderer<>(new DialModel());

    private DialRenderer() {}

    static void render(BlockEntity owner, int bay, BlockPos at, Direction facing, float u, float v, double out, boolean on,
                       double needle, String text, PoseStack pose, MultiBufferSource buffers, int light, float partialTick) {
        Vec3 center = RackFace.point(at, facing, u, v, out);
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        pose.pushPose();
        pose.translate(center.x - at.getX(), center.y - at.getY(), center.z - at.getZ());
        pose.mulPose(Axis.YP.rotationDegrees(180f - facing.toYRot()));
        render(owner, bay, on, needle, eye.closerThan(at.getCenter(), TEXT_DISTANCE) ? text : null, pose, buffers, light, partialTick);
        pose.popPose();
    }

    static void render(Object owner, int bay, boolean on, double needle, @Nullable String text, PoseStack pose,
                       MultiBufferSource buffers, int light, float partialTick) {
        render(owner, bay, on, needle, text, Surplus.DIAL_SIZE, pose, buffers, light, partialTick);
    }

    static void render(Object owner, int bay, boolean on, double needle, @Nullable String text, float size, PoseStack pose,
                       MultiBufferSource buffers, int light, float partialTick) {
        Dial dial = DIALS.computeIfAbsent(owner, key -> new HashMap<>()).computeIfAbsent(bay, key -> new Dial());
        dial.on = on;
        dial.target = needle;
        int lit = on ? LightTexture.FULL_BRIGHT : light;
        pose.pushPose();
        ControlRenderer.sized(pose, size);
        DIAL.render(pose, dial, buffers, null, null, lit, partialTick);
        pose.popPose();
        if (text != null) write(text, size, lit, pose, buffers);
    }

    private static void write(String text, float size, int light, PoseStack pose, MultiBufferSource buffers) {
        Font font = Minecraft.getInstance().font;
        float wide = Math.max(1, font.width(text) - 1);
        float scale = (float) (Math.min(TEXT_HEIGHT / LETTER_HEIGHT, WIDEST_TEXT / wide) * size * RackFace.PIXEL);
        pose.pushPose();
        pose.translate(0, TEXT_ABOVE * size * RackFace.PIXEL, -TEXT_OUT);
        pose.mulPose(Axis.YP.rotationDegrees(180));
        pose.scale(scale, -scale, scale);
        font.drawInBatch(text, -wide / 2f, -LETTER_HEIGHT / 2f, INK, false, pose.last().pose(), buffers,
                Font.DisplayMode.POLYGON_OFFSET, 0, light);
        pose.popPose();
    }

    private static final class Dial implements GeoAnimatable {
        private static final double CATCH_UP_PER_TICK = 0.35;

        private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
        private boolean on;
        private double target;
        private double shown = Double.NaN;
        private double shownAt;

        private double needle() {
            double now = getTick(this);
            shown = Double.isNaN(shown) ? target
                    : target + (shown - target) * Math.pow(1 - CATCH_UP_PER_TICK, Math.max(0, now - shownAt));
            shownAt = now;
            return shown;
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

    private static final class DialModel extends GeoModel<Dial> {
        private static final ResourceLocation MODEL = OpenChannel.id("geo/control/dial.geo.json");
        private static final ResourceLocation TEXTURE = OpenChannel.id("textures/control/dial.png");
        private static final ResourceLocation ANIMATION = OpenChannel.id("animations/control/dial.animation.json");

        @Override
        public ResourceLocation getModelResource(Dial dial) {
            return MODEL;
        }

        @Override
        public ResourceLocation getTextureResource(Dial dial) {
            return TEXTURE;
        }

        @Override
        public ResourceLocation getAnimationResource(Dial dial) {
            return ANIMATION;
        }

        @Override
        public void setCustomAnimations(Dial dial, long instanceId, AnimationState<Dial> state) {
            getBone("on").ifPresent(bone -> bone.setHidden(!dial.on));
            getBone("off").ifPresent(bone -> bone.setHidden(dial.on));
            getBone("needle").ifPresent(bone -> bone.setPosX((float) ((dial.needle() - 0.5) * NEEDLE_TRAVEL)));
        }
    }
}

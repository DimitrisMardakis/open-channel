package dev.openchannel.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.Control;
import dev.openchannel.rack.Controls;
import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.RackBays;
import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.WheelLink;
import dev.openchannel.radio.ScrambleCode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoObjectRenderer;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

final class ControlRenderer {
    private record Slot(int bay, int control) {}

    private static final Map<Object, Map<Slot, ControlAnimatable>> SHOWN = new WeakHashMap<>();
    private record Look(Control.Kind kind, boolean plain, boolean letters) {}

    private static final Map<Look, GeoObjectRenderer<ControlAnimatable>> BY_LOOK = new HashMap<>();

    private static final String GLOWING = "on";
    private static final float SMALL_PARTS_DISTANCE = 64;

    private ControlRenderer() {}

    static boolean close(PoseStack pose) {
        return pose.last().pose().getTranslation(new Vector3f()).length() < SMALL_PARTS_DISTANCE;
    }

    static boolean behind(PoseStack pose, Direction side) {
        Vector3f eye = pose.last().pose().invertAffine(new Matrix4f()).transformPosition(new Vector3f()).sub(0.5f, 0.5f, 0.5f);
        float out = eye.dot(side.step());
        float aside = (float) Math.sqrt(Math.max(0, eye.lengthSquared() - out * out));
        return 0.5f - out > aside + 1;
    }

    static boolean small(Control control) {
        return switch (control.kind()) {
            case BUTTON, SWITCH, KNOB, WHEEL, SELECTOR -> true;
            case SLIDER, LABEL, POWER, SCREEN, SLOT -> false;
        };
    }

    static void render(RackBlockEntity rack, Direction facing, int start, List<Control> controls, ItemStack stack,
                       boolean close, PoseStack pose, MultiBufferSource buffers, int light, float partialTick) {
        BlockPos at = rack.getBlockPos();
        boolean working = Lamp.working(rack.statusOf(start));
        for (int i = 0; i < controls.size(); i++) {
            Control control = controls.get(i);
            boolean label = control.kind() == Control.Kind.LABEL;
            if (!close && small(control)) continue;
            WheelLink wheel = control.link() instanceof WheelLink link ? link : null;
            boolean letters = wheel != null && wheel.notches() == ScrambleCode.LETTERS;
            double value = label ? working ? 1 : 0 : wheel != null ? rack.wheelsOf(start).digit(wheel.wheel())
                    : Controls.valueOf(stack, control);
            pose.pushPose();
            moveTo(pose, at, facing, start, control.u(), control.v(), control.size());
            draw(rack, start, i, control, value, pose, buffers, label && working ? LightTexture.FULL_BRIGHT : light, partialTick);
            pose.popPose();
            if (letters) drawLetter(rack, facing, start, control, wheel, pose, buffers);
        }
    }

    static void draw(Object owner, int bay, int index, Control control, double value, PoseStack pose,
                     MultiBufferSource buffers, int light, float partialTick) {
        ControlAnimatable shown = shownAt(owner, new Slot(bay, index), control);
        shown.show(value);
        boolean letters = control.link() instanceof WheelLink wheel && wheel.notches() == ScrambleCode.LETTERS;
        BY_LOOK.computeIfAbsent(new Look(control.kind(), control.size() != 1f, letters),
                        look -> new GeoObjectRenderer<>(new ControlModel(look.kind(), look.plain(), look.letters())) {
                            @Override
                            public void renderRecursively(PoseStack pose, ControlAnimatable shown, GeoBone bone, RenderType type,
                                                          MultiBufferSource buffers, VertexConsumer buffer, boolean again,
                                                          float partialTick, int light, int overlay, int color) {
                                boolean glows = look.kind() == Control.Kind.POWER && bone.getName().equals(GLOWING);
                                super.renderRecursively(pose, shown, bone, type, buffers, buffer, again, partialTick,
                                        glows ? LightTexture.FULL_BRIGHT : light, overlay, color);
                            }
                        })
                .render(pose, shown, buffers, null, null, light, partialTick);
    }

    private static void drawLetter(RackBlockEntity rack, Direction facing, int start, Control control,
                                   WheelLink wheel, PoseStack pose, MultiBufferSource buffers) {
        ScrambleCode code = rack.wheelsOf(start);
        if (code == null) return;
        String symbol = code.symbol(wheel.wheel());
        Font font = Minecraft.getInstance().font;
        int wide = font.width(symbol);
        pose.pushPose();
        toPanelFace(pose, rack.getBlockPos(), facing, start, control.u(), control.v());
        float scale = control.size() * 1.35f / 7f * (float) RackFace.PIXEL;
        pose.scale(scale, -scale, scale);
        font.drawInBatch(Component.literal(symbol).getVisualOrderText(), -wide / 2f, -3.5f, 0xFFFFFFFF,
                false, pose.last().pose(), buffers, Font.DisplayMode.POLYGON_OFFSET, 0, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }

    private static void toPanelFace(PoseStack pose, BlockPos at, Direction facing, int start, float u, float v) {
        Vec3 center = RackFace.point(at, facing, u, RackBays.PIXELS * start + v, 0.2 * RackFace.PIXEL);
        pose.translate(center.x - at.getX(), center.y - at.getY(), center.z - at.getZ());
        pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
    }

    static void moveTo(PoseStack pose, BlockPos rack, Direction facing, int start, float u, float v) {
        moveTo(pose, rack, facing, start, u, v, 1f);
    }

    static void moveTo(PoseStack pose, BlockPos rack, Direction facing, int start, float u, float v, float size) {
        moveTo(pose, rack, facing, u, RackBays.PIXELS * start + v, 0, size);
    }

    static void moveTo(PoseStack pose, BlockPos rack, Direction facing, float u, float fromTop, double out,
                       float size) {
        Vec3 center = RackFace.point(rack, facing, u, fromTop, out);
        pose.translate(center.x - rack.getX(), center.y - rack.getY(), center.z - rack.getZ());
        pose.mulPose(Axis.YP.rotationDegrees(180f - facing.toYRot()));
        sized(pose, size);
    }

    static void sized(PoseStack pose, float size) {
        pose.scale(size, size, size);
        pose.translate(-0.5f, -0.51f, -0.5f);
    }

    static void pressed(Controls.Place place) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;
        Controls.Found found = Controls.find(minecraft.level, place);
        if (found == null || !found.control().pushes()) return;
        shownAt(found.owner(), new Slot(place.bay(), place.control()), found.control()).press();
    }

    static void press(Object owner, int index, Control control) {
        shownAt(owner, new Slot(0, index), control).press();
    }

    private static ControlAnimatable shownAt(Object owner, Slot slot, Control control) {
        Map<Slot, ControlAnimatable> onRack = SHOWN.computeIfAbsent(owner, key -> new HashMap<>());
        ControlAnimatable shown = onRack.get(slot);
        if (shown == null || shown.control() != control) {
            shown = new ControlAnimatable(control);
            onRack.put(slot, shown);
        }
        return shown;
    }
}

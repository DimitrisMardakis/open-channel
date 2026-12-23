package dev.openchannel.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.Control;
import dev.openchannel.rack.Controls;
import dev.openchannel.rack.RackBays;
import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.WheelLink;
import dev.openchannel.radio.ScrambleCode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.renderer.GeoObjectRenderer;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

final class ControlRenderer {
    private record Slot(int bay, int control) {}

    private static final Map<RackBlockEntity, Map<Slot, ControlAnimatable>> SHOWN = new WeakHashMap<>();
    private record ModelKey(Control.Kind kind, boolean letters) {}

    private static final Map<ModelKey, GeoObjectRenderer<ControlAnimatable>> BY_KIND = new java.util.HashMap<>();

    private ControlRenderer() {}

    static void render(RackBlockEntity rack, Direction facing, int start, List<Control> controls, ItemStack stack,
                       PoseStack pose, MultiBufferSource buffers, int light, float partialTick) {
        BlockPos at = rack.getBlockPos();
        for (int i = 0; i < controls.size(); i++) {
            Control control = controls.get(i);
            ControlAnimatable shown = shownAt(rack, new Slot(start, i), control);
            WheelLink wheel = control.link() instanceof WheelLink link ? link : null;
            if (wheel != null) shown.show(rack.wheelsOf(start).digit(wheel.wheel()));
            else if (control.kind() == Control.Kind.SWITCH || control.turns()) shown.show(Controls.valueOf(stack, control));
            pose.pushPose();
            moveTo(pose, at, facing, start, control.u(), control.v());
            boolean letters = wheel != null && wheel.notches() == ScrambleCode.LETTERS;
            BY_KIND.computeIfAbsent(new ModelKey(control.kind(), letters),
                            key -> new GeoObjectRenderer<>(new ControlModel(key.kind(), key.letters())))
                    .render(pose, shown, buffers, null, null, light, partialTick);
            pose.popPose();
            if (letters) drawLetter(rack, facing, start, control, wheel, pose, buffers);
        }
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
        float scale = 1.35f / 7f * (float) RackFace.PIXEL;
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
        Vec3 center = RackFace.point(rack, facing, u, RackBays.PIXELS * start + v, 0);
        pose.translate(center.x - rack.getX(), center.y - rack.getY(), center.z - rack.getZ());
        pose.mulPose(Axis.YP.rotationDegrees(180f - facing.toYRot()));
        pose.translate(-0.5f, -0.51f, -0.5f);
    }

    static void pressed(Controls.Place place) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;
        Controls.Found found = Controls.find(minecraft.level, place);
        if (found == null || found.control().kind() != Control.Kind.BUTTON) return;
        shownAt(found.rack(), new Slot(place.bay(), place.control()), found.control()).press();
    }

    private static ControlAnimatable shownAt(RackBlockEntity rack, Slot slot, Control control) {
        Map<Slot, ControlAnimatable> onRack = SHOWN.computeIfAbsent(rack, key -> new HashMap<>());
        ControlAnimatable shown = onRack.get(slot);
        if (shown == null || shown.control() != control) {
            shown = new ControlAnimatable(control);
            onRack.put(slot, shown);
        }
        return shown;
    }
}

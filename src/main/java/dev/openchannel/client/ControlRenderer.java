package dev.openchannel.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.Control;
import dev.openchannel.rack.Controls;
import dev.openchannel.rack.RackBays;
import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.WheelLink;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
    private static final Map<Control.Kind, GeoObjectRenderer<ControlAnimatable>> BY_KIND =
            new EnumMap<>(Control.Kind.class);

    private ControlRenderer() {}

    static void render(RackBlockEntity rack, Direction facing, int start, List<Control> controls, ItemStack stack,
                       PoseStack pose, MultiBufferSource buffers, int light, float partialTick) {
        BlockPos at = rack.getBlockPos();
        for (int i = 0; i < controls.size(); i++) {
            Control control = controls.get(i);
            ControlAnimatable shown = shownAt(rack, new Slot(start, i), control);
            if (control.link() instanceof WheelLink link) shown.show(rack.wheelsOf(start).digit(link.wheel()));
            else if (control.kind() == Control.Kind.SWITCH || control.turns()) shown.show(Controls.valueOf(stack, control));
            pose.pushPose();
            moveTo(pose, at, facing, start, control.u(), control.v());
            BY_KIND.computeIfAbsent(control.kind(), kind -> new GeoObjectRenderer<>(new ControlModel(kind)))
                    .render(pose, shown, buffers, null, null, light, partialTick);
            pose.popPose();
        }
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

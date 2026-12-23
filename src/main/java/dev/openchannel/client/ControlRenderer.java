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
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoObjectRenderer;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

final class ControlRenderer {
    private record Slot(int bay, int control) {}

    private static final Map<BlockEntity, Map<Slot, ControlAnimatable>> SHOWN = new WeakHashMap<>();
    private record Look(Control.Kind kind, boolean plain) {}

    private static final Map<Look, GeoObjectRenderer<ControlAnimatable>> BY_LOOK = new HashMap<>();

    private static final String GLOWING = "on";

    private ControlRenderer() {}

    static void render(RackBlockEntity rack, Direction facing, int start, List<Control> controls, ItemStack stack,
                       PoseStack pose, MultiBufferSource buffers, int light, float partialTick) {
        BlockPos at = rack.getBlockPos();
        boolean working = Lamp.working(rack.statusOf(start));
        for (int i = 0; i < controls.size(); i++) {
            Control control = controls.get(i);
            boolean label = control.kind() == Control.Kind.LABEL;
            double value = label ? working ? 1 : 0 : control.link() instanceof WheelLink link ? rack.wheelsOf(start).digit(link.wheel())
                    : Controls.valueOf(stack, control);
            pose.pushPose();
            moveTo(pose, at, facing, start, control.u(), control.v(), control.size());
            draw(rack, start, i, control, value, pose, buffers, label && working ? LightTexture.FULL_BRIGHT : light, partialTick);
            pose.popPose();
        }
    }

    static void draw(BlockEntity owner, int bay, int index, Control control, double value, PoseStack pose,
                     MultiBufferSource buffers, int light, float partialTick) {
        ControlAnimatable shown = shownAt(owner, new Slot(bay, index), control);
        shown.show(value);
        BY_LOOK.computeIfAbsent(new Look(control.kind(), control.size() != 1f),
                        look -> new GeoObjectRenderer<>(new ControlModel(look.kind(), look.plain())) {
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

    private static ControlAnimatable shownAt(BlockEntity owner, Slot slot, Control control) {
        Map<Slot, ControlAnimatable> onRack = SHOWN.computeIfAbsent(owner, key -> new HashMap<>());
        ControlAnimatable shown = onRack.get(slot);
        if (shown == null || shown.control() != control) {
            shown = new ControlAnimatable(control);
            onRack.put(slot, shown);
        }
        return shown;
    }
}

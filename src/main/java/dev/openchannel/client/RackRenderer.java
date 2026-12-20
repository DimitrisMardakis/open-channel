package dev.openchannel.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.openchannel.block.AntennaBaseBlock;
import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.AntennaController;
import dev.openchannel.rack.RackBays;
import dev.openchannel.rack.RackModuleItem;
import dev.openchannel.rack.circuit.Wire;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

public final class RackRenderer implements BlockEntityRenderer<RackBlockEntity> {
    private static final float BAY_HEIGHT = 4f / 16f;

    private final ItemRenderer items;

    public RackRenderer(BlockEntityRendererProvider.Context context) {
        this.items = context.getItemRenderer();
    }

    @Override
    public void render(RackBlockEntity rack, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        renderCables(rack, pose, buffers);
        float turn = 180f - rack.getBlockState().getValue(RackBlock.FACING).toYRot();
        for (int start = 0; start < RackBays.COUNT; start++) {
            ItemStack stack = rack.moduleAt(start);
            if (!(stack.getItem() instanceof RackModuleItem module)) continue;
            int lowest = RackBays.lowest(start, module.size());
            pose.pushPose();
            pose.translate(0.5, 0.5, 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(turn));
            // Module models sit in the bottom bay; lift each one to its own bay.
            pose.translate(0, (RackBays.COUNT - 1 - lowest) * BAY_HEIGHT, 0);
            items.renderStatic(stack, ItemDisplayContext.NONE, light, overlay, pose, buffers, rack.getLevel(), 0);
            pose.popPose();
        }
    }

    @Override
    public boolean shouldRenderOffScreen(RackBlockEntity rack) {
        return hasCable(rack);
    }

    @Override
    public boolean shouldRender(RackBlockEntity rack, Vec3 cameraPos) {
        return hasCable(rack) || Vec3.atCenterOf(rack.getBlockPos()).closerThan(cameraPos, getViewDistance());
    }

    private static void renderCables(RackBlockEntity rack, PoseStack pose, MultiBufferSource buffers) {
        var level = rack.getLevel();
        if (level == null) return;
        for (int start = 0; start < RackBays.COUNT; start++) {
            ItemStack stack = rack.moduleAt(start);
            if (!AntennaController.isController(stack)) continue;
            BlockPos base = AntennaController.bound(stack);
            if (base == null) continue;
            if (level.isLoaded(base) && !(level.getBlockState(base).getBlock() instanceof AntennaBaseBlock)) continue;
            Direction socket = CableRenderer.baseSocketSide(level, base, rack.getBlockPos());
            CableRenderer.Endpoint atRack = CableRenderer.rackAnchor(rack, start);
            if (atRack == null) continue;
            CableRenderer.Endpoint atBase = CableRenderer.baseAnchorOnSide(base, socket);
            CableRenderer.render(pose, buffers, level, rack.getBlockPos(), atBase, atRack);
        }
        for (Wire wire : rack.clientWires()) {
            if (wire.from().node() == null || wire.to().node() == null) continue;
            if (!wire.from().node().rack().equals(rack.getBlockPos())) continue;
            CableRenderer.Endpoint from = CableRenderer.rackAnchor(rack, wire.from().node().bay());
            CableRenderer.Endpoint to = CableRenderer.rackAnchor(level, wire.to().node().rack(), wire.to().node().bay());
            if (from == null || to == null) continue;
            CableRenderer.render(pose, buffers, level, rack.getBlockPos(), from, to);
        }
    }

    private static boolean hasCable(RackBlockEntity rack) {
        for (int start = 0; start < RackBays.COUNT; start++) {
            ItemStack stack = rack.moduleAt(start);
            if (AntennaController.isController(stack) && AntennaController.bound(stack) != null) return true;
        }
        for (Wire wire : rack.clientWires()) {
            if (wire.from().node() != null && wire.to().node() != null
                    && wire.from().node().rack().equals(rack.getBlockPos())) return true;
        }
        return false;
    }
}

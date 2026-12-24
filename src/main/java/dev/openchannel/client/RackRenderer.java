package dev.openchannel.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.RackBays;
import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.RackModuleItem;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

public final class RackRenderer implements BlockEntityRenderer<RackBlockEntity> {
    private static final float BAY_HEIGHT = 4f / 16f;

    private final ItemRenderer items;

    public RackRenderer(BlockEntityRendererProvider.Context context) {
        this.items = context.getItemRenderer();
    }

    @Override
    public void render(RackBlockEntity rack, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        Direction facing = rack.getBlockState().getValue(RackBlock.FACING);
        float turn = 180f - facing.toYRot();
        for (int start = 0; start < RackBays.COUNT; start++) {
            ItemStack stack = rack.moduleAt(start);
            if (!(stack.getItem() instanceof RackModuleItem module)) continue;
            int lowest = RackBays.lowest(start, module.size());
            pose.pushPose();
            pose.translate(0.5, 0.5, 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(turn));
            pose.translate(0, (RackBays.COUNT - 1 - lowest) * BAY_HEIGHT, 0);
            items.renderStatic(stack, ItemDisplayContext.NONE, light, overlay, pose, buffers, rack.getLevel(), 0);
            pose.popPose();
            SocketRenderer.render(rack, RackFace.socketSide(facing), start, module.behaviour().ports(), pose, buffers, light, partialTick);
            ControlRenderer.render(rack, facing, start, module.behaviour().controls(), stack, pose, buffers, light,
                    partialTick);
            GaugeRenderer.render(rack, facing, start, module.behaviour().gauges(), stack, pose, buffers, light, partialTick);
            PanelRenderer.render(rack, facing, start, module.behaviour(), stack, pose, buffers, light, partialTick);
        }
    }
}

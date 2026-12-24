package dev.openchannel.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.RackBays;
import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.RackModuleItem;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

public final class RackRenderer implements BlockEntityRenderer<RackBlockEntity> {
    public RackRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public boolean shouldRender(RackBlockEntity rack, Vec3 camera) {
        return true;
    }

    @Override
    public void render(RackBlockEntity rack, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        Direction facing = rack.getBlockState().getValue(RackBlock.FACING);
        boolean close = ControlRenderer.close(pose);
        boolean front = !ControlRenderer.behind(pose, facing);
        boolean back = close && !ControlRenderer.behind(pose, RackFace.socketSide(facing));
        MultiBufferSource parts = PartBuffers.over(buffers);
        for (int start = 0; start < RackBays.COUNT; start++) {
            ItemStack stack = rack.moduleAt(start);
            if (!(stack.getItem() instanceof RackModuleItem module)) continue;
            if (back) SocketRenderer.render(rack, RackFace.socketSide(facing), start, module.behaviour().ports(), pose, parts, light, partialTick);
            if (!front) continue;
            ControlRenderer.render(rack, facing, start, module.behaviour().controls(), stack, close, pose, parts, light,
                    partialTick);
            GaugeRenderer.render(rack, facing, start, module.behaviour().gauges(), stack, pose, parts, light, partialTick);
            PanelRenderer.render(rack, facing, start, module.behaviour(), stack, pose, parts, light, partialTick);
        }
    }
}

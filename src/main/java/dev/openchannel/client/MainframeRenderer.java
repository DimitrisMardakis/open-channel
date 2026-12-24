package dev.openchannel.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.openchannel.block.MainframeBlock;
import dev.openchannel.block.MainframeBlockEntity;
import dev.openchannel.block.MainframeFront;
import dev.openchannel.rack.Gauge;
import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.Surplus;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

public final class MainframeRenderer implements BlockEntityRenderer<MainframeBlockEntity> {
    public MainframeRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public boolean shouldRender(MainframeBlockEntity mainframe, Vec3 camera) {
        return true;
    }

    @Override
    public void render(MainframeBlockEntity mainframe, float partialTick, PoseStack pose, MultiBufferSource buffers, int light,
                       int overlay) {
        BlockPos at = mainframe.getBlockPos();
        Direction facing = mainframe.getBlockState().getValue(MainframeBlock.FACING);
        if (ControlRenderer.behind(pose, facing)) return;
        buffers = PartBuffers.over(buffers);
        MainframeFront.Panel panel = mainframe.panel();
        int lit = panel.lit();
        for (int i = 0; i < MainframeFront.LAMPS; i++) {
            lamp(at, facing, MainframeFront.lampU(i), MainframeFront.lampV(i), MainframeFront.PLATE_OUT,
                    i < lit ? Lamp.Color.GREEN : null, pose, buffers, light, partialTick);
        }
        lamp(at, facing, MainframeFront.POWER_U, MainframeFront.STATUS_V, MainframeFront.OUT,
                panel.powered() ? Lamp.Color.GREEN : null, pose, buffers, light, partialTick);
        lamp(at, facing, MainframeFront.FAULT_U, MainframeFront.STATUS_V, MainframeFront.OUT,
                panel.fault() ? Lamp.Color.RED : null, pose, buffers, light, partialTick);
        pose.pushPose();
        ControlRenderer.moveTo(pose, at, facing, MainframeFront.METER_U, MainframeFront.METER_V, MainframeFront.OUT,
                MainframeFront.METER_SIZE);
        GaugeRenderer.draw(mainframe, 0, 0, Gauge.Scale.SIGNAL, panel.needle(), pose, buffers, light, partialTick);
        pose.popPose();
    }

    private static void lamp(BlockPos at, Direction facing, float u, float v, double out, Lamp.Color color, PoseStack pose,
                             MultiBufferSource buffers, int light, float partialTick) {
        pose.pushPose();
        ControlRenderer.moveTo(pose, at, facing, u, v, out, Surplus.SIZE);
        PanelRenderer.lamp(color, pose, buffers, light, partialTick);
        pose.popPose();
    }
}

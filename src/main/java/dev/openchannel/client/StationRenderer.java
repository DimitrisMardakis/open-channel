package dev.openchannel.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.Wire;
import dev.openchannel.station.StationBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class StationRenderer implements BlockEntityRenderer<StationBlockEntity> {
    public StationRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(StationBlockEntity station, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        Level level = station.getLevel();
        ModuleNode.Id transmitter = station.transmitter();
        if (level == null || transmitter == null) return;
        if (level.getBlockEntity(transmitter.rack()) instanceof dev.openchannel.block.RackBlockEntity rack) {
            for (Wire wire : rack.clientWires()) {
                if (wire.fromStation(station.getBlockPos())) return;
            }
        }
        CableRenderer.Endpoint to = CableRenderer.portAnchor(level, Wire.End.of(transmitter, 0), false);
        if (to == null) return;
        CableRenderer.Endpoint from = CableRenderer.baseAnchorFacing(level, station.getBlockPos(), transmitter.rack());
        CableRenderer.render(pose, buffers, level, station.getBlockPos(), from, to);
    }

    @Override
    public boolean shouldRenderOffScreen(StationBlockEntity station) {
        return station.transmitter() != null;
    }

    @Override
    public boolean shouldRender(StationBlockEntity station, Vec3 cameraPos) {
        return station.transmitter() != null || BlockEntityRenderer.super.shouldRender(station, cameraPos);
    }
}

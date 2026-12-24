package dev.openchannel.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.openchannel.draft.DraftingTableBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;

import java.util.List;

final class DraftOutline {
    private DraftOutline() {
    }

    static void draw(RenderHighlightEvent.Block event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;
        BlockPos at = event.getTarget().getBlockPos();
        BlockState state = minecraft.level.getBlockState(at);
        if (!(state.getBlock() instanceof DraftingTableBlock)) return;
        Vec3 camera = event.getCamera().getPosition();
        if (!camera.closerThan(at.getCenter(), StationRenderer.FARTHEST_OUTLINE)) return;
        event.setCanceled(true);
        PoseStack.Pose pose = event.getPoseStack().last();
        VertexConsumer lines = event.getMultiBufferSource().getBuffer(RenderType.lines());
        List<Vec3> left = DraftingTableBlock.boardSide(state, at, false).stream().map(corner -> corner.subtract(camera)).toList();
        List<Vec3> right = DraftingTableBlock.boardSide(state, at, true).stream().map(corner -> corner.subtract(camera)).toList();
        for (int i = 0; i < left.size(); i++) {
            int next = (i + 1) % left.size();
            StationRenderer.line(lines, pose, left.get(i), left.get(next));
            StationRenderer.line(lines, pose, right.get(i), right.get(next));
            StationRenderer.line(lines, pose, left.get(i), right.get(i));
        }
    }
}

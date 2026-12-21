package dev.openchannel.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaBaseBlock;
import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.Port;
import dev.openchannel.rack.RackBays;
import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.RackModuleItem;
import dev.openchannel.rack.circuit.Wire;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class RackRenderer implements BlockEntityRenderer<RackBlockEntity> {
    private static final float BAY_HEIGHT = 4f / 16f;
    private static final ResourceLocation SOCKET = OpenChannel.id("textures/block/port.png");
    private static final float SOCKET_HALF = 0.9f;

    private final ItemRenderer items;

    public RackRenderer(BlockEntityRendererProvider.Context context) {
        this.items = context.getItemRenderer();
    }

    @Override
    public void render(RackBlockEntity rack, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        renderCables(rack, pose, buffers);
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
            renderSockets(rack, facing, start, module, pose, buffers, light, overlay);
        }
    }

    private static void renderSockets(RackBlockEntity rack, Direction facing, int start, RackModuleItem module,
                                      PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        VertexConsumer buffer = buffers.getBuffer(RenderType.entityCutoutNoCull(SOCKET));
        BlockPos at = rack.getBlockPos();
        PoseStack.Pose last = pose.last();
        Vec3 normal = Vec3.atLowerCornerOf(facing.getNormal());
        for (Port port : module.behaviour().ports()) {
            float[] color = switch (port.type()) {
                case IN -> new float[]{0.45f, 0.85f, 0.45f};
                case OUT -> new float[]{0.95f, 0.6f, 0.25f};
                case JACK -> new float[]{0.95f, 0.85f, 0.3f};
            };
            double top = RackBays.PIXELS * start + port.v();
            Vec3[] corners = {
                    RackFace.point(at, facing, port.u() - SOCKET_HALF, top - SOCKET_HALF, 0.005),
                    RackFace.point(at, facing, port.u() + SOCKET_HALF, top - SOCKET_HALF, 0.005),
                    RackFace.point(at, facing, port.u() + SOCKET_HALF, top + SOCKET_HALF, 0.005),
                    RackFace.point(at, facing, port.u() - SOCKET_HALF, top + SOCKET_HALF, 0.005)
            };
            float[][] uv = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
            for (int i = 0; i < 4; i++) {
                Vec3 corner = corners[i];
                buffer.addVertex(last, (float) (corner.x - at.getX()), (float) (corner.y - at.getY()),
                                (float) (corner.z - at.getZ()))
                        .setColor(color[0], color[1], color[2], 1f)
                        .setUv(uv[i][0], uv[i][1])
                        .setOverlay(overlay)
                        .setLight(light)
                        .setNormal(last, (float) normal.x, (float) normal.y, (float) normal.z);
            }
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
        Level level = rack.getLevel();
        if (level == null) return;
        for (Wire wire : rack.clientWires()) {
            if (!drawnHere(rack, wire)) continue;
            CableRenderer.Endpoint from = endpoint(level, rack, wire.from(), true);
            CableRenderer.Endpoint to = endpoint(level, rack, wire.to(), false);
            if (from == null || to == null) continue;
            CableRenderer.render(pose, buffers, level, rack.getBlockPos(), from, to);
        }
    }

    private static CableRenderer.Endpoint endpoint(Level level, RackBlockEntity rack, Wire.End end, boolean leaving) {
        if (end.module()) return CableRenderer.portAnchor(level, end, leaving);
        if (end.isStation()) return CableRenderer.baseAnchorFacing(level, end.station(), rack.getBlockPos());
        if (!end.isAntenna()) return null;
        BlockPos base = end.antenna();
        if (level.isLoaded(base) && !(level.getBlockState(base).getBlock() instanceof AntennaBaseBlock)) return null;
        return CableRenderer.baseAnchorFacing(level, base, rack.getBlockPos());
    }

    private static boolean drawnHere(RackBlockEntity rack, Wire wire) {
        BlockPos here = rack.getBlockPos();
        if (wire.from().module()) return wire.from().node().rack().equals(here) && !wire.to().site();
        return (wire.from().isAntenna() || wire.from().isStation()) && wire.to().module()
                && wire.to().node().rack().equals(here);
    }

    private static boolean hasCable(RackBlockEntity rack) {
        for (Wire wire : rack.clientWires()) {
            if (drawnHere(rack, wire)) return true;
        }
        return false;
    }
}

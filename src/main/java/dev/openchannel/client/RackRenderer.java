package dev.openchannel.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.openchannel.OpenChannel;
import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.Port;
import dev.openchannel.rack.RackBays;
import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.RackModuleItem;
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
            renderSockets(rack, RackFace.socketSide(facing), start, module, pose, buffers, light, overlay);
            ControlRenderer.render(rack, facing, start, module.behaviour().controls(), stack, pose, buffers, light,
                    partialTick);
            GaugeRenderer.render(rack, facing, start, module.behaviour().gauges(), stack, pose, buffers, light, partialTick);
            PanelRenderer.render(rack, facing, start, module.behaviour(), stack, pose, buffers, light, partialTick);
        }
    }

    private static void renderSockets(RackBlockEntity rack, Direction side, int start, RackModuleItem module,
                                      PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        VertexConsumer buffer = buffers.getBuffer(RenderType.entityCutoutNoCull(SOCKET));
        BlockPos at = rack.getBlockPos();
        PoseStack.Pose last = pose.last();
        Vec3 normal = Vec3.atLowerCornerOf(side.getNormal());
        for (Port port : module.behaviour().ports()) {
            float[] color = switch (port.type()) {
                case IN -> new float[]{0.45f, 0.85f, 0.45f};
                case OUT -> new float[]{0.95f, 0.6f, 0.25f};
                case JACK -> new float[]{0.95f, 0.85f, 0.3f};
            };
            double top = RackBays.PIXELS * start + port.v();
            Vec3[] corners = {
                    RackFace.point(at, side, port.u() - SOCKET_HALF, top - SOCKET_HALF, 0.005),
                    RackFace.point(at, side, port.u() + SOCKET_HALF, top - SOCKET_HALF, 0.005),
                    RackFace.point(at, side, port.u() + SOCKET_HALF, top + SOCKET_HALF, 0.005),
                    RackFace.point(at, side, port.u() - SOCKET_HALF, top + SOCKET_HALF, 0.005)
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
}

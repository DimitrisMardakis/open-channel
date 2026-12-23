package dev.openchannel.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.openchannel.OpenChannel;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.Port;
import dev.openchannel.rack.RackBays;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import software.bernie.geckolib.renderer.GeoObjectRenderer;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class SocketRenderer {
    private static final Map<Port.Type, PanelPart> SOCKETS = new EnumMap<>(Port.Type.class);
    private static final GeoObjectRenderer<PanelPart> SOCKET;

    static {
        for (Port.Type type : Port.Type.values()) SOCKETS.put(type, new PanelPart(type.name().toLowerCase(Locale.ROOT)));
        SOCKET = new GeoObjectRenderer<>(new PanelPartModel("socket",
                SOCKETS.values().stream().map(PanelPart::bone).toList(), OpenChannel.id("textures/control/socket.png")));
    }

    private SocketRenderer() {}

    static void render(RackBlockEntity rack, Direction side, int start, List<Port> ports, PoseStack pose,
                       MultiBufferSource buffers, int light, float partialTick) {
        for (Port port : ports) {
            render(rack.getBlockPos(), side, port.u(), RackBays.PIXELS * start + port.v(), port.type(), pose, buffers, light, partialTick);
        }
    }

    static void render(BlockPos at, Direction side, float u, float fromTop, Port.Type type, PoseStack pose,
                       MultiBufferSource buffers, int light, float partialTick) {
        pose.pushPose();
        ControlRenderer.moveTo(pose, at, side, u, fromTop, 0, 1f);
        SOCKET.render(pose, SOCKETS.get(type), buffers, null, null, light, partialTick);
        pose.popPose();
    }
}

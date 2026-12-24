package dev.openchannel.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.openchannel.cable.CableAim;
import dev.openchannel.network.CableColourPayload;
import dev.openchannel.rack.CableColours;
import dev.openchannel.rack.circuit.Wire;
import dev.openchannel.world.SableSupport;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.FastColor;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

final class CableColouring {
    private static final double PROUD = 0.006;
    private static final double BEHIND_THE_BLOCK = 0.02;
    private static final int BRIGHTER = FastColor.ARGB32.color(56, 255, 255, 255);
    private static final int DARKER = FastColor.ARGB32.color(56, 0, 0, 0);

    record Shown(Wire wire, List<Vec3> path, double half, @Nullable DyeColor colour) {}

    private record Frame(Vec3 local, Vec3 world, Vec3 x, Vec3 y, Vec3 z) {
        private static final Frame STILL = new Frame(Vec3.ZERO, Vec3.ZERO, new Vec3(1, 0, 0), new Vec3(0, 1, 0),
                new Vec3(0, 0, 1));

        private static Frame at(Level level, Vec3 local) {
            if (!SableSupport.enabled()) return STILL;
            Vec3 world = SableSupport.project(level, local);
            if (world.distanceToSqr(local) < 1.0e-6) return STILL;
            return new Frame(local, world, axis(level, local, world, 1, 0, 0), axis(level, local, world, 0, 1, 0),
                    axis(level, local, world, 0, 0, 1));
        }

        private static Vec3 axis(Level level, Vec3 local, Vec3 world, double x, double y, double z) {
            return SableSupport.project(level, local.add(x, y, z)).subtract(world).normalize();
        }

        private Vec3 out(Vec3 at) {
            Vec3 off = at.subtract(local);
            return world.add(x.scale(off.x)).add(y.scale(off.y)).add(z.scale(off.z));
        }

        private Vec3 turnedIn(Vec3 way) {
            return new Vec3(way.dot(x), way.dot(y), way.dot(z));
        }

        private Vec3 in(Vec3 at) {
            return local.add(turnedIn(at.subtract(world)));
        }
    }

    private record Aimed(Shown cable, Frame frame, Vec3 at) {}

    @Nullable
    private static List<Vec3> glowing;
    private static Map<Long, CableMesh.Piece> glow = Map.of();

    private CableColouring() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(InputEvent.InteractionKeyMappingTriggered.class, CableColouring::onKey);
        NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.class, CableColouring::draw);
    }

    @Nullable
    private static Aimed aimed(Minecraft minecraft, Vec3 eye, Vec3 way) {
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null || !player.mayBuild() || CableColours.carpetOf(player).isEmpty()) return null;
        double nearest = player.blockInteractionRange();
        HitResult hit = minecraft.hitResult;
        if (hit != null && hit.getType() != HitResult.Type.MISS) {
            nearest = Math.min(nearest, SableSupport.project(minecraft.level, hit.getLocation()).distanceTo(eye) + BEHIND_THE_BLOCK);
        }
        Aimed found = null;
        for (Shown cable : CableRenderer.near(at -> SableSupport.project(minecraft.level, at), eye, nearest)) {
            Frame frame = Frame.at(minecraft.level, cable.path().getFirst());
            Vec3 from = frame.in(eye), toward = frame.turnedIn(way);
            double at = CableAim.at(cable.path(), cable.half(), from, toward, nearest);
            if (at == CableAim.MISSED) continue;
            nearest = at;
            found = new Aimed(cable, frame, from.add(toward.scale(at)));
        }
        return found;
    }

    private static void onKey(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!event.isUseItem() || event.isCanceled() || minecraft.player == null) return;
        Aimed aimed = aimed(minecraft, minecraft.player.getEyePosition(), minecraft.player.getViewVector(1));
        if (aimed == null) return;
        event.setCanceled(true);
        boolean bare = minecraft.player.isShiftKeyDown();
        DyeColor wanted = bare ? null : CableColours.of(CableColours.carpetOf(minecraft.player));
        event.setSwingHand(wanted != aimed.cable().colour());
        if (wanted == aimed.cable().colour()) return;
        PacketDistributor.sendToServer(new CableColourPayload(CableColours.Click.on(aimed.cable().wire(), aimed.at(), bare)));
    }

    private static void draw(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) return;
        Minecraft minecraft = Minecraft.getInstance();
        Camera camera = event.getCamera();
        Aimed aimed = minecraft.options.hideGui || minecraft.player == null ? null : aimed(minecraft,
                minecraft.player.getEyePosition(event.getPartialTick().getGameTimeDeltaPartialTick(true)),
                minecraft.player.getViewVector(event.getPartialTick().getGameTimeDeltaPartialTick(true)));
        if (aimed == null) {
            glowing = null;
            glow = Map.of();
            return;
        }
        if (glowing != aimed.cable().path()) {
            glowing = aimed.cable().path();
            glow = CableMesh.of(glowing, aimed.cable().half() + PROUD);
        }
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        VertexConsumer quads = buffers.getBuffer(RenderType.debugQuads());
        int color = aimed.cable().colour() == DyeColor.WHITE ? DARKER : BRIGHTER;
        glow.forEach((section, piece) -> piece.glow(section, quads, color,
                at -> aimed.frame().out(at).subtract(camera.getPosition())));
        buffers.endBatch(RenderType.debugQuads());
    }
}

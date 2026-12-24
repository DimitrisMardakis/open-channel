package dev.openchannel.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;

final class PartBuffers implements MultiBufferSource {
    private static final int FORGET_FRAMES = 1200;
    private static final PartBuffers ALL = new PartBuffers();

    private static final class Batch {
        private final ByteBufferBuilder bytes;
        @Nullable
        private BufferBuilder building;
        private long usedAt;

        private Batch(RenderType type) {
            bytes = new ByteBufferBuilder(type.bufferSize());
        }
    }

    private final Map<RenderType, Batch> batches = new HashMap<>();
    private final Matrix4f view = new Matrix4f();
    private boolean open;
    private long frame;

    private PartBuffers() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.class, event -> {
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) ALL.start();
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) ALL.draw();
        });
    }

    static MultiBufferSource over(MultiBufferSource buffers) {
        return ALL.open && buffers == Minecraft.getInstance().renderBuffers().bufferSource()
                && ALL.view.equals(RenderSystem.getModelViewMatrix()) ? ALL : buffers;
    }

    private void start() {
        if (open) draw();
        view.set(RenderSystem.getModelViewMatrix());
        open = true;
        frame++;
    }

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        if (!type.canConsolidateConsecutiveGeometry()) return Minecraft.getInstance().renderBuffers().bufferSource().getBuffer(type);
        Batch batch = batches.computeIfAbsent(type, Batch::new);
        batch.usedAt = frame;
        if (batch.building == null) batch.building = new BufferBuilder(batch.bytes, type.mode(), type.format());
        return batch.building;
    }

    private void draw() {
        if (!open) return;
        open = false;
        RenderSystem.getModelViewStack().pushMatrix().set(view);
        RenderSystem.applyModelViewMatrix();
        batches.entrySet().stream().filter(one -> one.getValue().building != null)
                .sorted(Comparator.comparingInt(one -> layer(one.getKey()))).forEach(one -> draw(one.getKey(), one.getValue()));
        RenderSystem.getModelViewStack().popMatrix();
        RenderSystem.applyModelViewMatrix();
        batches.values().removeIf(batch -> {
            if (frame - batch.usedAt < FORGET_FRAMES) return false;
            batch.bytes.close();
            return true;
        });
    }

    private static void draw(RenderType type, Batch batch) {
        MeshData mesh = batch.building.build();
        batch.building = null;
        if (mesh == null) return;
        if (type.sortOnUpload() && layer(type) == 0) mesh.sortQuads(batch.bytes, RenderSystem.getVertexSorting());
        type.draw(mesh);
    }

    private static int layer(RenderType type) {
        if (type.format() == DefaultVertexFormat.POSITION_COLOR_LIGHTMAP) return 1;
        return type.format() == DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP ? 2 : 0;
    }
}

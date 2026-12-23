package dev.openchannel.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.openchannel.OpenChannel;
import dev.openchannel.draft.DraftReach;
import dev.openchannel.draft.DraftSpot;
import dev.openchannel.signal.PathLossCache;
import dev.openchannel.signal.SignalModel;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

final class DraftHearing implements AutoCloseable {
    private static final ResourceLocation TEXTURE = OpenChannel.id("draft_hearing");
    private static final int GRAIN = 4;
    private static final int CLEAR = 0x1F8A48;
    private static final int WEAK = 0xD07A1C;
    private static final int FILL = 0x46;
    private static final int EDGE = 0xB0;
    private static final int STRIPE = 8;

    private record Wanted(DraftSpot spot, DraftGround.Around ground) {}

    private record Painted(DraftReach reach, int size, int[] pixels) {}

    @Nullable private Wanted shown;
    @Nullable private Wanted working;
    @Nullable private CompletableFuture<Painted> job;
    @Nullable private DynamicTexture texture;
    @Nullable private DraftReach reach;

    void follow(@Nullable DraftSpot spot, ResourceKey<Level> dimension, DraftGround ground, SignalModel signal,
                PathLossCache.Settings settings, double clearDb, int seaLevel) {
        finish();
        if (spot == null || job != null) return;
        double most = DraftReach.mostBlocks(spot, dimension, ground, signal, settings);
        if (most <= 0) {
            reach = null;
            shown = null;
            return;
        }
        DraftGround.Around around = ground.around(spot.x() + 0.5, spot.z() + 0.5, most, seaLevel);
        if (!around.complete() || shown != null && shown.spot() == spot && around.sameAs(shown.ground())) return;
        working = new Wanted(spot, around);
        job = CompletableFuture.supplyAsync(() -> paint(
                DraftReach.around(spot, most, dimension, around, signal, settings), clearDb), Util.backgroundExecutor());
    }

    private void finish() {
        if (job == null || !job.isDone()) return;
        CompletableFuture<Painted> done = job;
        job = null;
        shown = working;
        if (done.isCompletedExceptionally()) {
            reach = null;
            OpenChannel.LOGGER.warn("Open Channel could not work out where a tower is heard", done.exceptionNow());
            return;
        }
        Painted painted = done.join();
        NativeImage image = texture == null ? null : texture.getPixels();
        if (image == null || image.getWidth() != painted.size()) {
            texture = new DynamicTexture(painted.size(), painted.size(), false);
            Minecraft.getInstance().getTextureManager().register(TEXTURE, texture);
            image = texture.getPixels();
            if (image == null) return;
        }
        for (int i = 0; i < painted.pixels().length; i++) {
            image.setPixelRGBA(i % painted.size(), i / painted.size(), painted.pixels()[i]);
        }
        texture.upload();
        reach = painted.reach();
    }

    private static Painted paint(DraftReach reach, double clearDb) {
        int size = reach.across() * GRAIN;
        double step = reach.cell() / GRAIN;
        double left = reach.centreX() - reach.blocks() / 2 + step / 2, top = reach.centreZ() - reach.blocks() / 2 + step / 2;
        byte[] kind = new byte[size * size];
        for (int i = 0; i < kind.length; i++) {
            float spare = reach.at(left + i % size * step, top + i / size * step);
            kind[i] = (byte) (spare <= 0 ? 0 : spare < clearDb ? 1 : 2);
        }
        int[] pixels = new int[size * size];
        for (int y = 1; y < size - 1; y++) {
            for (int x = 1; x < size - 1; x++) {
                int at = y * size + x;
                if (kind[at] == 0) continue;
                boolean edge = kind[at - 1] < kind[at] || kind[at + 1] < kind[at] || kind[at - size] < kind[at]
                        || kind[at + size] < kind[at];
                boolean gap = !edge && (x + y) % STRIPE < STRIPE / 2
                        && reach.guessAt(left + x * step, top + y * step);
                if (gap) continue;
                int colour = kind[at] == 2 ? CLEAR : WEAK;
                pixels[at] = (edge ? EDGE : FILL) << 24 | (colour & 0xFF) << 16 | colour & 0xFF00 | colour >> 16 & 0xFF;
            }
        }
        return new Painted(reach, size, pixels);
    }

    @Nullable
    DraftReach of(DraftSpot spot) {
        return reach != null && reach.from().id().equals(spot.id()) ? reach : null;
    }

    void draw(GuiGraphics graphics, double centreX, double centreY, double blocksPerPixel) {
        if (reach == null || texture == null) return;
        int size = reach.across() * GRAIN;
        float scale = (float) (reach.blocks() / blocksPerPixel / size);
        graphics.pose().pushPose();
        graphics.pose().translate(centreX, centreY, 0);
        graphics.pose().scale(scale, scale, 1);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        graphics.blit(TEXTURE, -size / 2, -size / 2, 0, 0, size, size, size, size);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
        graphics.pose().popPose();
    }

    @Override
    public void close() {
        if (texture != null) Minecraft.getInstance().getTextureManager().release(TEXTURE);
        texture = null;
        reach = null;
        shown = null;
    }
}

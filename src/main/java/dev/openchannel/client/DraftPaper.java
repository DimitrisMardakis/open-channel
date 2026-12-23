package dev.openchannel.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.openchannel.OpenChannel;
import dev.openchannel.draft.GroundSheet;
import dev.openchannel.signal.TerrainMemory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class DraftPaper implements AutoCloseable {
    static final int PAPER = 0xF4EFE3;
    static final int BLANK = 0xE0D8C6;
    private static final int WATER = 0xDCE5E3;
    private static final int LINE = 0xA59D8E;
    private static final int INDEX_LINE = 0x4C4740;
    private static final int INDEX_EVERY = 5;
    private static final int MOST_PIXELS = 700_000;
    private static final int LABEL_EVERY = 96;
    private static final int LABEL_SEARCH = 60;
    private static final int LABEL_ROOM = 14;
    private static final int MARGIN = 3;
    private static final ResourceLocation TEXTURE = OpenChannel.id("draft_paper");

    record Label(double x, double z, int height) {}

    record View(double left, double top, int width, int height, double blocksPerPixel, double guiScale, int seaLevel,
                int revision) {}

    @Nullable private DynamicTexture texture;
    @Nullable private View drawn;
    private List<Label> labels = List.of();
    private int cell, firstX, firstZ, across, down;
    private float[] smooth = new float[0];
    private float[] raw = new float[0];

    List<Label> labels() {
        return labels;
    }

    static int scaleFor(double blocksPerPixel) {
        int scale = 0;
        while (scale < GroundSheet.COARSEST && GroundSheet.cellBlocks(scale) < blocksPerPixel * 2) scale++;
        return scale;
    }

    static int interval(double blocksPerPixel) {
        return blocksPerPixel <= 4 ? 4 : blocksPerPixel <= 16 ? 8 : 16;
    }

    void draw(GuiGraphics graphics, int x, int y, View view, DraftGround ground) {
        gather(view, ground, view.equals(drawn));
        if (!view.equals(drawn) || texture == null) {
            paint(view);
            drawn = view;
        }
        NativeImage image = texture.getPixels();
        if (image == null) return;
        graphics.blit(TEXTURE, x, y, view.width(), view.height(), 0, 0, image.getWidth(), image.getHeight(),
                image.getWidth(), image.getHeight());
    }

    private void gather(View view, DraftGround ground, boolean onlyAsk) {
        int scale = scaleFor(view.blocksPerPixel());
        int blocks = TerrainMemory.TILE_BLOCKS << scale;
        double right = view.left() + view.width() * view.blocksPerPixel();
        double bottom = view.top() + view.height() * view.blocksPerPixel();
        int fromX = (int) Math.floor(view.left() / blocks), toX = (int) Math.floor(right / blocks);
        int fromZ = (int) Math.floor(view.top() / blocks), toZ = (int) Math.floor(bottom / blocks);
        for (int x = fromX; x <= toX; x++) {
            for (int z = fromZ; z <= toZ; z++) ground.sheet(new GroundSheet.Key(scale, x, z));
        }
        if (onlyAsk) return;

        cell = GroundSheet.cellBlocks(scale);
        firstX = (int) Math.floor(view.left() / cell) - MARGIN;
        firstZ = (int) Math.floor(view.top() / cell) - MARGIN;
        across = (int) Math.ceil(right / cell) + MARGIN - firstX + 1;
        down = (int) Math.ceil(bottom / cell) + MARGIN - firstZ + 1;
        raw = new float[across * down];
        for (int i = 0; i < across; i++) {
            for (int j = 0; j < down; j++) {
                int x = (firstX + i) * cell, z = (firstZ + j) * cell;
                GroundSheet sheet = ground.sheet(GroundSheet.Key.at(scale, x, z));
                short height = sheet == null ? TerrainMemory.UNEXPLORED : sheet.at(x, z);
                raw[j * across + i] = height == TerrainMemory.UNEXPLORED ? Float.NaN : height;
            }
        }
        smooth = blurred(medians());
    }

    private float[] medians() {
        float[] out = new float[raw.length], near = new float[9];
        for (int j = 0; j < down; j++) {
            for (int i = 0; i < across; i++) {
                int at = j * across + i, found = 0;
                if (Float.isNaN(raw[at])) {
                    out[at] = Float.NaN;
                    continue;
                }
                for (int dj = Math.max(0, j - 1); dj <= Math.min(down - 1, j + 1); dj++) {
                    for (int di = Math.max(0, i - 1); di <= Math.min(across - 1, i + 1); di++) {
                        float height = raw[dj * across + di];
                        if (!Float.isNaN(height)) near[found++] = height;
                    }
                }
                Arrays.sort(near, 0, found);
                out[at] = near[found / 2];
            }
        }
        return out;
    }

    private float[] blurred(float[] in) {
        float[] out = new float[in.length];
        for (int j = 0; j < down; j++) {
            for (int i = 0; i < across; i++) {
                int at = j * across + i;
                if (Float.isNaN(in[at])) {
                    out[at] = Float.NaN;
                    continue;
                }
                float sum = 0, weights = 0;
                for (int dj = Math.max(0, j - 1); dj <= Math.min(down - 1, j + 1); dj++) {
                    for (int di = Math.max(0, i - 1); di <= Math.min(across - 1, i + 1); di++) {
                        float height = in[dj * across + di];
                        if (Float.isNaN(height)) continue;
                        float weight = (di == i ? 2 : 1) * (dj == j ? 2 : 1);
                        sum += height * weight;
                        weights += weight;
                    }
                }
                out[at] = sum / weights;
            }
        }
        return out;
    }

    private void paint(View view) {
        double scale = Math.max(1, Math.min(view.guiScale(),
                Math.sqrt((double) MOST_PIXELS / (view.width() * view.height()))));
        int width = (int) Math.round(view.width() * scale), height = (int) Math.round(view.height() * scale);
        NativeImage image = texture == null ? null : texture.getPixels();
        if (image == null || image.getWidth() != width || image.getHeight() != height) {
            texture = new DynamicTexture(width, height, false);
            Minecraft.getInstance().getTextureManager().register(TEXTURE, texture);
            image = texture.getPixels();
            if (image == null) return;
        }
        int interval = interval(view.blocksPerPixel());
        double cellsPerPixel = view.blocksPerPixel() / scale / cell;
        double startX = view.left() / cell - firstX - 0.5, startZ = view.top() / cell - firstZ - 0.5;
        double thin = 0.3 * scale, thick = 0.5 * scale;
        for (int py = 0; py < height; py++) {
            double v = startZ + (py + 0.5) * cellsPerPixel;
            int j = (int) v;
            double fz = v - j;
            for (int px = 0; px < width; px++) {
                double u = startX + (px + 0.5) * cellsPerPixel;
                int i = (int) u;
                double fx = u - i;
                int nearest = (fz < 0.5 ? j : j + 1) * across + (fx < 0.5 ? i : i + 1);
                float ground = raw[nearest];
                int colour = Float.isNaN(ground) ? BLANK : ground <= view.seaLevel() ? WATER : PAPER;
                int at = j * across + i;
                float a = smooth[at], b = smooth[at + 1], c = smooth[at + across], d = smooth[at + across + 1];
                if (!Float.isNaN(a + b + c + d)) {
                    double level = ((a + (b - a) * fx) * (1 - fz) + (c + (d - c) * fx) * fz - 0.5) / interval;
                    double slopeX = (b - a) * (1 - fz) + (d - c) * fz, slopeZ = (c - a) * (1 - fx) + (d - b) * fx;
                    double slope = Math.sqrt(slopeX * slopeX + slopeZ * slopeZ) * cellsPerPixel / interval;
                    if (slope > 1e-5) {
                        long line = Math.round(level);
                        double off = Math.abs(level - line) / slope;
                        boolean index = Math.floorMod(line, INDEX_EVERY) == 0;
                        double cover = Math.clamp((index ? thick : thin) + 0.5 - off, 0.0, 1.0);
                        if (!index) cover *= Math.clamp((1 / slope / scale - 1) / 2, 0.0, 1.0);
                        if (cover > 0) colour = mixed(colour, index ? INDEX_LINE : LINE, cover);
                    }
                }
                image.setPixelRGBA(px, py, 0xFF000000 | (colour & 0xFF) << 16 | colour & 0xFF00 | colour >> 16 & 0xFF);
            }
        }
        texture.upload();
        labels = labels(view, interval);
    }

    private static int mixed(int under, int over, double cover) {
        int out = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
            int low = under >> shift & 0xFF, high = over >> shift & 0xFF;
            out |= (int) Math.round(low + (high - low) * cover) << shift;
        }
        return out;
    }

    private List<Label> labels(View view, int interval) {
        List<Label> out = new ArrayList<>();
        double step = LABEL_EVERY * view.blocksPerPixel();
        double right = view.left() + view.width() * view.blocksPerPixel();
        double bottom = view.top() + view.height() * view.blocksPerPixel();
        for (double x = Math.ceil(view.left() / step) * step; x < right; x += step) {
            for (double z = Math.ceil(view.top() / step) * step; z < bottom; z += step) {
                Label label = label(x, z, view, interval);
                if (label != null) out.add(label);
            }
        }
        return out;
    }

    @Nullable
    private Label label(double x, double z, View view, int interval) {
        double every = interval * INDEX_EVERY;
        double before = Double.NaN;
        for (int step = 0; step < LABEL_SEARCH; step++) {
            double atX = x + step * view.blocksPerPixel();
            double level = (smoothAt(atX, z) - 0.5) / every;
            if (!Double.isNaN(level) && !Double.isNaN(before) && Math.floor(level) != Math.floor(before)
                    && Math.abs(level - before) * LABEL_ROOM < 1) {
                return new Label(atX, z, (int) Math.round(Math.max(Math.floor(level), Math.floor(before)) * every));
            }
            before = level;
        }
        return null;
    }

    private double smoothAt(double x, double z) {
        double u = x / cell - firstX - 0.5, v = z / cell - firstZ - 0.5;
        int i = (int) Math.floor(u), j = (int) Math.floor(v);
        if (i < 0 || j < 0 || i + 1 >= across || j + 1 >= down) return Double.NaN;
        double fx = u - i, fz = v - j;
        int at = j * across + i;
        return (smooth[at] * (1 - fx) + smooth[at + 1] * fx) * (1 - fz)
                + (smooth[at + across] * (1 - fx) + smooth[at + across + 1] * fx) * fz;
    }

    @Override
    public void close() {
        if (texture != null) Minecraft.getInstance().getTextureManager().release(TEXTURE);
        texture = null;
        drawn = null;
    }
}

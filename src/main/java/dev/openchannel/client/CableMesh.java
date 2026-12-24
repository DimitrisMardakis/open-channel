package dev.openchannel.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.AddSectionGeometryEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

final class CableMesh {
    private static final float STRIP = 2f / 16f;
    private static final float CAP = 8f / 16f;

    private record Corner(float x, float y, float z, float u, float v, BlockPos lit) {}

    private record Quad(Corner a, Corner b, Corner c, Corner d, float normalX, float normalY, float normalZ) {}

    record Piece(List<Quad> quads) {
        void glow(long section, VertexConsumer buffer, int color, UnaryOperator<Vec3> placed) {
            Vec3 origin = Vec3.atLowerCornerOf(SectionPos.of(section).origin());
            for (Quad quad : quads) {
                for (Corner corner : List.of(quad.a, quad.b, quad.c, quad.d)) {
                    Vec3 at = placed.apply(origin.add(corner.x, corner.y, corner.z));
                    buffer.addVertex((float) at.x, (float) at.y, (float) at.z).setColor(color);
                }
            }
        }

        void draw(AddSectionGeometryEvent.SectionRenderingContext context, TextureAtlasSprite sprite) {
            VertexConsumer buffer = context.getOrCreateChunkBuffer(RenderType.solid());
            BlockAndTintGetter region = context.getRegion();
            PoseStack.Pose pose = context.getPoseStack().last();
            for (Quad quad : quads) {
                int shade = Math.round(255 * region.getShade(quad.normalX, quad.normalY, quad.normalZ, true));
                int color = FastColor.ARGB32.color(255, shade, shade, shade);
                draw(buffer, pose, region, sprite, quad, quad.a, color);
                draw(buffer, pose, region, sprite, quad, quad.b, color);
                draw(buffer, pose, region, sprite, quad, quad.c, color);
                draw(buffer, pose, region, sprite, quad, quad.d, color);
            }
        }

        private static void draw(VertexConsumer buffer, PoseStack.Pose pose, BlockAndTintGetter region,
                                 TextureAtlasSprite sprite, Quad quad, Corner corner, int color) {
            buffer.addVertex(pose, corner.x, corner.y, corner.z)
                    .setColor(color)
                    .setUv(sprite.getU(corner.u), sprite.getV(corner.v))
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(LevelRenderer.getLightColor(region, corner.lit))
                    .setNormal(pose, quad.normalX, quad.normalY, quad.normalZ);
        }
    }

    private final Map<Long, List<Quad>> bySection = new HashMap<>();
    private final double half;

    private CableMesh(double half) {
        this.half = half;
    }

    static Map<Long, Piece> of(List<Vec3> path, double half) {
        CableMesh mesh = new CableMesh(half);
        mesh.lay(cut(path));
        Map<Long, Piece> pieces = new HashMap<>();
        mesh.bySection.forEach((section, quads) -> pieces.put(section, new Piece(List.copyOf(quads))));
        return pieces;
    }

    private record Joint(Vec3 at, double along) {}

    private static List<Joint> cut(List<Vec3> path) {
        List<Joint> joints = new ArrayList<>();
        joints.add(new Joint(path.getFirst(), 0));
        double along = 0;
        Vec3 from = path.getFirst();
        for (Vec3 to : path) {
            double length = from.distanceTo(to);
            if (length < 1.0e-3) continue;
            for (double next = Math.floor(along + 1.0e-3) + 1; next < along + length - 1.0e-3; next++) {
                joints.add(new Joint(from.lerp(to, (next - along) / length), next));
            }
            along += length;
            joints.add(new Joint(to, along));
            from = to;
        }
        return joints;
    }

    private void lay(List<Joint> joints) {
        int segments = joints.size() - 1;
        if (segments < 1) return;
        Vec3[] ways = new Vec3[segments];
        for (int i = 0; i < segments; i++) {
            ways[i] = joints.get(i + 1).at().subtract(joints.get(i).at()).normalize();
        }
        Vec3 side = ways[0].cross(Math.abs(ways[0].y) > 0.9 ? new Vec3(0, 0, 1) : new Vec3(0, 1, 0)).normalize();
        Vec3[] ring = ring(side, side.cross(ways[0]));
        Vec3[] near = at(joints.getFirst().at(), ring);
        cap(joints.getFirst().at(), near, ways[0].reverse());
        for (int i = 0; i < segments; i++) {
            Vec3 way = ways[i], center = joints.get(i + 1).at();
            Vec3[] far;
            Vec3[] turned = ring;
            if (i + 1 < segments) {
                far = mitre(center, ring, way, ways[i + 1]);
                turned = turn(ring, way, ways[i + 1]);
            } else {
                far = at(center, ring);
            }
            sleeve(joints.get(i), joints.get(i + 1), near, far, ring);
            near = far;
            ring = turned;
        }
        cap(joints.getLast().at(), near, ways[segments - 1]);
    }

    private Vec3[] ring(Vec3 side, Vec3 up) {
        Vec3 a = side.scale(half), b = up.scale(half);
        return new Vec3[]{a.add(b), b.subtract(a), a.add(b).reverse(), a.subtract(b)};
    }

    private static Vec3[] at(Vec3 center, Vec3[] ring) {
        Vec3[] out = new Vec3[ring.length];
        for (int i = 0; i < out.length; i++) out[i] = center.add(ring[i]);
        return out;
    }

    private static Vec3[] mitre(Vec3 center, Vec3[] ring, Vec3 way, Vec3 next) {
        Vec3 across = way.add(next);
        double straightness = across.dot(way);
        if (straightness < 0.2) return at(center, ring);
        Vec3[] out = new Vec3[ring.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = center.add(ring[i].subtract(way.scale(ring[i].dot(across) / straightness)));
        }
        return out;
    }

    private static Vec3[] turn(Vec3[] ring, Vec3 way, Vec3 next) {
        double straightness = 1 + way.dot(next);
        if (straightness < 0.05) return ring;
        Vec3 both = way.add(next);
        Vec3[] out = new Vec3[ring.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = ring[i].subtract(both.scale(ring[i].dot(next) / straightness));
        }
        return out;
    }

    private void sleeve(Joint from, Joint to, Vec3[] near, Vec3[] far, Vec3[] ring) {
        long section = sectionOf(from.at().lerp(to.at(), 0.5));
        BlockPos litFrom = BlockPos.containing(from.at()), litTo = BlockPos.containing(to.at());
        double block = Math.floor(from.along() + 1.0e-3);
        float v0 = (float) Mth.clamp(from.along() - block, 0, 1), v1 = (float) Mth.clamp(to.along() - block, 0, 1);
        for (int i = 0; i < ring.length; i++) {
            int next = (i + 1) % ring.length;
            float u0 = i * STRIP, u1 = u0 + STRIP;
            add(section, ring[i].add(ring[next]).normalize(),
                    corner(section, near[i], u0, v0, litFrom), corner(section, near[next], u1, v0, litFrom),
                    corner(section, far[next], u1, v1, litTo), corner(section, far[i], u0, v1, litTo));
        }
    }

    private void cap(Vec3 center, Vec3[] ring, Vec3 outward) {
        long section = sectionOf(center.subtract(outward.scale(1.0e-3)));
        BlockPos lit = BlockPos.containing(center);
        add(section, outward, corner(section, ring[0], CAP, 0, lit), corner(section, ring[1], CAP + STRIP, 0, lit),
                corner(section, ring[2], CAP + STRIP, STRIP, lit), corner(section, ring[3], CAP, STRIP, lit));
    }

    private static long sectionOf(Vec3 at) {
        return SectionPos.asLong(BlockPos.containing(at));
    }

    private static Corner corner(long section, Vec3 at, float u, float v, BlockPos lit) {
        return new Corner((float) (at.x - SectionPos.sectionToBlockCoord(SectionPos.x(section))),
                (float) (at.y - SectionPos.sectionToBlockCoord(SectionPos.y(section))),
                (float) (at.z - SectionPos.sectionToBlockCoord(SectionPos.z(section))), u, v, lit);
    }

    private void add(long section, Vec3 outward, Corner a, Corner b, Corner c, Corner d) {
        Vec3 first = new Vec3(c.x - a.x, c.y - a.y, c.z - a.z), second = new Vec3(d.x - b.x, d.y - b.y, d.z - b.z);
        boolean facingOut = first.cross(second).dot(outward) > 0;
        float x = (float) outward.x, y = (float) outward.y, z = (float) outward.z;
        bySection.computeIfAbsent(section, at -> new ArrayList<>())
                .add(facingOut ? new Quad(a, b, c, d, x, y, z) : new Quad(d, c, b, a, x, y, z));
    }
}

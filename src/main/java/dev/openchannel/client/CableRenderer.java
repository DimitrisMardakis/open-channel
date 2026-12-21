package dev.openchannel.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.openchannel.OpenChannel;
import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.cable.CablePath;
import dev.openchannel.rack.Port;
import dev.openchannel.rack.RackBays;
import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.RackModuleItem;
import dev.openchannel.rack.circuit.Wire;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

public final class CableRenderer {
    private static final double CLEARANCE = 0.5;
    private static final float RADIUS = 2.0f / 16.0f / 2.0f;
    private static final int SIDES = 8;
    private static final ResourceLocation TEXTURE = OpenChannel.id("textures/block/cable_black.png");
    private static final Map<Level, Map<PathKey, CachedPath>> PATHS = new WeakHashMap<>();
    private static final int PATH_CHECK_TICKS = 20;

    public record Endpoint(Vec3 position, Vec3 normal) {}
    private record PathKey(Endpoint start, Endpoint end) {}
    private static final class CachedPath {
        private final List<Vec3> points;
        private long checkedAt;

        private CachedPath(List<Vec3> points, long checkedAt) {
            this.points = points;
            this.checkedAt = checkedAt;
        }
    }

    private CableRenderer() {}

    @Nullable
    public static Endpoint rackAnchor(Level level, BlockPos pos, int bay) {
        return level.getBlockEntity(pos) instanceof RackBlockEntity rack ? rackAnchor(rack, bay) : null;
    }

    @Nullable
    public static Endpoint rackAnchor(RackBlockEntity rack, int bay) {
        return rackAnchorOnSide(rack, bay, rack.getBlockState().getValue(RackBlock.FACING));
    }

    @Nullable
    public static Endpoint rackAnchorOnSide(RackBlockEntity rack, int bay, Direction side) {
        int start = rack.moduleCovering(bay);
        if (start < 0) return null;
        ItemStack stack = rack.moduleAt(start);
        if (!(stack.getItem() instanceof RackModuleItem module)) return null;
        int lowest = RackBays.lowest(start, module.size());
        double y = (RackBays.COUNT - 1 - lowest) * 0.25 + module.size().bays() * 0.125;
        Vec3 center = Vec3.atCenterOf(rack.getBlockPos());
        return new Endpoint(new Vec3(center.x + side.getStepX() * CLEARANCE,
                rack.getBlockPos().getY() + y, center.z + side.getStepZ() * CLEARANCE),
                Vec3.atLowerCornerOf(side.getNormal()));
    }

    @Nullable
    public static Endpoint portAnchor(Level level, Wire.End end, boolean leaving) {
        if (!end.module() || !(level.getBlockEntity(end.node().rack()) instanceof RackBlockEntity rack)) return null;
        ItemStack stack = rack.moduleAt(end.node().bay());
        if (!(stack.getItem() instanceof RackModuleItem module)) return null;
        Port port = leaving ? module.behaviour().output(end.port()) : module.behaviour().input(end.port());
        if (port == null) return rackAnchor(rack, end.node().bay());
        Direction facing = rack.getBlockState().getValue(RackBlock.FACING);
        return new Endpoint(RackFace.portPoint(rack.getBlockPos(), facing, end.node().bay(), port, 0.02),
                Vec3.atLowerCornerOf(facing.getNormal()));
    }

    public static Endpoint baseAnchorFacing(Level level, BlockPos base, BlockPos toward) {
        return baseAnchorOnSide(base, baseSocketSide(level, base, toward));
    }

    public static Endpoint baseAnchor(BlockPos base, Vec3 toward) {
        double dx = toward.x - (base.getX() + 0.5);
        double dz = toward.z - (base.getZ() + 0.5);
        Direction side = Math.abs(dx) >= Math.abs(dz)
                ? (dx >= 0.0 ? Direction.EAST : Direction.WEST)
                : (dz >= 0.0 ? Direction.SOUTH : Direction.NORTH);
        return baseAnchorOnSide(base, side);
    }

    public static Endpoint baseAnchorOnSide(BlockPos base, Direction side) {
        return new Endpoint(new Vec3(base.getX() + 0.5 + side.getStepX() * CLEARANCE,
                base.getY() + 0.375, base.getZ() + 0.5 + side.getStepZ() * CLEARANCE),
                Vec3.atLowerCornerOf(side.getNormal()));
    }

    public static Direction baseSocketSide(Level level, BlockPos base, BlockPos rack) {
        Direction first = rack.getZ() < base.getZ() ? Direction.NORTH
                : rack.getZ() > base.getZ() ? Direction.SOUTH : Direction.NORTH;
        Direction second = first.getOpposite();
        if (!sideBlocked(level, base, first)) return first;
        if (!sideBlocked(level, base, second)) return second;
        Direction eastWest = rack.getX() < base.getX() ? Direction.WEST : Direction.EAST;
        if (!sideBlocked(level, base, eastWest)) return eastWest;
        Direction other = eastWest.getOpposite();
        if (!sideBlocked(level, base, other)) return other;
        return first;
    }

    private static boolean sideBlocked(Level level, BlockPos pos, Direction side) {
        BlockPos at = pos.relative(side);
        if (!level.isLoaded(at)) return false;
        return level.getBlockState(at).isSolidRender(level, at);
    }

    public static void render(PoseStack pose, MultiBufferSource buffers, Level level, BlockPos origin,
                              Endpoint start, Endpoint end) {
        List<Vec3> points = path(level, start, end);
        if (points.size() < 2) return;
        VertexConsumer buffer = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        PoseStack.Pose poseLast = pose.last();
        Vec3[] tangents = tangents(points);
        Vec3 normal = perpendicular(tangents[0]);
        Ring previous = null;
        double previousLength = 0.0;
        double length = 0.0;
        for (int i = 0; i < points.size(); i++) {
            Vec3 tangent = tangents[i];
            if (i > 0) {
                Quaternionf rotation = new Quaternionf().rotationTo(vector(tangents[i - 1]), vector(tangent));
                Vector3f carried = new Vector3f((float) normal.x, (float) normal.y, (float) normal.z).rotate(rotation);
                normal = new Vec3(carried.x, carried.y, carried.z);
                normal = normal.subtract(tangent.scale(normal.dot(tangent)));
                if (normal.lengthSqr() < 1.0e-6) normal = perpendicular(tangent);
                normal = normal.normalize();
            }
            Vec3 binormal = tangent.cross(normal).normalize();
            Vec3 point = points.get(i);
            if (i > 0) length += point.distanceTo(points.get(i - 1));
            Ring ring = new Ring(point, normal, binormal, level);
            if (previous != null) {
                emit(buffer, poseLast, origin, previous, ring, previousLength, length);
            }
            previous = ring;
            previousLength = length;
        }
    }

    private static List<Vec3> path(Level level, Endpoint start, Endpoint end) {
        PathKey key = new PathKey(start, end);
        long now = level.getGameTime();
        synchronized (PATHS) {
            Map<PathKey, CachedPath> paths = PATHS.computeIfAbsent(level, ignored -> new HashMap<>());
            CachedPath cached = paths.get(key);
            if (cached != null && now - cached.checkedAt < PATH_CHECK_TICKS) return cached.points;
            if (cached != null && CablePath.pathClear(level, cached.points, 0.12)) {
                cached.checkedAt = now;
                return cached.points;
            }
            List<Vec3> points = CablePath.build(level, start.position(), start.normal(),
                    end.position(), end.normal(), 0.12);
            paths.put(key, new CachedPath(points, now));
            return points;
        }
    }

    private static void emit(VertexConsumer buffer, PoseStack.Pose pose, BlockPos origin,
                             Ring previous, Ring current, double previousLength, double length) {
        for (int side = 0; side < SIDES; side++) {
            int next = side + 1;
            vertex(buffer, pose, origin, previous, side, previousLength, side);
            vertex(buffer, pose, origin, previous, next, previousLength, next);
            vertex(buffer, pose, origin, current, next, length, next);
            vertex(buffer, pose, origin, current, side, length, side);
        }
    }

    private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, BlockPos origin,
                               Ring ring, int index, double length, int side) {
        Vec3 point = ring.positions[index];
        Vec3 normal = ring.normals[index];
        int light = LevelRenderer.getLightColor(ring.level,
                BlockPos.containing(point.x, point.y, point.z));
        buffer.addVertex(pose, (float) (point.x - origin.getX()), (float) (point.y - origin.getY()),
                        (float) (point.z - origin.getZ()))
                .setColor(1f, 1f, 1f, 1f)
                .setUv(side / (float) SIDES, (float) length * 0.5f)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
    }

    private static Vec3[] tangents(List<Vec3> points) {
        Vec3[] tangents = new Vec3[points.size()];
        for (int i = 0; i < tangents.length; i++) {
            Vec3 tangent;
            if (i == 0) tangent = points.get(1).subtract(points.get(0));
            else if (i == tangents.length - 1) tangent = points.get(i).subtract(points.get(i - 1));
            else tangent = points.get(i + 1).subtract(points.get(i - 1));
            tangents[i] = tangent.lengthSqr() > 1.0e-8 ? tangent.normalize() : new Vec3(0.0, 1.0, 0.0);
        }
        return tangents;
    }

    private static Vec3 perpendicular(Vec3 tangent) {
        Vec3 reference = Math.abs(tangent.y) > 0.9 ? new Vec3(0.0, 0.0, 1.0) : new Vec3(0.0, 1.0, 0.0);
        Vec3 normal = tangent.cross(reference);
        if (normal.lengthSqr() < 1.0e-6) normal = tangent.cross(new Vec3(1.0, 0.0, 0.0));
        return normal.normalize();
    }

    private static Vector3f vector(Vec3 vector) {
        return new Vector3f((float) vector.x, (float) vector.y, (float) vector.z);
    }

    private record Ring(Vec3 center, Vec3[] positions, Vec3[] normals, Level level) {
        private Ring(Vec3 center, Vec3 normal, Vec3 binormal, Level level) {
            this(center, positions(center, normal, binormal), normals(normal, binormal), level);
        }

        private static Vec3[] positions(Vec3 center, Vec3 normal, Vec3 binormal) {
            Vec3[] positions = new Vec3[SIDES + 1];
            for (int side = 0; side <= SIDES; side++) {
                double angle = Math.PI * 2.0 * side / SIDES;
                positions[side] = center.add(normal.scale(Math.cos(angle) * RADIUS))
                        .add(binormal.scale(Math.sin(angle) * RADIUS));
            }
            return positions;
        }

        private static Vec3[] normals(Vec3 normal, Vec3 binormal) {
            Vec3[] normals = new Vec3[SIDES + 1];
            for (int side = 0; side <= SIDES; side++) {
                double angle = Math.PI * 2.0 * side / SIDES;
                normals[side] = normal.scale(Math.cos(angle)).add(binormal.scale(Math.sin(angle))).normalize();
            }
            return normals;
        }
    }
}

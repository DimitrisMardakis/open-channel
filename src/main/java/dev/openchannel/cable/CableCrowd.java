package dev.openchannel.cable;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class CableCrowd {
    public static final CableCrowd NONE = new CableCrowd(List.of());
    private static final double SAMPLE = 0.08;
    private static final double SPARE = 0.01;
    private static final double AT_AN_END = 0.4;
    private static final double APART = 0.01;
    private static final double CROSSING = 0.45;
    private static final double SHALLOW = 0.1;
    private static final int GRID = 4;

    private record Bit(Vec3 at, Vec3 way, double half) {}

    private final Long2ObjectMap<List<Bit>> bits = new Long2ObjectOpenHashMap<>();
    private final LongSet near = new LongOpenHashSet();
    private final List<Vec3> ends;

    public CableCrowd(List<Vec3> ends) {
        this.ends = ends;
    }

    public void add(List<Vec3> path, double half) {
        for (int i = 1; i < path.size(); i++) {
            Vec3 from = path.get(i - 1), to = path.get(i);
            Vec3 way = to.subtract(from).normalize();
            int samples = Math.max(1, Mth.ceil(from.distanceTo(to) / SAMPLE));
            for (int sample = i == 1 ? 0 : 1; sample <= samples; sample++) {
                Vec3 at = from.lerp(to, sample / (double) samples);
                int x = Mth.floor(at.x * GRID), y = Mth.floor(at.y * GRID), z = Mth.floor(at.z * GRID);
                List<Bit> here = bits.get(key(x, y, z));
                if (here == null) {
                    here = new ArrayList<>();
                    bits.put(key(x, y, z), here);
                    for (int dx = -1; dx <= 1; dx++) {
                        for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) near.add(key(x + dx, y + dy, z + dz));
                    }
                }
                here.add(new Bit(at, way, half));
            }
        }
    }

    public boolean isEmpty() {
        return bits.isEmpty();
    }

    private static long key(int x, int y, int z) {
        return BlockPos.asLong(x, y, z);
    }

    private boolean atAnEnd(Vec3 at) {
        for (Vec3 end : ends) if (at.distanceToSqr(end) < AT_AN_END * AT_AN_END) return true;
        return false;
    }

    public boolean touches(Vec3 at, double half) {
        int x = Mth.floor(at.x * GRID), y = Mth.floor(at.y * GRID), z = Mth.floor(at.z * GRID);
        if (!near.contains(key(x, y, z)) || atAnEnd(at)) return false;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    for (Bit bit : bits.getOrDefault(key(x + dx, y + dy, z + dz), List.of())) {
                        double least = half + bit.half + SPARE;
                        if (bit.at.distanceToSqr(at) < least * least) return true;
                    }
                }
            }
        }
        return false;
    }

    public boolean touches(Vec3 from, Vec3 to, double half) {
        if (bits.isEmpty()) return false;
        int samples = Math.max(1, Mth.ceil(from.distanceTo(to) / SAMPLE));
        for (int i = 0; i <= samples; i++) if (touches(from.lerp(to, i / (double) samples), half)) return true;
        return false;
    }

    public int touches(List<Vec3> path, double half) {
        int touching = 0;
        for (int i = 1; i < path.size(); i++) if (touches(path.get(i - 1), path.get(i), half)) touching++;
        return touching;
    }

    @Nullable
    Vec3 push(Vec3 at, Vec3 way, double half, boolean over) {
        int x = Mth.floor(at.x * GRID), y = Mth.floor(at.y * GRID), z = Mth.floor(at.z * GRID);
        if (!near.contains(key(x, y, z)) || atAnEnd(at)) return null;
        way = way.normalize();
        Vec3 push = null;
        double most = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    for (Bit bit : bits.getOrDefault(key(x + dx, y + dy, z + dz), List.of())) {
                        double least = half + bit.half + SPARE + APART;
                        if (bit.at.distanceToSqr(at) >= least * least) continue;
                        Vec3 by = push(at.subtract(bit.at), way, bit.way, least, over);
                        double much = by.lengthSqr();
                        if (much <= most) continue;
                        most = much;
                        push = by;
                    }
                }
            }
        }
        return push;
    }

    private static Vec3 push(Vec3 off, Vec3 way, Vec3 other, double least, boolean over) {
        Vec3 across = way.cross(other);
        if (across.length() > (over ? SHALLOW : CROSSING)) {
            across = across.normalize();
            if (across.y < 0) across = across.reverse();
            double already = off.dot(across);
            double needed = Math.sqrt(Math.max(0, least * least - off.subtract(across.scale(already)).lengthSqr()));
            boolean up = over && across.y > 0.3 || already > -0.25 * least;
            return across.scale(up ? Math.max(0, needed - already) : -Math.max(0, needed + already));
        }
        Vec3 aside = off.subtract(way.scale(off.dot(way)));
        if (over && aside.y < 0) aside = new Vec3(aside.x, 0, aside.z);
        double far = aside.length();
        if (far < 1.0e-3) {
            Vec3 side = new Vec3(way.z, 0, -way.x);
            return (side.lengthSqr() < 1.0e-3 ? new Vec3(1, 0, 0) : side.normalize()).scale(least);
        }
        return aside.scale((least - far) / far);
    }

    LongSet cells(CableSpace space, double half) {
        LongSet cells = new LongOpenHashSet();
        for (List<Bit> here : bits.values()) {
            for (Bit bit : here) {
                if (atAnEnd(bit.at)) continue;
                double reach = half + bit.half + SPARE - CableSpace.CELL / 2;
                for (int x = space.cellX(bit.at.x - reach); x <= space.cellX(bit.at.x + reach); x++) {
                    for (int y = space.cellY(bit.at.y - reach); y <= space.cellY(bit.at.y + reach); y++) {
                        for (int z = space.cellZ(bit.at.z - reach); z <= space.cellZ(bit.at.z + reach); z++) {
                            if (space.contains(x, y, z)) cells.add(key(x, y, z));
                        }
                    }
                }
            }
        }
        return cells;
    }

    static long cell(int x, int y, int z) {
        return key(x, y, z);
    }
}

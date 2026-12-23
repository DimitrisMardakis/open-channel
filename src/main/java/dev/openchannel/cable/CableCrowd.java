package dev.openchannel.cable;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public final class CableCrowd {
    public static final CableCrowd NONE = new CableCrowd(List.of());
    private static final double SAMPLE = 0.08;
    private static final double SPARE = 0.01;
    private static final double AT_AN_END = 0.4;
    private static final double STACK = 0.7;
    private static final int GRID = 4;

    private record Bit(Vec3 at, double half) {}

    private final Long2ObjectMap<List<Bit>> bits = new Long2ObjectOpenHashMap<>();
    private final List<Vec3> ends;

    public CableCrowd(List<Vec3> ends) {
        this.ends = ends;
    }

    public void add(List<Vec3> path, double half) {
        for (int i = 1; i < path.size(); i++) {
            Vec3 from = path.get(i - 1), to = path.get(i);
            int samples = Math.max(1, Mth.ceil(from.distanceTo(to) / SAMPLE));
            for (int sample = i == 1 ? 0 : 1; sample <= samples; sample++) {
                Vec3 at = from.lerp(to, sample / (double) samples);
                bits.computeIfAbsent(key(Mth.floor(at.x * GRID), Mth.floor(at.y * GRID), Mth.floor(at.z * GRID)),
                        cell -> new ArrayList<>()).add(new Bit(at, half));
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
        if (bits.isEmpty() || atAnEnd(at)) return false;
        int x = Mth.floor(at.x * GRID), y = Mth.floor(at.y * GRID), z = Mth.floor(at.z * GRID);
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

    double rise(Vec3 at, double half) {
        if (bits.isEmpty() || atAnEnd(at)) return 0;
        int x = Mth.floor(at.x * GRID), y = Mth.floor(at.y * GRID), z = Mth.floor(at.z * GRID);
        double rise = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= Mth.ceil(STACK * GRID); dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    for (Bit bit : bits.getOrDefault(key(x + dx, y + dy, z + dz), List.of())) {
                        double least = half + bit.half + SPARE, above = bit.at.y - at.y;
                        if (above > STACK || above < -least) continue;
                        if (Mth.square(bit.at.x - at.x) + Mth.square(bit.at.z - at.z) >= least * least) continue;
                        rise = Math.max(rise, above + least);
                    }
                }
            }
        }
        return rise;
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

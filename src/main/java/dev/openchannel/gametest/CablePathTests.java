package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.cable.CableSocket;
import dev.openchannel.cable.CableCrowd;
import dev.openchannel.cable.CablePath;
import dev.openchannel.cable.CableRoute;
import dev.openchannel.cable.CableSpace;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CablePathTests {
    private static final double[] HALVES = {1 / 16.0, 1.5 / 16.0, 2 / 16.0};
    private static final double HALF = HALVES[0];
    private static final double EDGE_ROOM = 0.7;

    private CablePathTests() {}

    private static final class Blockworks implements BlockGetter {
        private final Map<BlockPos, BlockState> blocks = new HashMap<>();
        private final int floor;

        private Blockworks(int floor) {
            this.floor = floor;
        }

        private Blockworks put(int x, int y, int z, Block block) {
            blocks.put(new BlockPos(x, y, z), block.defaultBlockState());
            return this;
        }

        @Override
        public BlockEntity getBlockEntity(BlockPos pos) {
            return null;
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            BlockState placed = blocks.get(pos);
            if (placed != null) return placed;
            return (pos.getY() < floor ? Blocks.STONE : Blocks.AIR).defaultBlockState();
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return getBlockState(pos).getFluidState();
        }

        @Override
        public int getHeight() {
            return 384;
        }

        @Override
        public int getMinBuildHeight() {
            return -64;
        }
    }

    private static CableSocket on(BlockPos block, Direction side) {
        return new CableSocket(Vec3.atCenterOf(block).relative(side, 0.5), side);
    }

    private static List<Vec3> path(BlockGetter level, CableSocket start, CableSocket end, double half) {
        return CablePath.build(CableSpace.around(level, start.at(), end.at()), start, end, half);
    }

    private static double length(List<Vec3> path) {
        double length = 0;
        for (int i = 1; i < path.size(); i++) length += path.get(i).distanceTo(path.get(i - 1));
        return length;
    }

    private static boolean staysOut(CableSpace space, List<Vec3> path, double half) {
        return stuck(space, path, half) == null;
    }

    private static Vec3 stuck(CableSpace space, List<Vec3> path, double half) {
        for (int i = 1; i < path.size(); i++) {
            Vec3 from = path.get(i - 1), to = path.get(i);
            int samples = Math.max(1, (int) Math.ceil(from.distanceTo(to) / 0.05));
            for (int sample = 0; sample <= samples; sample++) {
                Vec3 at = from.lerp(to, sample / (double) samples);
                if (at.distanceTo(path.getFirst()) < 0.2 || at.distanceTo(path.getLast()) < 0.2) continue;
                if (!space.clear(at, half)) return at;
            }
        }
        return null;
    }

    @GameTest(template = "empty")
    public static void aCableInTheOpenHangsInAParabolaBetweenItsAnchors(GameTestHelper helper) {
        BlockPos left = new BlockPos(0, 10, 0), right = new BlockPos(8, 10, 0);
        Blockworks level = new Blockworks(0).put(0, 10, 0, Blocks.STONE).put(8, 10, 0, Blocks.STONE);
        CableSocket start = on(left, Direction.EAST), end = on(right, Direction.WEST);
        List<Vec3> path = path(level, start, end, HALF);
        check(helper, path.getFirst().equals(start.at()) && path.getLast().equals(end.at()), "it ends at its anchors");
        double lowest = path.stream().mapToDouble(at -> at.y).min().orElseThrow();
        double span = end.at().x - start.at().x;
        check(helper, lowest < start.at().y && lowest >= start.at().y - CablePath.sag(span),
                "it sags, and no more than it may: " + lowest);
        List<Vec3> hanging = CablePath.hang(start, end, HALF);
        Vec3 a = hanging.get(1), b = hanging.get(hanging.size() - 2);
        double sag = CablePath.sag(b.x - a.x);
        for (Vec3 at : hanging.subList(1, hanging.size() - 1)) {
            double t = (at.x - a.x) / (b.x - a.x);
            check(helper, Math.abs(at.y - (a.y - 4 * sag * t * (1 - t))) < 1.0e-9, "every point is on the curve: " + at);
        }
        Vec3 leaving = path.get(1).subtract(path.getFirst()).normalize();
        check(helper, leaving.dot(Vec3.atLowerCornerOf(Direction.EAST.getNormal())) > 0.99, "it leaves straight out");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aCableThatWouldTouchTheGroundLiesOnItLoosely(GameTestHelper helper) {
        Blockworks level = new Blockworks(0).put(0, 0, 0, Blocks.STONE).put(12, 0, 5, Blocks.STONE);
        CableSocket start = on(new BlockPos(0, 0, 0), Direction.SOUTH), end = on(new BlockPos(12, 0, 5), Direction.NORTH);
        for (double half : HALVES) {
            CableSpace space = CableSpace.around(level, start.at(), end.at());
            List<Vec3> path = CablePath.build(space, start, end, half);
            check(helper, staysOut(space, path, half - 0.005), "it goes through nothing");
            double onFloor = 0;
            for (int i = 1; i < path.size(); i++) {
                Vec3 from = path.get(i - 1), to = path.get(i);
                if (Math.abs(from.y - half) < 0.02 && Math.abs(to.y - half) < 0.02) onFloor += from.distanceTo(to);
            }
            check(helper, onFloor > length(path) * 0.7, "most of it lies flat on the floor: " + onFloor + " of "
                    + length(path));
            check(helper, length(path) < 12 + 4 + 3, "by a short way: " + length(path));
            check(helper, longestStraight(path) < length(path) / 3, "never dead straight for long: " + longestStraight(path));
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aCableGoesOverAWallAndAlongUnevenGround(GameTestHelper helper) {
        Blockworks level = new Blockworks(0).put(0, 0, 0, Blocks.STONE).put(9, 0, 0, Blocks.STONE);
        for (int z = -12; z <= 12; z++) {
            for (int y = 0; y < 2; y++) level.put(5, y, z, Blocks.STONE);
            level.put(3, 0, z, Blocks.STONE_SLAB).put(7, 0, z, Blocks.WHITE_CARPET);
        }
        CableSocket start = on(new BlockPos(0, 0, 0), Direction.EAST), end = on(new BlockPos(9, 0, 0), Direction.WEST);
        CableSpace space = CableSpace.around(level, start.at(), end.at());
        for (double half : HALVES) {
            List<Vec3> path = CablePath.build(space, start, end, half);
            check(helper, staysOut(space, path, half * EDGE_ROOM), "it goes through nothing, half a width of " + half);
            double highest = path.stream().mapToDouble(at -> at.y).max().orElseThrow();
            check(helper, highest > 2 && highest < 2.3, "it lies on top of the wall: " + highest);
        }
        helper.succeed();
    }

    private static double longestStraight(List<Vec3> path) {
        double longest = 0;
        for (int from = 0; from < path.size() - 1; from++) {
            for (int to = from + 1; to < path.size(); to++) {
                Vec3 a = path.get(from), way = path.get(to).subtract(a).normalize();
                boolean straight = path.subList(from, to + 1).stream()
                        .allMatch(at -> at.subtract(a).cross(way).length() < 0.01);
                if (!straight) break;
                longest = Math.max(longest, path.get(to).distanceTo(a));
            }
        }
        return longest;
    }

    @GameTest(template = "empty")
    public static void aCableDoesNotClingToAWallItRunsBeside(GameTestHelper helper) {
        for (int shift = 0; shift < 12; shift++) {
            Blockworks level = new Blockworks(0).put(shift, 0, 0, Blocks.STONE).put(shift + 11, 0, 0, Blocks.STONE);
            for (int x = shift - 5; x <= shift + 16; x++) for (int y = 0; y < 3; y++) level.put(x, y, 1, Blocks.STONE);
            CableSocket start = on(new BlockPos(shift, 0, 0), Direction.EAST);
            CableSocket end = on(new BlockPos(shift + 11, 0, 0), Direction.WEST);
            for (double half : HALVES) {
                List<Vec3> path = path(level, start, end, half);
                double touching = 0;
                for (int i = 1; i < path.size(); i++) {
                    if (path.get(i).z > 1 - half - 0.02 && path.get(i - 1).z > 1 - half - 0.02) {
                        touching += path.get(i).distanceTo(path.get(i - 1));
                    }
                }
                check(helper, touching < length(path) * 0.1, "it touches the wall for " + touching);
                check(helper, path.stream().allMatch(at -> at.y < 1), "and never climbs it");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void noTwoCablesLieTheSameWay(GameTestHelper helper) {
        List<List<Vec3>> shapes = new ArrayList<>();
        int looped = 0;
        for (int shift = 0; shift < 40; shift++) {
            Blockworks level = new Blockworks(0).put(shift, 0, 0, Blocks.STONE).put(shift + 9, 0, 3, Blocks.STONE);
            List<Vec3> path = path(level, on(new BlockPos(shift, 0, 0), Direction.SOUTH),
                    on(new BlockPos(shift + 9, 0, 3), Direction.NORTH), HALF);
            Vec3 back = new Vec3(-shift, 0, 0);
            List<Vec3> shape = path.stream().map(at -> at.add(back)).toList();
            check(helper, !shapes.contains(shape), "this one lies like another one");
            check(helper, longestStraight(path) < length(path) / 2, "one is dead straight: " + longestStraight(path));
            shapes.add(shape);
            if (shape.stream().anyMatch(at -> at.y > HALF * 2.9 && at.x > 2 && at.x < 8)) looped++;
        }
        check(helper, looped > 0 && looped < 40, "some have a loop of slack, not all: " + looped);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aCableStaysOutOfBlocksWhateverStandsInTheWay(GameTestHelper helper) {
        Random random = new Random(7);
        Block[] clutter = {Blocks.STONE, Blocks.STONE, Blocks.STONE_SLAB, Blocks.OAK_STAIRS, Blocks.WHITE_CARPET,
                Blocks.OAK_FENCE, Blocks.SHORT_GRASS};
        int tried = 0;
        for (int round = 0; round < 60; round++) {
            Blockworks level = new Blockworks(0);
            for (int i = 0; i < 50; i++) {
                level.put(random.nextInt(-2, 15), random.nextInt(0, 4), random.nextInt(-5, 6),
                        clutter[random.nextInt(clutter.length)]);
            }
            BlockPos from = new BlockPos(0, random.nextInt(0, 3), 0), to = new BlockPos(12, random.nextInt(0, 3), 2);
            Direction out = Direction.from2DDataValue(random.nextInt(4)), in = Direction.from2DDataValue(random.nextInt(4));
            level.put(from.getX(), from.getY(), from.getZ(), Blocks.STONE);
            level.put(to.getX(), to.getY(), to.getZ(), Blocks.STONE);
            level.blocks.remove(from.relative(out));
            level.blocks.remove(to.relative(in));
            CableSocket start = on(from, out), end = on(to, in);
            CableSpace space = CableSpace.around(level, start.at(), end.at());
            double half = HALVES[round % HALVES.length];
            if (!CablePath.hangsFree(space, CablePath.hang(start, end, half), half)
                    && CablePath.hug(space, start, end, half) == null) continue;
            tried++;
            List<Vec3> path = CablePath.build(space, start, end, half);
            check(helper, staysOut(space, path, 0.01), "the middle of the cable is never in a block, round " + round);
            check(helper, path.equals(CablePath.build(space, start, end, half)), "and the same place gives the same way");
        }
        check(helper, tried > 40, "most rounds had a way through: " + tried);
        helper.succeed();
    }

    private static double closest(List<Vec3> a, List<Vec3> b, double nearEnds) {
        double closest = Double.MAX_VALUE;
        List<Vec3> dense = dense(b);
        for (Vec3 at : dense(a)) {
            if (at.distanceTo(a.getFirst()) < nearEnds || at.distanceTo(a.getLast()) < nearEnds) continue;
            for (Vec3 other : dense) closest = Math.min(closest, at.distanceTo(other));
        }
        return closest;
    }

    private static List<Vec3> dense(List<Vec3> path) {
        List<Vec3> out = new ArrayList<>();
        for (int i = 1; i < path.size(); i++) {
            int samples = Math.max(1, (int) Math.ceil(path.get(i).distanceTo(path.get(i - 1)) / 0.04));
            for (int s = 0; s < samples; s++) out.add(path.get(i - 1).lerp(path.get(i), s / (double) samples));
        }
        return out;
    }

    private static List<List<Vec3>> together(Blockworks level, double half, List<CableRoute> routes) {
        List<List<Vec3>> paths = new ArrayList<>();
        for (CableRoute route : routes) {
            CableCrowd crowd = new CableCrowd(route.stops());
            for (List<Vec3> path : paths) crowd.add(path, half);
            paths.add(CablePath.build(CableSpace.around(level, route.stops()), route, half, crowd));
        }
        return paths;
    }

    private static CableSocket low(BlockPos block, Direction side, double up) {
        return new CableSocket(Vec3.atCenterOf(block).relative(side, 0.5).add(0, up, 0), side);
    }

    @GameTest(template = "empty")
    public static void cablesOverTheSameWallLieBesideEachOther(GameTestHelper helper) {
        Blockworks level = new Blockworks(0).put(0, 0, 0, Blocks.STONE).put(9, 0, 1, Blocks.STONE);
        for (int z = -12; z <= 12; z++) for (int y = 0; y < 2; y++) level.put(5, y, z, Blocks.STONE);
        for (double half : HALVES) {
            List<CableRoute> routes = new ArrayList<>();
            for (double up = 0.35; up > -0.35; up -= Math.max(0.22, half * 2 + 0.04)) {
                routes.add(CableRoute.direct(low(new BlockPos(0, 0, 0), Direction.EAST, up),
                        low(new BlockPos(9, 0, 1), Direction.WEST, up)));
            }
            List<List<Vec3>> paths = together(level, half, routes);
            for (int a = 0; a < paths.size(); a++) {
                check(helper, staysOut(CableSpace.around(level, routes.get(a).stops()), paths.get(a), half * EDGE_ROOM),
                        "cable " + a + " goes through nothing, half a width of " + half + ", stuck at "
                                + stuck(CableSpace.around(level, routes.get(a).stops()), paths.get(a), half * EDGE_ROOM));
                for (int b = 0; b < a; b++) {
                    double apart = closest(paths.get(a), paths.get(b), 0.6);
                    check(helper, apart > half * 1.7, "cables " + a + " and " + b + " of half " + half + " are "
                            + apart + " apart");
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aCableCrossingAnotherOnTheGroundGoesOverIt(GameTestHelper helper) {
        for (int shift = 0; shift < 10; shift++) {
            Blockworks level = new Blockworks(0).put(shift, 0, 0, Blocks.STONE).put(shift + 8, 0, 8, Blocks.STONE)
                    .put(shift + 8, 0, 0, Blocks.STONE).put(shift, 0, 8, Blocks.STONE);
            for (double half : HALVES) {
                List<List<Vec3>> paths = together(level, half, List.of(
                        CableRoute.direct(on(new BlockPos(shift, 0, 0), Direction.SOUTH),
                                on(new BlockPos(shift + 8, 0, 8), Direction.NORTH)),
                        CableRoute.direct(on(new BlockPos(shift + 8, 0, 0), Direction.SOUTH),
                                on(new BlockPos(shift, 0, 8), Direction.NORTH))));
                double apart = closest(paths.get(1), paths.get(0), 0.6);
                check(helper, apart > half * 1.7, "they are " + apart + " apart, half a width of " + half);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aCablePassesThroughEveryHoldOnItsWay(GameTestHelper helper) {
        Blockworks level = new Blockworks(0).put(0, 0, 0, Blocks.STONE).put(4, 0, 0, Blocks.STONE);
        for (int x = -1; x <= 5; x++) for (int z = -2; z <= 2; z++) level.put(x, 4, z, Blocks.STONE);
        List<Vec3> holds = List.of(new Vec3(1.5, 3.65, 0.5), new Vec3(3.5, 3.65, 0.5));
        CableRoute route = new CableRoute(on(new BlockPos(0, 0, 0), Direction.EAST), holds,
                on(new BlockPos(4, 0, 0), Direction.WEST));
        CableSpace space = CableSpace.around(level, route.stops());
        List<Vec3> path = CablePath.build(space, route, HALF, CableCrowd.NONE);
        for (Vec3 hold : holds) {
            double off = dense(path).stream().mapToDouble(at -> at.distanceTo(hold)).min().orElseThrow();
            check(helper, off < HALF, "it runs through the hold at " + hold + ", off by " + off);
        }
        check(helper, staysOut(space, path, HALF - 0.005), "and through nothing else");
        check(helper, path.stream().noneMatch(at -> at.y < HALF * 2), "without touching the ground");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void anAnchorWithNoWayOutStillGetsACable(GameTestHelper helper) {
        Blockworks level = new Blockworks(0).put(0, 0, 0, Blocks.STONE).put(1, 0, 0, Blocks.STONE)
                .put(6, 0, 0, Blocks.STONE);
        List<Vec3> path = path(level, on(new BlockPos(0, 0, 0), Direction.EAST), on(new BlockPos(6, 0, 0), Direction.WEST),
                HALF);
        check(helper, path.size() > 2, "it hangs through what is in the way");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aChangedBlockIsNoticedAndAnUntouchedPlaceIsNot(GameTestHelper helper) {
        Blockworks level = new Blockworks(0);
        Vec3 a = new Vec3(0, 1, 0), b = new Vec3(5, 1, 5);
        long before = CableSpace.around(level, a, b).fingerprint();
        check(helper, before == CableSpace.around(level, a, b).fingerprint(), "nothing changed");
        level.put(2, 0, 2, Blocks.SHORT_GRASS);
        check(helper, before == CableSpace.around(level, a, b).fingerprint(), "grass is no obstacle");
        level.put(2, 0, 2, Blocks.STONE);
        check(helper, before != CableSpace.around(level, a, b).fingerprint(), "stone is");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theLongestCoaxFindsItsWayQuickly(GameTestHelper helper) {
        Blockworks level = new Blockworks(0).put(0, 0, 0, Blocks.STONE).put(16, 0, 16, Blocks.STONE);
        for (int z = -4; z <= 18; z++) if (z != 18) level.put(8, 0, z, Blocks.STONE).put(8, 1, z, Blocks.STONE);
        CableSocket start = on(new BlockPos(0, 0, 0), Direction.WEST), end = on(new BlockPos(16, 0, 16), Direction.EAST);
        Bench.Load load = new Bench.Load();
        long nanos = 0;
        int rounds = 12;
        for (int i = 0; i < rounds; i++) {
            load.sample(i >= rounds / 2);
            long before = System.nanoTime();
            CablePath.build(CableSpace.around(level, start.at(), end.at()), start, end, HALF);
            if (i >= rounds / 2) nanos += System.nanoTime() - before;
        }
        double ms = nanos / 1.0e6 / (rounds - rounds / 2);
        OpenChannel.LOGGER.info("Longest coax path: {} ms, machine load {}", ms, load);
        check(helper, ms < load.allowance(250), "a cable is worked out once, off the main thread, in " + ms + " ms");
        helper.succeed();
    }
}

package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaBaseBlock;
import dev.openchannel.block.BaseStyle;
import dev.openchannel.block.StrapSide;
import dev.openchannel.block.SurgeProtectionBlock;
import dev.openchannel.block.SurgeStyle;
import dev.openchannel.cable.CableSocket;
import dev.openchannel.cable.AnchorRows;
import dev.openchannel.cable.CableAim;
import dev.openchannel.cable.CableCrowd;
import dev.openchannel.cable.CablePath;
import dev.openchannel.cable.CableDrum;
import dev.openchannel.cable.CableRoute;
import dev.openchannel.cable.CableSpace;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.Wire;
import dev.openchannel.registry.ModBlocks;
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
import net.minecraft.world.phys.AABB;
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
    private static final double[] HALVES = {0.75 / 16.0, 1 / 16.0, 1.5 / 16.0, 2 / 16.0};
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
            check(helper, onFloor > length(path) * 0.6, "most of it lies flat on the floor: " + onFloor + " of "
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
                    && !CablePath.findsAWay(space, start, end, half)) continue;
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
            CableCrowd crowd = new CableCrowd(route.ends());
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

    private static CableDrum drum(double x, double y, double z, double half) {
        return new CableDrum(new Vec3(x, y, z), new Vec3(0, 0, 1), new Vec3(0, -1, 0), AnchorRows.DRUM / 32 + half);
    }

    private static double fromAxis(Vec3 at, CableDrum drum) {
        return Math.hypot(at.x - drum.axis().x, at.y - drum.axis().y);
    }

    private static List<Vec3> over(CableDrum drum, Vec3 from, Vec3 to, double half) {
        CableRoute route = new CableRoute(new CableSocket(from, Direction.UP), List.of(drum), new CableSocket(to, Direction.UP));
        return CablePath.build(CableSpace.around(new Blockworks(-60), route.stops()), route, half, CableCrowd.NONE);
    }

    private static double sharpest(List<Vec3> cable, CableDrum drum) {
        double sharpest = 0;
        List<Vec3> path = new ArrayList<>();
        for (Vec3 at : cable) if (path.isEmpty() || at.distanceTo(path.getLast()) > 1.0e-3) path.add(at);
        for (int i = 1; i + 1 < path.size(); i++) {
            if (path.get(i).distanceTo(drum.axis()) > 1.5) continue;
            Vec3 in = path.get(i).subtract(path.get(i - 1)).normalize(), on = path.get(i + 1).subtract(path.get(i)).normalize();
            sharpest = Math.max(sharpest, Math.toDegrees(Math.acos(Math.min(1, in.dot(on)))));
        }
        return sharpest;
    }

    @GameTest(template = "empty")
    public static void aCableGoesOverEveryDrumOnItsWay(GameTestHelper helper) {
        Blockworks level = new Blockworks(0).put(0, 0, 0, Blocks.STONE).put(6, 0, 0, Blocks.STONE);
        for (int x = -1; x <= 7; x++) for (int z = -2; z <= 2; z++) level.put(x, 4, z, Blocks.STONE);
        for (double half : HALVES) {
            double high = 4 - AnchorRows.DRUM_HEIGHT / 16;
            List<CableDrum> drums = List.of(drum(1.5, high, 0.5, half), drum(4.5, high, 0.5, half));
            CableRoute route = new CableRoute(on(new BlockPos(0, 0, 0), Direction.EAST), drums,
                    on(new BlockPos(6, 0, 0), Direction.WEST));
            CableSpace space = CableSpace.around(level, route.stops());
            List<Vec3> path = CablePath.build(space, route, half, CableCrowd.NONE);
            for (CableDrum drum : drums) {
                Vec3 closest = dense(path).stream().min(java.util.Comparator.comparingDouble(at -> fromAxis(at, drum))).orElseThrow();
                double off = fromAxis(closest, drum) - drum.radius();
                check(helper, off > -0.02 && off < 0.02, "it lies on the drum, half " + half + ", off by " + off);
                check(helper, closest.y > drum.axis().y, "on top of it, under the ceiling: " + closest);
                check(helper, sharpest(path, drum) < 25, "without a kink: " + sharpest(path, drum));
            }
            check(helper, staysOut(space, path, half * EDGE_ROOM), "and goes through nothing, half " + half + ": "
                    + stuck(space, path, half * EDGE_ROOM));
        }
        helper.succeed();
    }

    private static double wideAt(List<Vec3> path, CableDrum drum, double below) {
        double top = path.stream().mapToDouble(at -> at.y).max().orElseThrow();
        var there = dense(path).stream().filter(at -> at.y > top - below).mapToDouble(at -> at.x).summaryStatistics();
        return there.getMax() - there.getMin();
    }

    @GameTest(template = "empty")
    public static void theArcFollowsWhereTheCableComesFrom(GameTestHelper helper) {
        for (double half : HALVES) {
            CableDrum drum = drum(0, 0, 0, half);
            List<Vec3> steep = over(drum, new Vec3(-0.6, -5, 0), new Vec3(0.6, -5, 0), half);
            List<Vec3> flat = over(drum, new Vec3(-5, -2, 0), new Vec3(5, -2, 0), half);
            double narrow = wideAt(steep, drum, 0.15), wide = wideAt(flat, drum, 0.15);
            check(helper, narrow < drum.radius() * 2.4 && wide > narrow * 2,
                    "a steep cable hugs the drum and a flat one arches wide: " + narrow + ", " + wide);
            for (int angle = 0; angle < 360; angle += 15) {
                for (int apart = 30; apart <= 330; apart += 15) {
                    for (double lean : new double[]{-2, 0, 3}) {
                        Vec3 from = new Vec3(4 * Math.cos(Math.toRadians(angle)), 4 * Math.sin(Math.toRadians(angle)), lean);
                        double other = Math.toRadians(angle + apart);
                        Vec3 to = new Vec3(4 * Math.cos(other), 4 * Math.sin(other), -lean / 2);
                        List<Vec3> path = over(drum, from, to, half);
                        double closest = dense(path).stream().filter(at -> Math.abs(at.z) < 0.4)
                                .mapToDouble(at -> fromAxis(at, drum)).min().orElseThrow();
                        check(helper, closest > drum.radius() - 0.03 && closest < drum.radius() + 0.03, "from " + angle + " to "
                                + (angle + apart) + " degrees, leaning " + lean + ": " + (closest - drum.radius()) + " off the drum");
                        check(helper, sharpest(path, drum) < 40, "no kink from " + angle + " to " + (angle + apart)
                                + " degrees, leaning " + lean + ": " + sharpest(path, drum));
                    }
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void cablesKeepApartAsTheyLeaveTheBar(GameTestHelper helper) {
        BlockPos anchor = new BlockPos(0, 0, 0);
        for (Direction facing : List.of(Direction.UP, Direction.DOWN)) {
            for (int count = 2; count <= 8; count++) {
                for (int far : new int[]{-4, 3}) {
                    List<Wire> wires = new ArrayList<>();
                    for (int i = 0; i < count; i++) {
                        wires.add(Wire.of(Wire.End.of(new ModuleNode.Id(new BlockPos(far, 0, i - 5), 0), 0),
                                Wire.End.of(new ModuleNode.Id(new BlockPos(3, 0, i + 3), 0), 0)).over(List.of(anchor)));
                    }
                    var spots = AnchorRows.spots(anchor, Direction.Axis.Z, wires);
                    List<List<Vec3>> laid = new ArrayList<>();
                    for (Wire wire : wires) {
                        double low = facing == Direction.UP ? 0.7 : -0.8;
                        Vec3 from = Vec3.atBottomCenterOf(wire.from().at()).add(0, low, 0);
                        Vec3 to = Vec3.atBottomCenterOf(wire.to().at()).add(0, low + 0.4, 0);
                        CableRoute route = new CableRoute(
                                new CableSocket(from, from.x < 0 ? Direction.EAST : Direction.WEST),
                                List.of(AnchorRows.drum(anchor, facing, Direction.Axis.Z, spots.get(wire))),
                                new CableSocket(to, Direction.WEST));
                        CableCrowd crowd = new CableCrowd(route.ends());
                        for (List<Vec3> other : laid) crowd.add(other, HALF);
                        laid.add(CablePath.build(CableSpace.around(new Blockworks(facing == Direction.UP ? 0 : -9),
                                route.stops()), route, HALF, crowd));
                    }
                    double least = Double.MAX_VALUE;
                    for (int a = 0; a < count; a++) {
                        for (int b = 0; b < a; b++) least = Math.min(least, closest(laid.get(a), laid.get(b), 0));
                    }
                    check(helper, least > HALF * 2 * 0.97, count + " cables from " + far + " on the " + facing
                            + " side are " + least + " apart");
                }
            }
        }
        helper.succeed();
    }

    private static double tightest(List<Vec3> path) {
        double tightest = Double.MAX_VALUE;
        for (int i = 1; i + 1 < path.size(); i++) {
            Vec3 a = path.get(i - 1), b = path.get(i), c = path.get(i + 1);
            double twice = b.subtract(a).cross(c.subtract(a)).length();
            if (twice > 1.0e-9) {
                tightest = Math.min(tightest, a.distanceTo(b) * b.distanceTo(c) * c.distanceTo(a) / (2 * twice));
            }
        }
        return tightest;
    }

    @GameTest(template = "empty")
    public static void aThickCableBendsInAWideCurve(GameTestHelper helper) {
        Blockworks besides = new Blockworks(0).put(0, 0, 0, Blocks.STONE).put(0, 1, 0, Blocks.STONE).put(3, 0, 1, Blocks.STONE);
        Blockworks behind = new Blockworks(0).put(0, 0, 0, Blocks.STONE).put(0, 1, 0, Blocks.STONE).put(-2, 0, 4, Blocks.STONE);
        Blockworks open = new Blockworks(0).put(0, 0, 0, Blocks.STONE).put(11, 0, 3, Blocks.STONE);
        for (double half : HALVES) {
            double wanted = half * 8 * 0.65;
            double one = tightest(path(besides, new CableSocket(new Vec3(1, 0.2, 0.5), Direction.EAST),
                    new CableSocket(new Vec3(3.5, 0.375, 2), Direction.SOUTH), half));
            double two = tightest(path(behind, new CableSocket(new Vec3(1, 0.8, 0.5), Direction.EAST),
                    new CableSocket(new Vec3(-1.5, 0.375, 4), Direction.NORTH), half));
            double hanging = tightest(path(new Blockworks(-20), new CableSocket(new Vec3(1, 0.8, 0.5), Direction.SOUTH),
                    new CableSocket(new Vec3(8, 1.8, 0.5), Direction.SOUTH), half));
            check(helper, one > wanted, "to a socket on the far side, half " + half + ": " + one);
            check(helper, two > wanted, "back past the rack, half " + half + ": " + two);
            check(helper, hanging > wanted, "through the air, half " + half + ": " + hanging);
        }
        double stiff = tightest(path(open, on(new BlockPos(0, 0, 0), Direction.EAST), on(new BlockPos(11, 0, 3), Direction.WEST),
                HALVES[3]));
        check(helper, stiff > HALVES[3] * 8 * 0.65, "hardline over open ground: " + stiff);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theCableLookedAtIsTheOneThatIsFound(GameTestHelper helper) {
        List<Vec3> path = List.of(new Vec3(0, 0, 5), new Vec3(4, 0, 5), new Vec3(4, 3, 5));
        Vec3 eye = new Vec3(2, 1, 0), ahead = new Vec3(2, 0, 5).subtract(eye).normalize();
        double at = CableAim.at(path, HALF, eye, ahead, 8);
        check(helper, at > 4.9 && at < Math.sqrt(26), "it is hit on its near side: " + at);
        check(helper, CableAim.at(path, HALF, eye, ahead, 4) == CableAim.MISSED, "a block in front of it wins");
        check(helper, CableAim.at(path, HALF, eye, ahead.reverse(), 8) == CableAim.MISSED, "not behind your back");
        check(helper, CableAim.at(path, HALF, eye, new Vec3(0, 0, 1), 8) == CableAim.MISSED, "nor when you look past it");
        double upright = CableAim.at(path, HALF, eye, new Vec3(4, 2, 5).subtract(eye).normalize(), 8);
        check(helper, upright > 5, "the part that goes up counts too: " + upright);
        check(helper, CableAim.at(path, HALF, eye, new Vec3(4, 3.2, 5).subtract(eye).normalize(), 8) == CableAim.MISSED,
                "but it ends where it ends");
        helper.succeed();
    }

    private static CableDrum floorDrum(double place, double half) {
        return AnchorRows.drum(new BlockPos(0, 0, 0), Direction.UP, Direction.Axis.Z, new AnchorRows.Spot(place, half));
    }

    @GameTest(template = "empty")
    public static void cablesOnTheFloorRunUnderTheBar(GameTestHelper helper) {
        Blockworks level = new Blockworks(0);
        double bar = AnchorRows.DRUM_HEIGHT / 16 - AnchorRows.DRUM / 32;
        for (double half : HALVES) {
            for (int from = -4; from <= 4; from += 2) {
                for (int to = -4; to <= 4; to += 2) {
                    CableDrum drum = floorDrum((from + to) / 40.0, half);
                    String which = "half " + half + ", from " + from + " to " + to;
                    CableRoute route = new CableRoute(new CableSocket(new Vec3(-4.5, 0.4, from + 0.5), Direction.EAST),
                            List.of(drum), new CableSocket(new Vec3(5.5, 0.4, to + 0.5), Direction.WEST));
                    CableSpace space = CableSpace.around(level, route.stops());
                    List<Vec3> path = CablePath.build(space, route, half, CableCrowd.NONE);
                    check(helper, dense(path).stream().filter(at -> fromAxis(at, drum) < 1).allMatch(at -> at.y < half * 2 + 0.03),
                            "it lies on the floor under the bar, " + which);
                    check(helper, sharpest(path, drum) < 60, "without a kink, " + which + ": " + sharpest(path, drum));
                    check(helper, staysOut(space, path, half * EDGE_ROOM), "and not in the floor, " + which);
                }
            }
            CableDrum drum = floorDrum(0, half);
            for (Vec3 to : List.of(new Vec3(3.5, 6, 0.5), new Vec3(0.9, 6, 0.5), new Vec3(3.5, 7, 2.5))) {
                CableRoute route = new CableRoute(new CableSocket(new Vec3(-2.5, 5, 0.5), Direction.EAST), List.of(drum),
                        new CableSocket(to, Direction.WEST));
                List<Vec3> path = CablePath.build(CableSpace.around(level, route.stops()), route, half, CableCrowd.NONE);
                double closest = dense(path).stream().mapToDouble(at -> fromAxis(at, drum)).min().orElseThrow();
                Vec3 lowest = path.stream().min(java.util.Comparator.comparingDouble(at -> at.y)).orElseThrow();
                check(helper, Math.abs(closest - drum.radius()) < 0.03 && lowest.y < bar && lowest.y > half,
                        "the bar holds a cable that goes up, to " + to + ": " + closest + ", lowest " + lowest);
                check(helper, sharpest(path, drum) < 40, "without a kink, to " + to + ": " + sharpest(path, drum));
            }
        }
        helper.succeed();
    }

    private static double sideways(List<Vec3> path, double x) {
        return dense(path).stream().min(java.util.Comparator.comparingDouble(at -> Math.abs(at.x - x))).orElseThrow().z;
    }

    @GameTest(template = "empty")
    public static void aCableBendsSidewaysToWhereItGoes(GameTestHelper helper) {
        CableDrum drum = drum(0, 0, 0, HALF);
        List<Vec3> straight = over(drum, new Vec3(-5, -2, 0), new Vec3(5, -2, 0), HALF);
        check(helper, straight.stream().allMatch(at -> Math.abs(at.z) < 1.0e-6), "straight on stays straight");
        List<Vec3> round = over(drum, new Vec3(-5, -2, 3), new Vec3(5, -2, 3), HALF);
        check(helper, Math.abs(sideways(round, 0)) < 0.02, "it keeps its place on the drum: " + sideways(round, 0));
        check(helper, sideways(round, -0.5) > 0.03 && sideways(round, 0.5) > 0.03 && sideways(round, 2) > 0.8,
                "and curves the same way on both sides: " + sideways(round, 0.5) + ", " + sideways(round, 2));
        List<Vec3> one = over(drum, new Vec3(-5, -2, 0), new Vec3(5, -2, 4), HALF);
        check(helper, Math.abs(sideways(one, -2)) < 0.3 && sideways(one, 2) > 1,
                "or only on one: " + sideways(one, -2) + ", " + sideways(one, 2));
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
    public static void aHundredBlocksOfCoaxFindTheirWay(GameTestHelper helper) {
        BlockPos[] ends = {new BlockPos(98, 0, 0), new BlockPos(69, 0, 69), new BlockPos(56, 56, 56), new BlockPos(3, 97, 3)};
        for (BlockPos far : ends) {
            for (boolean walled : new boolean[]{false, true}) {
                Blockworks level = new Blockworks(0).put(0, 0, 0, Blocks.STONE).put(far.getX(), far.getY(), far.getZ(), Blocks.STONE);
                int middle = far.getX() / 2;
                if (walled) {
                    for (int z = -5; z <= far.getZ() + 3; z++) {
                        for (int y = 0; y <= far.getY() + 3; y++) level.put(middle, y, z, Blocks.STONE);
                    }
                }
                CableSocket start = on(BlockPos.ZERO, Direction.WEST), end = on(far, Direction.EAST);
                long before = System.nanoTime();
                CableSpace space = CableSpace.around(level, start.at(), end.at());
                long copied = System.nanoTime();
                List<Vec3> path = CablePath.build(space, start, end, HALF);
                long built = System.nanoTime();
                boolean finds = CablePath.findsAWay(space, start, end, HALF);
                OpenChannel.LOGGER.info("Hundred blocks to {}{}: copy {} ms, path {} ms, way {}, {} points", far.toShortString(),
                        walled ? " with a wall" : "", (copied - before) / 1_000_000, (built - copied) / 1_000_000, finds, path.size());
                double inside = 0;
                for (int i = 2; i + 2 < path.size(); i++) {
                    if (!space.clear(path.get(i), path.get(i + 1), HALF * 0.5)) inside += path.get(i).distanceTo(path.get(i + 1));
                }
                check(helper, inside < 0.5, "to " + far.toShortString() + (walled ? " with a wall" : "") + " it stays out of blocks: " + inside);
            }
        }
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

    private static double distance(AABB box, Vec3 at) {
        double x = Math.max(0, Math.max(box.minX - at.x, at.x - box.maxX));
        double y = Math.max(0, Math.max(box.minY - at.y, at.y - box.maxY));
        double z = Math.max(0, Math.max(box.minZ - at.z, at.z - box.maxZ));
        return Math.sqrt(x * x + y * y + z * z);
    }

    private static double cutsInto(BlockGetter level, BlockPos block, List<Vec3> path, double half) {
        List<AABB> boxes = level.getBlockState(block).getShape(level, block).move(block.getX(), block.getY(), block.getZ()).toAabbs();
        double most = 0;
        for (int i = 1; i < path.size(); i++) {
            for (int sample = 0; sample <= 10; sample++) {
                Vec3 at = path.get(i - 1).lerp(path.get(i), sample / 10.0);
                for (AABB box : boxes) most = Math.max(most, half - distance(box, at));
            }
        }
        return most;
    }

    @GameTest(template = "empty")
    public static void aCableGoesAroundASurgeProtectorAtItsConnector(GameTestHelper helper) {
        BlockPos base = BlockPos.ZERO;
        int[][] racks = {{3, 0, 0}, {6, 0, 0}, {10, 0, 0}, {6, 0, 4}, {5, 0, -5}, {8, 1, 1}};
        Map<String, Double> worst = new java.util.TreeMap<>();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            Direction aside = side.getClockWise();
            BlockPos front = base.relative(side);
            for (BaseStyle foot : BaseStyle.values()) {
                for (SurgeStyle style : SurgeStyle.values()) {
                    for (Direction strap : List.of(side.getOpposite(), aside)) {
                        Blockworks level = new Blockworks(0);
                        level.blocks.put(base, ModBlocks.ANTENNA_BASE.get().defaultBlockState()
                                .setValue(AntennaBaseBlock.STYLE, foot).setValue(AntennaBaseBlock.FACING, side));
                        level.blocks.put(front, ModBlocks.SURGE_PROTECTOR.get().defaultBlockState()
                                .setValue(SurgeProtectionBlock.STYLE, style).setValue(SurgeProtectionBlock.STRAP, StrapSide.of(strap)));
                        CableSocket start = new CableSocket(Vec3.atCenterOf(base).relative(side, 0.5).add(0, -0.125, 0), side);
                        for (int[] rack : racks) {
                            BlockPos at = base.relative(side, rack[0]).above(rack[1]).relative(aside, rack[2]);
                            level.blocks.put(at, Blocks.STONE.defaultBlockState());
                            CableSocket end = on(at, side.getOpposite());
                            for (double half : HALVES) {
                                String what = style + " on " + foot + ", connector " + side + ", rack " + List.of(rack[0], rack[1], rack[2])
                                        + ", half a width of " + half;
                                for (boolean leaving : new boolean[]{true, false}) {
                                    CableSocket from = leaving ? start : end, to = leaving ? end : start;
                                    CableSpace space = CableSpace.around(level, from.at(), to.at());
                                    check(helper, CablePath.findsAWay(space, from, to, half), "there is a way around: " + what);
                                    List<Vec3> path = CablePath.build(space, from, to, half);
                                    double lowest = path.stream().mapToDouble(point -> point.y).min().orElseThrow();
                                    check(helper, lowest > half - 0.02, "it stays above the ground: " + what + ", " + lowest);
                                    worst.merge(style + " " + half, cutsInto(level, front, path, half), Math::max);
                                }
                            }
                            level.blocks.remove(at);
                        }
                    }
                }
            }
        }
        for (double half : HALVES) {
            for (SurgeStyle style : SurgeStyle.values()) {
                double cut = worst.get(style + " " + half);
                check(helper, cut < 0.05, style + " cut " + worst.values().stream().map(one -> String.format("%.3f", one)).toList());
            }
        }
        helper.succeed();
    }
}

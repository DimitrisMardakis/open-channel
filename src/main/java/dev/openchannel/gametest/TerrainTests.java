package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.RadioNetwork.RadioDevice;
import dev.openchannel.radio.RadioNetwork.Snapshot;
import dev.openchannel.signal.BlockLoss;
import dev.openchannel.signal.BlockSource;
import dev.openchannel.signal.Escape;
import dev.openchannel.signal.BuildingTrace;
import dev.openchannel.signal.PathLossCache;
import java.util.Map;
import dev.openchannel.signal.Relay;
import dev.openchannel.signal.PathLosses;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.PathTrace;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.signal.TerrainProfile;
import dev.openchannel.signal.WaysOut;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntBinaryOperator;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TerrainTests {
    private static final BlockLoss LOSS = new BlockLoss(BlockLoss.Materials.DEFAULTS);
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final double EYE = 1.62;
    private static final Vec3 A = new Vec3(0.5, EYE, 0.5);
    private static final Vec3 B = new Vec3(200.5, EYE, 0.5);

    private static final BlockSource NOTHING = (x, y, z) -> null;

    private record Ground(IntBinaryOperator height, BlockSource extra) implements BlockSource {
        Ground(IntBinaryOperator height) {
            this(height, NOTHING);
        }

        @Override
        public BlockState get(int x, int y, int z) {
            BlockState placed = extra.get(x, y, z);
            if (placed != null) return placed;
            return y < height.applyAsInt(x, z) ? STONE : AIR;
        }

        @Override
        public int surface(int x, int z) {
            int top = height.applyAsInt(x, z);
            if (extra == NOTHING) return top;
            for (int y = 64; y >= top; y--) {
                BlockState placed = extra.get(x, y, z);
                if (placed != null && !placed.isAir()) return y + 1;
            }
            return top;
        }
    }

    private static boolean near(double actual, double expected, double tolerance) {
        return Math.abs(actual - expected) <= tolerance;
    }

    private static PathLossCache.Settings settings(int coarseBlocks, int farEdges) {
        return new PathLossCache.Settings(24, 8, 3.0, coarseBlocks, farEdges, 100_000, 4_000, 40, 1.0,
                Escape.Search.DEFAULTS, 0, 0.031_25, 4.0, 400, 0.25, 3);
    }

    private static float trace(BlockSource blocks, Vec3 a, Vec3 b) {
        return trace(blocks, a, b, new BuildingTrace.Budget(Integer.MAX_VALUE));
    }

    private static float trace(BlockSource blocks, Vec3 a, Vec3 b, BuildingTrace.Budget budget) {
        return PathTrace.lossDb(blocks, LOSS, a, b, settings(1, 16), Float.POSITIVE_INFINITY, budget);
    }

    private static Ground ridge(int at, int width, int top) {
        return new Ground((x, z) -> x >= at && x < at + width ? top : 0);
    }

    private record Mountain(int from, int to, int top, int into, int branch) implements BlockSource {
        @Override
        public BlockState get(int x, int y, int z) {
            boolean tunnel = y >= 1 && y <= 3
                    && ((z == 0 && x >= from && x <= into) || (x == into && z >= 0 && z <= branch));
            if (tunnel) return AIR;
            return y < surface(x, z) ? STONE : AIR;
        }

        @Override
        public int surface(int x, int z) {
            return x >= from && x < to ? top : 0;
        }
    }

    @GameTest(template = "empty")
    public static void aRadioInACaveGetsOutThroughTheOpening(GameTestHelper helper) {
        Vec3 outside = new Vec3(0.5, EYE, 0.5);
        Mountain hollow = new Mountain(40, 120, 40, 60, 40);
        Mountain solid = new Mountain(40, 120, 40, 39, 0);

        float nearTheCorner = trace(hollow, outside, new Vec3(60.5, 2.5, 2.5));
        float furtherIn = trace(hollow, outside, new Vec3(60.5, 2.5, 19.5));
        float tooDeep = trace(hollow, outside, new Vec3(60.5, 2.5, 39.5));
        float buried = trace(solid, outside, new Vec3(60.5, 2.5, 19.5));

        check(helper, nearTheCorner > 5f && nearTheCorner < 20f,
                "round the corner and out of the cave: " + nearTheCorner);
        check(helper, furtherIn > nearTheCorner + 5f && furtherIn < 30f, "further in, less of it: " + furtherIn);
        check(helper, tooDeep > 40f, "further in than the way out is looked for: cut off, " + tooDeep);
        check(helper, buried > 40f, "sealed in solid rock: nothing gets out, " + buried);

        for (int at : new int[] {2, 19}) {
            BuildingTrace.Budget counted = new BuildingTrace.Budget(Integer.MAX_VALUE);
            PathTrace.lossDb(hollow, LOSS, outside, new Vec3(60.5, 2.5, at + 0.5), settings(1, 16),
                    Float.POSITIVE_INFINITY, counted);
            OpenChannel.LOGGER.info("Way out of a bent tunnel, {} blocks of it: {} reads", 21 + at, counted.reads());
        }
        BlockSource cavern = new BlockSource() {
            @Override
            public BlockState get(int x, int y, int z) {
                boolean hollowed = x >= 40 && x <= 100 && Math.abs(z) <= 12 && y >= 1 && y <= 8;
                return hollowed || y >= surface(x, z) ? AIR : STONE;
            }

            @Override
            public int surface(int x, int z) {
                return x >= 40 && x < 120 ? 40 : 0;
            }
        };
        for (int at : new int[] {44, 56}) {
            BuildingTrace.Budget counted = new BuildingTrace.Budget(Integer.MAX_VALUE);
            float loss = PathTrace.lossDb(cavern, LOSS, outside, new Vec3(at + 0.5, 2.5, 0.5), settings(1, 16),
                    Float.POSITIVE_INFINITY, counted);
            OpenChannel.LOGGER.info("Way out of an open cave, {} blocks in: {} dB, {} reads", at - 39,
                    String.format("%.1f", loss), counted.reads());
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void oneCaveIsWorkedOutOnceForEverybody(GameTestHelper helper) {
        Mountain hollow = new Mountain(40, 120, 40, 60, 40);
        Vec3 outside = new Vec3(0.5, EYE, 0.5);
        WaysOut waysOut = new WaysOut();
        Escape.Search search = Escape.Search.DEFAULTS;

        BuildingTrace.Budget first = new BuildingTrace.Budget(Integer.MAX_VALUE);
        Escape atTheCorner = waysOut.at(hollow, LOSS, new Vec3(60.5, 2.5, 2.5), outside, search, 100f, first, 1);
        check(helper, atTheCorner.found() && atTheCorner.moved(), "a way out of the tunnel: " + atTheCorner.lossDb());
        check(helper, first.reads() > 100, "feeling the cave out costs reads: " + first.reads());

        BuildingTrace.Budget after = new BuildingTrace.Budget(Integer.MAX_VALUE);
        float deepest = 0f;
        for (int z = 2; z <= 15; z++) {
            Escape walking = waysOut.at(hollow, LOSS, new Vec3(60.5, 2.5, z + 0.5), outside, search, 100f, after, 1);
            check(helper, walking.found(), "still a way out " + z + " blocks in");
            check(helper, walking.lossDb() >= deepest, "further in is never cheaper: " + walking.lossDb());
            deepest = walking.lossDb();
        }
        check(helper, after.reads() == 0, "walking the cube reads nothing more: " + after.reads());
        check(helper, deepest > atTheCorner.lossDb(), "and the far end is dearer than the corner: " + deepest);

        BuildingTrace.Budget next = new BuildingTrace.Budget(Integer.MAX_VALUE);
        for (int z = 16; z <= 20; z++) {
            waysOut.at(hollow, LOSS, new Vec3(60.5, 2.5, z + 0.5), outside, search, 100f, next, 1);
        }
        check(helper, next.reads() > 0 && next.reads() < 1_500,
                "the next cube of the cave, felt out once: " + next.reads() + " reads");

        WaysOut.Stats stats = waysOut.stats();
        check(helper, stats.fields() <= 2, "one cave, one or two cubes of it: " + stats.fields());
        OpenChannel.LOGGER.info("Ways out of a cave: {} reads for {} cells, {} of them with a way out, dearest {} "
                        + "dB, then {} lookups for nothing",
                first.reads(), stats.cells(), stats.withWay(), String.format("%.1f", stats.dearest()),
                stats.lookedUp() - 1);

        BuildingTrace.Budget open = new BuildingTrace.Budget(Integer.MAX_VALUE);
        check(helper, !waysOut.at(hollow, LOSS, outside, new Vec3(60.5, 2.5, 2.5), search, 100f, open, 1).moved(),
                "a radio in the open has nothing to get out of");
        check(helper, open.reads() == 0, "and reads nothing: " + open.reads());

        waysOut.forget(60, 2, 10);
        BuildingTrace.Budget again = new BuildingTrace.Budget(Integer.MAX_VALUE);
        waysOut.at(hollow, LOSS, new Vec3(60.5, 2.5, 2.5), outside, search, 100f, again, 2);
        check(helper, again.reads() > 100, "a block changed in the cave: read it afresh, " + again.reads());
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aCaveWithAMouthAtEachEndIsLeftByTheRightOne(GameTestHelper helper) {
        BlockSource through = new BlockSource() {
            @Override
            public BlockState get(int x, int y, int z) {
                if (y >= surface(x, z)) return AIR;
                return y == 2 && z == 0 ? AIR : STONE;
            }

            @Override
            public int surface(int x, int z) {
                return x >= 0 && x <= 30 ? 40 : 0;
            }
        };

        WaysOut waysOut = new WaysOut();
        BuildingTrace.Budget budget = new BuildingTrace.Budget(Integer.MAX_VALUE);
        Vec3 inside = new Vec3(15.5, 2.5, 0.5);
        Escape west = waysOut.at(through, LOSS, inside, new Vec3(-200.5, EYE, 0.5), Escape.Search.DEFAULTS, 41f,
                budget, 1);
        Escape east = waysOut.at(through, LOSS, inside, new Vec3(200.5, EYE, 0.5), Escape.Search.DEFAULTS, 41f,
                budget, 1);

        check(helper, waysOut.mouthsAt(inside) == 2, "the tunnel has two ways out: " + waysOut.mouthsAt(inside));
        check(helper, west.found() && east.found(), "and both are found");
        check(helper, west.at().x < inside.x, "sending west, leave by the west mouth: " + west.at());
        check(helper, east.at().x > inside.x, "sending east, leave by the east mouth: " + east.at());
        check(helper, near(west.lossDb(), east.lossDb(), 2), "both costing about the same: " + west.lossDb()
                + " and " + east.lossDb());
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aCaveIsOnlyFeltOutAsDeepAsItIsWorth(GameTestHelper helper) {
        Mountain hollow = new Mountain(40, 120, 40, 60, 40);
        Vec3 outside = new Vec3(0.5, EYE, 0.5);
        Vec3 inside = new Vec3(60.5, 2.5, 2.5);
        float cap = 20f;

        BuildingTrace.Budget dear = new BuildingTrace.Budget(Integer.MAX_VALUE);
        Escape nothing = new WaysOut().at(hollow, LOSS, inside, outside, new Escape.Search(24, 4.0, 3_000, 200), cap,
                dear, 1);
        BuildingTrace.Budget cheap = new BuildingTrace.Budget(Integer.MAX_VALUE);
        Escape something = new WaysOut().at(hollow, LOSS, inside, outside, new Escape.Search(24, 0.5, 3_000, 200),
                cap, cheap, 1);

        check(helper, !nothing.found(), "four dB a block: nothing within reach is worth having");
        check(helper, something.found(), "half a dB a block: the mouth is worth walking to");
        check(helper, dear.reads() * 2 < cheap.reads(), "and the dear one is barely felt out at all: "
                + dear.reads() + " reads against " + cheap.reads());
        OpenChannel.LOGGER.info("Feeling out a tunnel: {} reads at 4 dB a block, {} at half a dB, cap {} dB",
                dear.reads(), cheap.reads(), cap);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theGroundCanOnlyTakeSoMuchFromRadiosInTheOpen(GameTestHelper helper) {
        check(helper, PathTrace.scattered(0f, 30) == 0f, "nothing in the way costs nothing");
        check(helper, near(PathTrace.scattered(5f, 30), 4.6, 0.1), "a little of it is nearly all of it");
        check(helper, PathTrace.scattered(65f, 30) > 25f && PathTrace.scattered(65f, 30) < 30f,
                "a lot of it is held near the floor: " + PathTrace.scattered(65f, 30));
        check(helper, PathTrace.scattered(10_000f, 30) <= 30f, "and no amount gets past it");
        check(helper, PathTrace.scattered(65f, 0) == 65f, "with the floor off, every dB counts");

        Ground ridges = new Ground((x, z) ->
                (x >= 40 && x < 44) || (x >= 90 && x < 94) || (x >= 140 && x < 144) ? 20 : 0);
        float summed = trace(ridges, A, B);
        float held = PathTrace.lossDb(ridges, LOSS, A, B, floored(30), Float.POSITIVE_INFINITY,
                new BuildingTrace.Budget(Integer.MAX_VALUE));
        check(helper, summed > 40f, "three ridges add up to silence on their own: " + summed);
        check(helper, held > 20f && held < 30f, "held to the floor, a valley still carries: " + held);

        Ground flat = new Ground((x, z) -> 0);
        float underground = PathTrace.lossDb(flat, LOSS, new Vec3(0.5, -20.5, 0.5), B, floored(30),
                Float.POSITIVE_INFINITY, new BuildingTrace.Budget(Integer.MAX_VALUE));
        check(helper, underground > 40f, "20 blocks underground is still silence: " + underground);
        helper.succeed();
    }

    private static PathLossCache.Settings floored(double scatterFloorDb) {
        return new PathLossCache.Settings(24, 8, 3.0, 1, 16, 100_000, 4_000, 40, 1.0, Escape.Search.DEFAULTS,
                scatterFloorDb, 0.031_25, 4.0, 400, 0.25, 3);
    }

    @GameTest(template = "empty")
    public static void steppingUnderALedgeChangesLittle(GameTestHelper helper) {
        Ground ledged = new Ground(ridge(20, 3, 10).height(),
                (x, y, z) -> x == 60 && z == 0 && y == 4 ? STONE : null);
        float open = trace(ledged, A, new Vec3(59.5, EYE, 0.5));
        float under = trace(ledged, A, new Vec3(60.5, EYE, 0.5));
        check(helper, open > 0f, "there is a ridge in the way at all: " + open);
        check(helper, under > open - 1f && under < open + 5f, "a step under a ledge changes little: " + open
                + " dB in the open, " + under + " dB under it");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void edgesCostMoreTheFurtherTheyRise(GameTestHelper helper) {
        check(helper, TerrainProfile.edgeLossDb(-1) == 0 && TerrainProfile.edgeLossDb(0) == 0,
                "an edge below or just touching the line of sight costs nothing");
        check(helper, near(TerrainProfile.edgeLossDb(1), 7.9, 0.2), "v = 1: about 8 dB");
        double previous = 0;
        for (double v = 0.05; v < 20; v += 0.05) {
            double loss = TerrainProfile.edgeLossDb(v);
            check(helper, loss > previous && loss - previous < 0.6, "it grows smoothly, at v = " + v);
            previous = loss;
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void signalsBendOverHills(GameTestHelper helper) {
        check(helper, trace(new Ground((x, z) -> 0), A, B) == 0f, "flat open ground costs nothing");

        float halfway = trace(ridge(99, 3, 12), A, B);
        check(helper, halfway > 8 && halfway < 13, "a 12 high ridge halfway, bent over, not 24 dB through: " + halfway);
        float low = trace(ridge(99, 3, 6), A, B);
        check(helper, low > 2 && low < halfway, "a lower ridge costs less: " + low);
        float close = trace(ridge(40, 3, 12), A, B);
        check(helper, close > halfway, "the same ridge nearer a radio costs more: " + close);
        float thin = trace(ridge(99, 1, 3), A, B);
        check(helper, thin > 0 && thin < 3, "a ridge barely into the line of sight costs a little: " + thin);

        float twoRidges = trace(new Ground((x, z) -> (x >= 59 && x < 62) || (x >= 139 && x < 142) ? 12 : 0), A, B);
        float oneOfThem = trace(ridge(59, 3, 12), A, B);
        check(helper, twoRidges > oneOfThem + 3, "two ridges cost more than one: " + twoRidges + " vs " + oneOfThem);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void hillsChangeGraduallyAsTheyMoveAway(GameTestHelper helper) {
        float previous = trace(ridge(18, 3, 8), A, B);
        for (int at = 19; at <= 32; at++) {
            float loss = trace(ridge(at, 3, 8), A, B);
            check(helper, loss <= previous + 0.05 && previous - loss < 1.5,
                    "moving a ridge away a block changes little: " + previous + " to " + loss + " at " + at);
            previous = loss;
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theEasierWayCounts(GameTestHelper helper) {
        Ground wall = new Ground((x, z) -> 0, (x, y, z) -> x == 3 && y < 4 ? STONE : null);
        check(helper, near(trace(wall, A, B), 8, 0.01), "a thin wall: through it, 8 dB");

        Ground house = new Ground((x, z) -> 0, (x, y, z) -> {
            if (x < 98 || x > 102 || y < 0 || y > 4) return null;
            return x == 98 || x == 102 || y == 4 ? STONE : BlockSource.AIR;
        });
        float far = trace(house, A, B);
        check(helper, far > 1 && far < 6, "a small house halfway barely matters (16 dB through): " + far);

        Ground arch = new Ground((x, z) -> 0, (x, y, z) -> x >= 3 && x < 20 && y == 20 ? STONE : null);
        check(helper, trace(arch, A, B) == 0f, "a platform overhead near a radio is seen under");
        Ground farArch = new Ground((x, z) -> 0, (x, y, z) -> x >= 60 && x < 140 && y == 20 ? STONE : null);
        check(helper, trace(farArch, A, B) > 10, "far away a platform counts as ground, since only its top is known");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void coveredRadiosMustGetOutThroughTheBlocks(GameTestHelper helper) {
        Ground flat = new Ground((x, z) -> 0);
        float underground = trace(flat, new Vec3(0.5, -20.5, 0.5), B);
        check(helper, underground > 150, "20 blocks underground, no way over: " + underground);

        Ground roof = new Ground((x, z) -> 0, (x, y, z) -> Math.abs(x) <= 2 && Math.abs(z) <= 2 && y == 3 ? STONE : null);
        check(helper, trace(roof, A, B) == 0f, "a roof with open sides: out the side, free");

        Ground ridgeInFront = new Ground((x, z) -> x >= 2 && x < 5 ? 6 : 0);
        float open = trace(ridgeInFront, A, B);
        Ground covered = new Ground((x, z) -> x >= 2 && x < 5 ? 6 : 0,
                (x, y, z) -> Math.abs(x) <= 1 && Math.abs(z) <= 1 && y == 3 ? STONE : null);
        float underRoof = trace(covered, A, B);
        check(helper, open < 24 && near(underRoof, open, 4), "over the ridge " + open + ", from under a roof "
                + underRoof);

        Ground box = new Ground((x, z) -> x >= 2 && x < 5 ? 6 : 0,
                (x, y, z) -> Math.abs(x) <= 1 && Math.abs(z) <= 1 && y <= 3 && (Math.abs(x) == 1 || Math.abs(z) == 1
                        || y == 3) ? STONE : null);
        float walledIn = trace(box, A, B);
        check(helper, walledIn > open + 5, "walled in beside the ridge: out through the wall, then over, "
                + walledIn);
        Ground canopy = new Ground((x, z) -> x >= 5 && x < 8 ? 6 : 0,
                (x, y, z) -> Math.abs(x) <= 1 && Math.abs(z) <= 1 && y == 3 ? STONE : null);
        float apart = trace(canopy, A, B);
        check(helper, apart < 24, "a canopy with open sides, the ridge further on: out the side and over, " + apart);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void withoutSkyEverythingGoesThroughTheRock(GameTestHelper helper) {
        BlockSource rock = (x, y, z) -> STONE;
        Vec3 a = new Vec3(0.5, 0.5, 0.5), b = new Vec3(100.5, 0.5, 0.5);
        check(helper, near(trace(rock, a, b), 8 * 47, 0.1), "the blocks near each radio are followed through the rock");

        BuildingTrace.Budget budget = new BuildingTrace.Budget(Integer.MAX_VALUE);
        float dead = PathTrace.lossDb(rock, LOSS, a, b, settings(1, 16), 50f, budget);
        check(helper, dead >= 50f && budget.reads() < 150, "and stops once the link is dead: " + budget.reads());

        PathLossCache.Settings off = new PathLossCache.Settings(24, 8, 0, 8, 3, 512, 4_000, 40, 1.0,
                Escape.Search.DEFAULTS, 0, 0.031_25, 4.0, 400, 0.25, 3);
        float ignored = PathTrace.lossDb(ridge(99, 3, 12), LOSS, A, B, off, Float.POSITIVE_INFINITY,
                new BuildingTrace.Budget(Integer.MAX_VALUE));
        check(helper, ignored == 0f, "terrain off: only blocks near the radios count");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "writesOutsideItsArena")
    public static void realGroundInTheWorld(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(new BlockPos(1, 1, 1));
        int ground = BlockSource.of(level).surface(base.getX(), base.getZ());
        check(helper, ground != BlockSource.UNKNOWN && ground != BlockSource.NO_SURFACE, "the test world has a surface");
        Vec3 a = new Vec3(base.getX() + 0.5, ground + EYE, base.getZ() + 0.5);
        Vec3 b = a.add(12, 0, 0);
        check(helper, trace(BlockSource.of(level), a, b) == 0f, "open ground");

        List<BlockPos> placed = new ArrayList<>();
        wall(level, placed, base.getX() + 6, ground, base.getZ(), 1);
        float thin = trace(BlockSource.of(level), a, b);
        check(helper, near(thin, 8, 0.01), "a thin stone wall 6 high: through it, " + thin);

        wall(level, placed, base.getX() + 5, ground, base.getZ(), 3);
        float thick = trace(BlockSource.of(level), a, b);
        check(helper, thick > 10 && thick < 20, "3 thick: over the top instead of 24 dB through, " + thick);

        for (int x = 0; x < 5; x++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos roof = new BlockPos(base.getX() + x, ground + 3, base.getZ() + dz);
                level.setBlockAndUpdate(roof, STONE);
                placed.add(roof);
            }
        }
        float covered = trace(BlockSource.of(level), a, b);
        check(helper, near(covered, 24, 0.5), "under a roof joined to the wall: through the wall, " + covered);

        placed.forEach(pos -> level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
        helper.succeed();
    }

    private static void wall(ServerLevel level, List<BlockPos> placed, int x0, int ground, int z, int thickness) {
        for (int x = x0; x < x0 + thickness; x++) {
            for (int y = ground; y < ground + 6; y++) {
                for (int dz = -3; dz <= 3; dz++) {
                    BlockPos pos = new BlockPos(x, y, z + dz);
                    level.setBlockAndUpdate(pos, STONE);
                    placed.add(pos);
                }
            }
        }
    }

    @GameTest(template = "empty")
    public static void cavesStayCheapForACrowd(GameTestHelper helper) {
        BlockSource caves = new BlockSource() {
            @Override
            public BlockState get(int x, int y, int z) {
                if (y >= 12 || y < 0) return AIR;
                if (Math.floorMod(x, 32) == 0 && Math.floorMod(z, 32) == 0 && y >= 2) return AIR;
                boolean tunnel = Math.floorMod(x, 8) == 0 || Math.floorMod(z, 8) == 0;
                return tunnel && y >= 2 && y <= 4 ? AIR : STONE;
            }

            @Override
            public int surface(int x, int z) {
                return 12;
            }
        };

        Random random = new Random(29);
        Bench.Ids ids = new Bench.Ids(29);
        Frequency f = Frequency.ofHundredths(9835);
        List<RadioDevice> devices = new ArrayList<>();
        boolean[] alongX = new boolean[60];
        int[] line = new int[60];
        double[] along = new double[60];
        for (int i = 0; i < 60; i++) {
            boolean underground = i < 50;
            alongX[i] = random.nextBoolean();
            line[i] = (random.nextInt(37) - 18) * 8;
            along[i] = random.nextInt(280) - 140;
            double x = alongX[i] ? along[i] : line[i], z = alongX[i] ? line[i] : along[i];
            Vec3 at = new Vec3(x + 0.5, underground ? 2 + EYE : 12 + EYE, z + 0.5);
            devices.add(new RadioDevice(ids.next(), ids.next(), Level.OVERWORLD, at, f, true, true));
        }

        PathLossCache cache = new PathLossCache();
        PathLossCache.Settings settings = PathLossCache.Settings.DEFAULTS;
        SignalModel model = SignalModel.forRange(256, 12);
        Set<UUID> speaking = Set.of(devices.get(0).holder(), devices.get(1).holder());
        int warmUp = 150, ticks = 200;
        long total = 0, worst = 0, reads = 0;
        Bench.Load load = new Bench.Load();
        int links = 0, waiting = 0;
        for (int tick = 0; tick < warmUp + ticks; tick++) {
            for (int i = 0; i < devices.size(); i++) {
                along[i] += random.nextDouble() * 0.8 - 0.4;
                RadioDevice d = devices.get(i);
                double x = alongX[i] ? along[i] : line[i] + 0.5, z = alongX[i] ? line[i] + 0.5 : along[i];
                devices.set(i, d.at(new Vec3(x, d.position().y, z)));
            }
            Snapshot snapshot = Snapshot.of(devices, List.of(), model, cache);
            long start = System.nanoTime();
            PathLossCache.Stats stats = cache.update(snapshot, d -> caves, LOSS, settings, speaking::contains, tick);
            long elapsed = System.nanoTime() - start;
            load.sample(tick >= warmUp);
            if (tick >= warmUp) {
                total += elapsed;
                worst = Math.max(worst, elapsed);
                reads += stats.reads();
                waiting = stats.waiting();
                links = stats.links();
            }
        }
        double averageMs = total / 1e6 / ticks;
        WaysOut.Stats ways = cache.waysOutStats();
        OpenChannel.LOGGER.info("Cave benchmark: 50 players walking underground, {} links: {} ms per tick on average, "
                        + "{} ms at worst, {} reads per tick, {} waiting at the end; {} caves worked out holding {} "
                        + "blocks of which {} have a way out (dearest {} dB), {} lookups; machine {}",
                links, String.format("%.3f", averageMs), String.format("%.3f", worst / 1e6), reads / ticks, waiting,
                ways.built(), ways.cells(), ways.withWay(), String.format("%.1f", ways.dearest()),
                ways.lookedUp(), load);
        check(helper, reads / ticks <= settings.readBudget() + 600, "the read budget holds: " + reads / ticks);

        check(helper, links == 1639, "the same 1,639 links as always: " + links);
        check(helper, reads / ticks == 4124, "the same 4,124 reads a tick: " + reads / ticks);
        check(helper, ways.cells() == 46_669, "the same 46,669 blocks of cave flooded: " + ways.cells());

        check(helper, averageMs < load.allowance(2.5),
                "a crowd underground costs under 2.5 ms per tick: " + averageMs + ", machine " + load);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aWallBetweenARadioAndItsMastCosts(GameTestHelper helper) {
        Frequency f = Frequency.ofHundredths(9835);
        Antenna mast = Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, new Vec3(200.5, 64, 0.5), 32,
                Set.of(f), true);
        SignalModel model = SignalModel.forRange(256, 12);
        Relay relay = new Relay(List.of(mast), Level.OVERWORLD, model, PathLosses.NONE, Relay.Settings.DEFAULTS);
        RadioDevice radio = new RadioDevice(UUID.randomUUID(), UUID.randomUUID(), Level.OVERWORLD,
                new Vec3(0.5, 66 + EYE, 0.5), f, true, true);

        float inTheOpen = entryLossAfterSettling(flatWith(false), radio, mast, relay, model);
        float behindTheWall = entryLossAfterSettling(flatWith(true), radio, mast, relay, model);
        OpenChannel.LOGGER.info("Wall test: getting on to a mast costs {} dB in the open, {} dB behind a wall",
                String.format("%.2f", inTheOpen), String.format("%.2f", behindTheWall));

        check(helper, inTheOpen < 1f, "in the open the mast is there for the taking: " + inTheOpen + " dB");
        check(helper, behindTheWall > 5f, "behind a wall it is not: " + behindTheWall + " dB");

        Vec3 listener = new Vec3(400.5, 66 + EYE, 0.5);
        float openQuality = relay.bestTo(relay.reachFrom(List.of(radio.position()), f, m -> inTheOpen), listener);
        float walledQuality =
                relay.bestTo(relay.reachFrom(List.of(radio.position()), f, m -> behindTheWall), listener);
        check(helper, walledQuality < openQuality,
                "and the wall is heard: " + walledQuality + " against " + openQuality);
        helper.succeed();
    }

    private static BlockSource flatWith(boolean wall) {
        return new BlockSource() {
            @Override
            public BlockState get(int x, int y, int z) {
                if (wall && x >= 100 && x < 104 && y >= 64 && y < 120) return STONE;
                return y <= 64 ? STONE : AIR;
            }

            @Override
            public int surface(int x, int z) {
                return wall && x >= 100 && x < 104 ? 120 : 64;
            }
        };
    }

    private static float entryLossAfterSettling(BlockSource world, RadioDevice radio, Antenna mast, Relay relay,
                                                SignalModel model) {
        PathLossCache cache = new PathLossCache();
        Snapshot snapshot = Snapshot.of(List.of(radio), List.of(), model, cache)
                .withRelays(Map.of(Level.OVERWORLD, relay));
        for (int tick = 0; tick < 20; tick++) {
            cache.update(snapshot, d -> world, LOSS, PathLossCache.Settings.DEFAULTS,
                    h -> h.equals(radio.holder()), tick);
        }
        return cache.entryLossDb(radio, mast);
    }

    @GameTest(template = "empty", timeoutTicks = 2000)
    public static void coverCostsLittleOnTopOfTheCaves(GameTestHelper helper) {
        BlockSource caves = new BlockSource() {
            @Override
            public BlockState get(int x, int y, int z) {
                if (y >= 12 || y < 0) return AIR;
                if (Math.floorMod(x, 32) == 0 && Math.floorMod(z, 32) == 0 && y >= 2) return AIR;
                boolean tunnel = Math.floorMod(x, 8) == 0 || Math.floorMod(z, 8) == 0;
                return tunnel && y >= 2 && y <= 4 ? AIR : STONE;
            }

            @Override
            public int surface(int x, int z) {
                return 12;
            }
        };
        Frequency f = Frequency.ofHundredths(9835);
        List<Antenna> masts = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            masts.add(Antenna.upright(UUID.randomUUID(), Level.OVERWORLD,
                    new Vec3(i * 300 - 1000, 12, 0), 32, Set.of(f), true));
        }
        Relay relay = new Relay(masts, Level.OVERWORLD, SignalModel.forRange(256, 12), PathLosses.NONE,
                Relay.Settings.DEFAULTS);

        Bench.Load load = new Bench.Load();
        runCaves(caves, f, null, load);
        runCaves(caves, f, relay, load);
        double withMs = 0, withoutMs = 0;
        int withTraced = 0, withoutTraced = 0;
        int rounds = 3;
        for (int round = 0; round < rounds; round++) {
            CaveRun bare = runCaves(caves, f, null, load);
            CaveRun covered = runCaves(caves, f, relay, load);
            withoutMs += bare.ms();
            withoutTraced += bare.traced();
            covered = round % 2 == 0 ? covered : runCaves(caves, f, relay, load);
            withMs += covered.ms();
            withTraced += covered.traced();
        }
        CaveRun without = new CaveRun(withoutMs / rounds, withoutTraced / rounds);
        CaveRun with = new CaveRun(withMs / rounds, withTraced / rounds);
        OpenChannel.LOGGER.info("Cover benchmark: 50 players underground, 8 masts: {} ms per tick with cover, "
                        + "{} without ({} added); {} links traced against {}; machine {}",
                String.format("%.3f", with.ms()), String.format("%.3f", without.ms()),
                String.format("%.3f", with.ms() - without.ms()), with.traced(), without.traced(), load);
        check(helper, with.ms() < without.ms() + load.allowance(0.6),
                "charging for cover adds little: " + String.format("%.3f", with.ms() - without.ms())
                        + " ms a tick, machine " + load);
        check(helper, with.traced() >= without.traced() * 0.9,
                "and does not starve the links: " + with.traced() + " traced against " + without.traced());
        helper.succeed();
    }

    private record CaveRun(double ms, int traced) {}

    private static CaveRun runCaves(BlockSource caves, Frequency f,
                                    @org.jetbrains.annotations.Nullable Relay relay, Bench.Load load) {
        Random random = new Random(29);
        Bench.Ids ids = new Bench.Ids(29);
        List<RadioDevice> devices = new ArrayList<>();
        boolean[] alongX = new boolean[60];
        int[] line = new int[60];
        double[] along = new double[60];
        for (int i = 0; i < 60; i++) {
            alongX[i] = random.nextBoolean();
            line[i] = (random.nextInt(37) - 18) * 8;
            along[i] = random.nextInt(280) - 140;
            double x = alongX[i] ? along[i] : line[i], z = alongX[i] ? line[i] : along[i];
            Vec3 at = new Vec3(x + 0.5, (i < 50 ? 2 : 12) + EYE, z + 0.5);
            devices.add(new RadioDevice(ids.next(), ids.next(), Level.OVERWORLD, at, f, true, true));
        }
        PathLossCache cache = new PathLossCache();
        PathLossCache.Settings settings = PathLossCache.Settings.DEFAULTS;
        SignalModel model = SignalModel.forRange(256, 12);
        Set<UUID> speaking = Set.of(devices.get(0).holder(), devices.get(1).holder());
        int warmUp = 100, ticks = 100;
        long total = 0;
        int traced = 0;
        for (int tick = 0; tick < warmUp + ticks; tick++) {
            for (int i = 0; i < devices.size(); i++) {
                along[i] += random.nextDouble() * 0.8 - 0.4;
                RadioDevice d = devices.get(i);
                double x = alongX[i] ? along[i] : line[i] + 0.5, z = alongX[i] ? line[i] + 0.5 : along[i];
                devices.set(i, d.at(new Vec3(x, d.position().y, z)));
            }
            Snapshot snapshot = Snapshot.of(devices, List.of(), model, cache);
            if (relay != null) snapshot = snapshot.withRelays(Map.of(Level.OVERWORLD, relay));
            long start = System.nanoTime();
            PathLossCache.Stats stats = cache.update(snapshot, d -> caves, LOSS, settings, speaking::contains, tick);
            long elapsed = System.nanoTime() - start;
            load.sample(tick >= warmUp);
            if (tick >= warmUp) {
                total += elapsed;
                traced += stats.traced();
            }
        }
        return new CaveRun(total / 1e6 / ticks, traced);
    }

    @GameTest(template = "empty")
    public static void terrainStaysCheapForACrowd(GameTestHelper helper) {
        IntBinaryOperator hills = (x, z) -> (int) (10 * Math.sin(x / 23.0) + 7 * Math.cos(z / 31.0)
                + 4 * Math.sin((x + z) / 11.0));
        Ground world = new Ground(hills);
        Random random = new Random(11);
        Bench.Ids ids = new Bench.Ids(11);
        Frequency f = Frequency.ofHundredths(9835);
        List<RadioDevice> devices = new ArrayList<>();
        for (int i = 0; i < 110; i++) {
            boolean placedRadio = i >= 100;
            int x = random.nextInt(300) - 150, z = random.nextInt(300) - 150;
            Vec3 position = new Vec3(x + 0.5, hills.applyAsInt(x, z) + (placedRadio ? 0.5 : EYE), z + 0.5);
            devices.add(new RadioDevice(ids.next(), placedRadio ? null : ids.next(), Level.OVERWORLD,
                    position, f, !placedRadio, true));
        }
        PathLossCache cache = new PathLossCache();
        PathLossCache.Settings settings = PathLossCache.Settings.DEFAULTS;
        SignalModel model = SignalModel.forRange(256, 12);
        Set<UUID> speaking = Set.of(devices.get(0).holder(), devices.get(1).holder());
        int warmUp = 60, ticks = 200;
        long total = 0, worst = 0, reads = 0, traced = 0;
        Bench.Load load = new Bench.Load();
        int waiting = 0, links = 0, blocked = 0;
        for (int tick = 0; tick < warmUp + ticks; tick++) {
            for (int i = 0; i < 100; i++) {
                if (random.nextInt(5) != 0) continue;
                RadioDevice d = devices.get(i);
                double x = d.position().x + random.nextDouble() * 0.6 - 0.3;
                double z = d.position().z + random.nextDouble() * 0.6 - 0.3;
                Vec3 moved = new Vec3(x, hills.applyAsInt(Mth.floor(x), Mth.floor(z)) + EYE, z);
                devices.set(i, d.at(moved));
            }
            Snapshot snapshot = Snapshot.of(devices, List.of(), model, cache);
            long start = System.nanoTime();
            PathLossCache.Stats stats = cache.update(snapshot, d -> world, LOSS, settings, speaking::contains, tick);
            long elapsed = System.nanoTime() - start;
            load.sample(tick >= warmUp);
            if (tick >= warmUp) {
                total += elapsed;
                worst = Math.max(worst, elapsed);
                reads += stats.reads();
                traced += stats.traced();
                waiting = stats.waiting();
                links = stats.links();
            }
        }
        for (int i = 1; i < devices.size(); i++) if (cache.lossDb(devices.get(0), devices.get(i)) > 3) blocked++;
        double averageMs = total / 1e6 / ticks;
        OpenChannel.LOGGER.info("Terrain benchmark: {} links over rolling hills: {} ms per tick on average, {} ms at "
                        + "worst, {} reads and {} links traced per tick, {} waiting at the end; {} of 109 links from "
                        + "one player lose over 3 dB to the ground; machine {}",
                links, String.format("%.3f", averageMs), String.format("%.3f", worst / 1e6), reads / ticks,
                traced / ticks, waiting, blocked, load);
        check(helper, reads / ticks <= settings.readBudget() + 600, "the read budget holds: " + reads / ticks);
        check(helper, averageMs < load.allowance(2.0),
                "terrain for a crowd costs under 2 ms per tick: " + averageMs + ", machine " + load);
        helper.succeed();
    }
}

package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.signal.BlockLoss;
import dev.openchannel.signal.BlockSource;
import dev.openchannel.signal.Escape;
import dev.openchannel.signal.BuildingTrace;
import dev.openchannel.signal.PathLossCache;
import dev.openchannel.signal.PathTrace;
import dev.openchannel.signal.TerrainMemory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Arrays;
import java.util.Random;
import java.util.function.IntBinaryOperator;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LongRangeTests {
    private static final BlockLoss LOSS = new BlockLoss(BlockLoss.Materials.DEFAULTS);
    private static final double EYE = 1.62;
    private static final BlockState STONE = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();

    private static final IntBinaryOperator HILLS = (x, z) -> (int) (70 + 40 * Math.sin(x / 97.0)
            + 25 * Math.cos(z / 61.0) + 12 * Math.sin((x + z) / 23.0) + 6 * Math.cos((x - z) / 11.0));

    private record Ground(IntBinaryOperator height) implements BlockSource {
        @Override
        public BlockState get(int x, int y, int z) {
            return y < height.applyAsInt(x, z) ? STONE : BlockSource.AIR;
        }

        @Override
        public int surface(int x, int z) {
            return height.applyAsInt(x, z);
        }
    }

    private static BlockSource coarse(IntBinaryOperator height, int cellBlocks) {
        return new BlockSource() {
            @Override
            public BlockState get(int x, int y, int z) {
                return y < surface(x, z) ? STONE : BlockSource.AIR;
            }

            @Override
            public int surface(int x, int z) {
                int baseX = Math.floorDiv(x, cellBlocks) * cellBlocks;
                int baseZ = Math.floorDiv(z, cellBlocks) * cellBlocks;
                int top = Integer.MIN_VALUE;
                for (int ox = 0; ox < cellBlocks; ox++) {
                    for (int oz = 0; oz < cellBlocks; oz++) {
                        top = Math.max(top, height.applyAsInt(baseX + ox, baseZ + oz));
                    }
                }
                return top;
            }

            @Override
            public int coarseBlocks() {
                return cellBlocks;
            }
        };
    }

    private static PathLossCache.Settings settings(int coarseBlocks, int farEdges) {
        return new PathLossCache.Settings(24, 8, 3.0, coarseBlocks, farEdges, 512, 4_000, 40, 1.0,
                Escape.Search.DEFAULTS, 0, 0.031_25, 4.0, 400, 0.25, 3);
    }

    private static PathLossCache.Settings everyColumn() {
        return new PathLossCache.Settings(24, 8, 3.0, 1, 3, 1_000_000, 4_000, 40, 1.0,
                Escape.Search.DEFAULTS, 0, 0.031_25, 4.0, 400, 0.25, 3);
    }

    private static float loss(BlockSource blocks, Vec3 a, Vec3 b, PathLossCache.Settings settings,
                              BuildingTrace.Budget budget) {
        return PathTrace.lossDb(blocks, LOSS, a, b, settings, Float.POSITIVE_INFINITY, budget);
    }

    private static void pollUntil(GameTestHelper helper, java.util.function.BooleanSupplier ready, Runnable then,
                                  double seconds, String what) {
        pollUntil(helper, System.nanoTime() + (long) (seconds * 1e9), ready, then, what);
    }

    private static void pollUntil(GameTestHelper helper, long deadline, java.util.function.BooleanSupplier ready,
                                  Runnable then, String what) {
        if (ready.getAsBoolean()) {
            then.run();
        } else if (System.nanoTime() > deadline) {
            helper.fail("Expected: " + what);
        } else {
            helper.runAfterDelay(2, () -> pollUntil(helper, deadline, ready, then, what));
        }
    }

    private static Vec3 standingOn(BlockSource blocks, int x, int z) {
        return new Vec3(x + 0.5, blocks.surface(x, z) + EYE, z + 0.5);
    }

    private static Vec3 on(IntBinaryOperator height, int x, int z, double above) {
        return new Vec3(x + 0.5, height.applyAsInt(x, z) + above, z + 0.5);
    }

    @GameTest(template = "empty")
    public static void groundBeyondTheLoadedAreaStillBlocks(GameTestHelper helper) {
        IntBinaryOperator ridge = (x, z) -> x >= 600 && x < 640 ? 90 : 60;
        Vec3 a = on(ridge, 0, 0, EYE), b = on(ridge, 1200, 0, EYE);

        BlockSource loadedOnly = new BlockSource() {
            @Override
            public BlockState get(int x, int y, int z) {
                if (x >= 100 && x <= 1100) return null;
                return y < ridge.applyAsInt(x, z) ? STONE : BlockSource.AIR;
            }

            @Override
            public int surface(int x, int z) {
                return x < 100 || x > 1100 ? ridge.applyAsInt(x, z) : BlockSource.UNKNOWN;
            }
        };
        check(helper, loss(loadedOnly, a, b, settings(8, 3).flatWorld(), new BuildingTrace.Budget(Integer.MAX_VALUE)) == 0f,
                "without remembered ground, the mountain between them is not seen at all");

        float remembered = loss(coarse(ridge, 8), a, b, settings(8, 3).flatWorld(),
                new BuildingTrace.Budget(Integer.MAX_VALUE));
        check(helper, remembered > 8, "with it, the mountain blocks as it should: " + remembered);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void onlyTheWorstHillsCount(GameTestHelper helper) {
        IntBinaryOperator big = (x, z) -> x >= 1000 && x < 1040 ? 90 : 60;
        IntBinaryOperator bumpy = (x, z) -> Math.max(big.applyAsInt(x, z), x >= 100 && x % 200 < 8 ? 64 : 60);
        Vec3 a = on(big, 0, 0, EYE), b = on(big, 2000, 0, EYE);

        float one = loss(coarse(big, 8), a, b, settings(8, 3).flatWorld(), new BuildingTrace.Budget(Integer.MAX_VALUE));
        float many = loss(coarse(bumpy, 8), a, b, settings(8, 3).flatWorld(),
                new BuildingTrace.Budget(Integer.MAX_VALUE));
        check(helper, many > one && many < one + 25, "ten small bumps add something, not everything: " + one
                + " then " + many);

        float all = loss(coarse(bumpy, 8), a, b, settings(8, 64).flatWorld(), new BuildingTrace.Budget(Integer.MAX_VALUE));
        check(helper, all > many, "counting every hill instead would cost much more: " + all);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aLinkAcrossTheWholeWorldStaysCheap(GameTestHelper helper) {
        BlockSource ground = coarse(HILLS, 8);
        Vec3 a = standingOn(ground, -7500, -7500), b = standingOn(ground, 7500, 7500);
        BuildingTrace.Budget budget = new BuildingTrace.Budget(Integer.MAX_VALUE);
        long start = System.nanoTime();
        float loss = loss(ground, a, b, settings(8, 3), budget);
        double ms = (System.nanoTime() - start) / 1e6;
        OpenChannel.LOGGER.info("A 21 km link across mountains: {} dB, {} reads, {} ms (mostly this test's own "
                + "terrain maths)", String.format("%.1f", loss), budget.reads(), String.format("%.3f", ms));
        check(helper, budget.reads() <= 900, "a link right across the world is a few hundred reads: " + budget.reads());
        check(helper, loss > 0, "and the mountains in the way count: " + loss);

        Vec3 far = standingOn(ground, 75000, 75000);
        BuildingTrace.Budget longer = new BuildingTrace.Budget(Integer.MAX_VALUE);
        loss(ground, a, far, settings(8, 3), longer);
        check(helper, longer.reads() <= 900, "nor does one ten times longer: " + longer.reads());
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void cellsOfEightBlocksAgreeWithTheRealGround(GameTestHelper helper) {
        BlockSource exact = new Ground(HILLS);
        BlockSource four = coarse(HILLS, 4);
        BlockSource eight = coarse(HILLS, 8);
        Random random = new Random(3);
        double sumFour = 0, sumEight = 0, worstFour = 0, worstEight = 0;
        long readsExact = 0, readsFour = 0, readsEight = 0;
        int links = 200, counted = 0;
        for (int i = 0; i < links; i++) {
            int ax = random.nextInt(4000) - 2000, az = random.nextInt(4000) - 2000;
            double angle = random.nextDouble() * Math.PI * 2;
            int range = 500 + random.nextInt(2500);
            int bx = ax + (int) (Math.cos(angle) * range), bz = az + (int) (Math.sin(angle) * range);
            Vec3 a = on(HILLS, ax, az, 20), b = on(HILLS, bx, bz, 20);

            BuildingTrace.Budget budgetExact = new BuildingTrace.Budget(Integer.MAX_VALUE);
            BuildingTrace.Budget budgetFour = new BuildingTrace.Budget(Integer.MAX_VALUE);
            BuildingTrace.Budget budgetEight = new BuildingTrace.Budget(Integer.MAX_VALUE);
            float lossExact = loss(exact, a, b, everyColumn(), budgetExact);
            float lossFour = loss(four, a, b, settings(4, 3), budgetFour);
            float lossEight = loss(eight, a, b, settings(8, 3), budgetEight);
            readsExact += budgetExact.reads();
            readsFour += budgetFour.reads();
            readsEight += budgetEight.reads();
            sumFour += Math.abs(lossFour - lossExact);
            sumEight += Math.abs(lossEight - lossExact);
            worstFour = Math.max(worstFour, Math.abs(lossFour - lossExact));
            worstEight = Math.max(worstEight, Math.abs(lossEight - lossExact));
            counted++;
        }
        OpenChannel.LOGGER.info("Cell size over {} links of 500-3000 blocks in mountains, against every column: "
                        + "4-block cells are {} dB out on average ({} dB at worst, {} reads per link); "
                        + "8-block cells {} dB on average ({} dB at worst, {} reads per link); "
                        + "every column costs {} reads per link",
                counted, String.format("%.2f", sumFour / counted), String.format("%.2f", worstFour),
                readsFour / counted, String.format("%.2f", sumEight / counted), String.format("%.2f", worstEight),
                readsEight / counted, readsExact / counted);
        check(helper, sumEight / counted < 3.0, "8-block cells stay within 3 dB of the real ground on average: "
                + sumEight / counted);
        check(helper, sumFour / counted < sumEight / counted, "and 4-block cells are the sharper of the two");
        check(helper, readsEight < readsFour, "and cost fewer reads: " + readsEight + " against " + readsFour);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100_000)
    public static void realTerrainIsEstimatedOffTheServerThread(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RegistryAccess access = level.registryAccess();
        ChunkGenerator generator = access.registryOrThrow(Registries.WORLD_PRESET)
                .getHolderOrThrow(WorldPresets.NORMAL).value().overworld().orElseThrow().generator();
        RandomState randomState = RandomState.create(
                access.registryOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD),
                access.lookupOrThrow(Registries.NOISE), 20261216L);

        int samples = 256;
        java.util.concurrent.atomic.AtomicReference<Object> answer = new java.util.concurrent.atomic.AtomicReference<>();
        Thread worker = new Thread(() -> {
            try {
                int[] heights = new int[samples];
                long start = System.nanoTime(), warm = start;
                for (int i = 0; i < heights.length; i++) {
                    heights[i] = generator.getBaseHeight(i * 8, 0, Heightmap.Types.WORLD_SURFACE_WG, level,
                            randomState);
                    if (i == samples / 2 - 1) warm = System.nanoTime();
                }
                OpenChannel.LOGGER.info("Asking the world generator for a ground height costs {} ms cold, {} ms warm",
                        String.format("%.2f", (warm - start) / 1e6 / (samples / 2.0)),
                        String.format("%.2f", (System.nanoTime() - warm) / 1e6 / (samples / 2.0)));
                answer.set(heights);
            } catch (Throwable e) {
                answer.set(e);
            }
        }, "Open Channel terrain test");
        worker.setDaemon(true);
        worker.start();

        pollUntil(helper, () -> answer.get() != null, () -> {
            Object result = answer.get();
            if (result instanceof Throwable thrown) {
                helper.fail("Expected: the generator answers off the server thread, but it threw " + thrown);
                return;
            }
            int[] heights = (int[]) result;
            int low = Arrays.stream(heights).min().orElseThrow();
            int high = Arrays.stream(heights).max().orElseThrow();
            long distinct = Arrays.stream(heights).distinct().count();
            OpenChannel.LOGGER.info("Estimated ground over 2 km of ordinary overworld: y={} to y={}, {} different "
                    + "heights", low, high, distinct);
            check(helper, low > level.getMinBuildHeight() && high < level.getMaxBuildHeight(),
                    "every height is a real one: " + low + " to " + high);
            check(helper, distinct > 20 && high - low > 15, "and it is real terrain, not a flat plain: " + distinct
                    + " heights between " + low + " and " + high);
            helper.succeed();
        }, 60, "the world generator answers off the server thread within a minute");
    }

    @GameTest(template = "empty", timeoutTicks = 100_000)
    public static void theGroundIsRememberedAndEstimated(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        TerrainMemory memory = TerrainMemory.of(level, 8, true);
        BlockPos here = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockSource ground = BlockSource.of(level);
        int real = ground.surface(here.getX(), here.getZ());
        int cell = memory.cellBlocks();
        int fromX = Math.floorDiv(here.getX(), cell) * cell, fromZ = Math.floorDiv(here.getZ(), cell) * cell;
        int highest = Integer.MIN_VALUE;
        for (int x = fromX; x < fromX + cell; x++) {
            for (int z = fromZ; z < fromZ + cell; z++) highest = Math.max(highest, TerrainMemory.groundOf(level.getChunk(new BlockPos(x, 0, z)), x, z));
        }
        int highestInCell = highest;
        memory.remember(level.getChunk(here));

        int farX = 2_000_000, farZ = 2_000_000;
        memory.height(farX, farZ);

        pollUntil(helper, () -> memory.height(here.getX(), here.getZ()) != BlockSource.UNKNOWN
                        && memory.height(farX, farZ) != BlockSource.UNKNOWN,
                () -> {
                    try {
                        int rememberedHeight = memory.height(here.getX(), here.getZ());
                        check(helper, rememberedHeight == highestInCell,
                                "a visited chunk's ground is remembered as the highest in its cell: "
                                        + rememberedHeight + ", really " + highestInCell);
                        check(helper, rememberedHeight >= real,
                                "which is never below the ground under the column itself: " + rememberedHeight
                                        + " against " + real);

                        int estimated = memory.height(farX, farZ);
                        check(helper, estimated > level.getMinBuildHeight()
                                && estimated < level.getMaxBuildHeight(),
                                "ungenerated ground is estimated as a real height: " + estimated);
                        check(helper, memory.cellBlocks() == 8, "with the cell size it was made with");
                        helper.succeed();
                    } finally {
                        memory.close();
                    }
                }, 30, "the ground is remembered and estimated within 30 seconds");
    }
}

package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.signal.BlockLoss;
import dev.openchannel.signal.BlockSource;
import dev.openchannel.signal.BuildingTrace;
import dev.openchannel.signal.Escape;
import dev.openchannel.signal.PathLossCache;
import dev.openchannel.signal.PathTrace;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.signal.TerrainProfile;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HorizonTests {
    private static final BlockLoss LOSS = new BlockLoss(BlockLoss.Materials.DEFAULTS);
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final int GROUND = 63;
    private static final double FM_WAVELENGTH = 3.06;
    private static final double AM_WAVELENGTH = 300.0;

    private static final BlockSource FLAT = new BlockSource() {
        @Override
        public BlockState get(int x, int y, int z) {
            return y < GROUND ? STONE : BlockSource.AIR;
        }

        @Override
        public int surface(int x, int z) {
            return GROUND;
        }
    };

    private static PathLossCache.Settings settings() {
        return new PathLossCache.Settings(24, 8, FM_WAVELENGTH, 8, 3, 512, 4_000, 40, 1.0,
                Escape.Search.DEFAULTS, 0, 0.031_25, 4.0, 400, 0.25, 3);
    }

    private static float loss(double apart, double tipA, double tipB, double wavelength) {
        Vec3 a = new Vec3(0.5, GROUND + tipA, 0.5), b = new Vec3(apart + 0.5, GROUND + tipB, 0.5);
        return PathTrace.lossDb(FLAT, LOSS, a, b, settings(), Float.POSITIVE_INFINITY,
                new BuildingTrace.Budget(Integer.MAX_VALUE), null, null, 300_000_000.0 / wavelength / 1e6,
                wavelength);
    }

    private static double horizonApart(double tip) {
        double near = 10, far = 20_000;
        for (int step = 0; step < 40; step++) {
            double middle = (near + far) / 2;
            if (loss(middle, tip, tip, FM_WAVELENGTH) < 1f) near = middle;
            else far = middle;
        }
        return near;
    }

    @GameTest(template = "empty")
    public static void theGroundCurvesAwayLikeASmallPlanet(GameTestHelper helper) {
        check(helper, TerrainProfile.bulge(0, 2000) == 0.0, "no bulge at the ends");
        check(helper, Math.abs(TerrainProfile.bulge(1000, 2000) - 50.0) < 1e-9, "50 blocks of bulge halfway across 2 km");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void standardMastsSeeEachOtherAcrossAStandardHop(GameTestHelper helper) {
        double apart = horizonApart(32);
        check(helper, apart >= 1_400 && apart <= 2_000,
                "two 32 block masts on flat ground see each other up to 1.4-2 km apart: " + Math.round(apart));
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void nothingBuiltOnAnyMountainSeesAcrossTheWorld(GameTestHelper helper) {
        double highest = 320 - GROUND;
        double apart = horizonApart(highest);
        check(helper, apart < SignalModel.MOST_A_HOP_MAY_REACH / 2,
                "even tips at the build limit lose sight of each other by " + Math.round(apart) + " blocks");
        check(helper, loss(SignalModel.MOST_A_HOP_MAY_REACH, highest, highest, FM_WAVELENGTH)
                        >= SignalModel.DEFAULT_OBSTRUCTION_RANGE_DB,
                "and across the whole world the ground is in the way");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void groundNobodyHasLoadedStillCurvesAway(GameTestHelper helper) {
        BlockSource unknown = new BlockSource() {
            @Override
            public BlockState get(int x, int y, int z) {
                return x > 50 && x < 14_950 ? null : y < GROUND ? STONE : BlockSource.AIR;
            }

            @Override
            public int surface(int x, int z) {
                return x > 50 && x < 14_950 ? BlockSource.UNKNOWN : GROUND;
            }
        };
        Vec3 a = new Vec3(0.5, 320, 0.5), b = new Vec3(SignalModel.MOST_A_HOP_MAY_REACH + 0.5, 320, 0.5);
        float loss = PathTrace.lossDb(unknown, LOSS, a, b, settings(), Float.POSITIVE_INFINITY,
                new BuildingTrace.Budget(Integer.MAX_VALUE), null, null, 98.0, FM_WAVELENGTH);
        check(helper, loss >= SignalModel.DEFAULT_OBSTRUCTION_RANGE_DB,
                "two build limit tips over unexplored land still cannot see across the world: " + loss);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theMediumWaveIsNotCutByTheHorizon(GameTestHelper helper) {
        check(helper, loss(5_000, 32, 32, AM_WAVELENGTH) == 0f, "AM follows the ground instead of the horizon");
        helper.succeed();
    }
}

package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.radio.Frequency;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.signal.BlockLoss;
import dev.openchannel.signal.BlockSource;
import dev.openchannel.signal.BuildingTrace;
import dev.openchannel.signal.Escape;
import dev.openchannel.signal.PathLossCache;
import dev.openchannel.signal.PathTrace;
import dev.openchannel.signal.RadioDoppler;
import dev.openchannel.signal.Reflections;
import dev.openchannel.voice.RadioStatic;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Arrays;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PhysicsTests {
    private static final BlockLoss LOSS = new BlockLoss(BlockLoss.Materials.DEFAULTS);
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();

    private static boolean near(double actual, double expected, double tolerance) {
        return Math.abs(actual - expected) <= tolerance;
    }

    private static PathLossCache.Settings settings(boolean ground, boolean building) {
        return new PathLossCache.Settings(24, 8, 3.0, 8, 3, 512, 100_000, 40, 1.0,
                Escape.Search.DEFAULTS, 30.0, 0.031_25, 4.0, 400, 0.25, 3, ground, building);
    }

    private static final BlockSource FLAT_GROUND = new BlockSource() {
        @Override
        public BlockState get(int x, int y, int z) {
            return y < 0 ? STONE : AIR;
        }

        @Override
        public int surface(int x, int z) {
            return 0;
        }
    };

    private static final BlockSource WALL = new BlockSource() {
        @Override
        public BlockState get(int x, int y, int z) {
            if (z == 8 && x >= 0 && x <= 20 && y >= 0 && y <= 10) return STONE;
            if (x == 10 && z >= -1 && z <= 1 && y >= 0 && y <= 10) return STONE;
            return y < 0 ? STONE : AIR;
        }

        @Override
        public int surface(int x, int z) {
            return 0;
        }
    };

    @GameTest(template = "empty")
    public static void frequencySetsWavelengthAndDoppler(GameTestHelper helper) {
        Frequency fm = Frequency.ofHundredths(10_000); // 100.00
        Frequency ghz = Frequency.ofHundredths(1_000_000); // 10000.00 MHz
        check(helper, near(fm.megahertz(), 100.0, 1e-9), "hundredths are hundredths of MHz");
        check(helper, near(fm.wavelengthBlocks(), 2.99792458, 1e-6), "100 MHz has a 3-block wavelength");
        check(helper, near(ghz.wavelengthBlocks(), 0.0299792458, 1e-9), "10 GHz has a much shorter wavelength");
        check(helper, ghz.wavelengthBlocks() < fm.wavelengthBlocks(), "higher frequency is a shorter wavelength");

        Vec3 at = Vec3.ZERO;
        double shift = RadioDoppler.shiftHz(fm, at, Vec3.ZERO, new Vec3(100, 0, 0), new Vec3(100, 0, 0));
        check(helper, near(shift, -33.356, 0.02), "100 m/s at 100 MHz shifts about 33 Hz: " + shift);
        float pitch = RadioDoppler.audioPitch(at, Vec3.ZERO, new Vec3(100, 0, 0), new Vec3(100, 0, 0), 100_000);
        check(helper, pitch < 1f && near(pitch, 0.9666, 0.001), "audio pitch is exaggerated but follows the sign: " + pitch);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void materialLossDependsOnFrequency(GameTestHelper helper) {
        check(helper, near(LOSS.lossPerBlock(STONE, 100.0), 8.0, 1e-5), "100 MHz keeps the configured stone loss");
        float low = LOSS.lossPerBlock(STONE, 10.0);
        float high = LOSS.lossPerBlock(STONE, 1_000.0);
        check(helper, low < 8f && high > 8f, "stone gets cheaper below 100 MHz and dearer above: " + low + " / " + high);
        check(helper, LOSS.lossPerBlock(Blocks.WATER.defaultBlockState(), 1_000.0)
                        > LOSS.lossPerBlock(Blocks.WATER.defaultBlockState(), 100.0),
                "water is strongly frequency dependent");
        check(helper, LOSS.lossPerBlock(Blocks.WATER.defaultBlockState(), 1_000.0)
                        > LOSS.lossPerBlock(STONE, 1_000.0),
                "water is still much lossier than stone");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void groundReflectionNeedsTheBounceSwitch(GameTestHelper helper) {
        Vec3 a = new Vec3(0.5, 1.5, 0.5), b = new Vec3(100.5, 1.5, 0.5);
        BuildingTrace.Budget budget = new BuildingTrace.Budget(Integer.MAX_VALUE);
        float direct = 0.0f;
        float off = Reflections.effectiveLoss(FLAT_GROUND, LOSS, a, b, 100.0,
                Frequency.ofHundredths(10_000).wavelengthBlocks(), direct, settings(false, false), budget);
        float on = Reflections.effectiveLoss(FLAT_GROUND, LOSS, a, b, 100.0,
                Frequency.ofHundredths(10_000).wavelengthBlocks(), direct, settings(true, false), budget);
        check(helper, off == direct, "with the switch off the loss is untouched");
        check(helper, on > 0.1f && on < 20f, "flat ground produces a two-ray fade: " + on);
        helper.succeed();
    }

    private static final int ROOF_Y = 51;

    private static BlockSource tower(boolean roofed) {
        BlockState lattice = ModBlocks.TEST_LATTICE.get().defaultBlockState();
        return new BlockSource() {
            private boolean underRoof(int x, int z) {
                return roofed && Math.abs(x) <= 2 && Math.abs(z) <= 2;
            }

            @Override
            public BlockState get(int x, int y, int z) {
                if (y < 0) return STONE;
                if (y == ROOF_Y && underRoof(x, z)) return Blocks.OAK_PLANKS.defaultBlockState();
                return x == 0 && z == 0 && y < 50 ? lattice : AIR;
            }

            @Override
            public int surface(int x, int z) {
                if (underRoof(x, z)) return ROOF_Y + 1;
                return x == 0 && z == 0 ? 50 : 0;
            }
        };
    }

    private static float towerLoss(BlockSource blocks, double distance, BuildingTrace.Budget budget) {
        Vec3 radio = new Vec3(0.5, 1.62, distance), tip = new Vec3(0.5, 49.5, 0.5);
        PathLossCache.Settings on = settings(true, true);
        double wavelength = Frequency.ofHundredths(10_000).wavelengthBlocks();
        float direct = PathTrace.lossDb(blocks, LOSS, radio, tip, on, 41f, budget, null, null, 100.0, wavelength);
        return Reflections.effectiveLoss(blocks, LOSS, radio, tip, 100.0, wavelength, direct, on, budget);
    }

    @GameTest(template = "empty")
    public static void aRoofOverTheTowerKeepsTheGroundLoss(GameTestHelper helper) {
        for (double distance : new double[]{300, 500, 700, 1000}) {
            float open = towerLoss(tower(false), distance, new BuildingTrace.Budget(Integer.MAX_VALUE));
            BuildingTrace.Budget budget = new BuildingTrace.Budget(PathLossCache.Settings.DEFAULTS.readBudget());
            float roofed = towerLoss(tower(true), distance, budget);
            check(helper, open > 0.5f, "the ground costs something at " + distance + ": " + open);
            check(helper, budget.exhausted(), "the roof uses up the budget: " + budget.reads());
            check(helper, near(roofed, open, 0.01),
                    "a roof does not make the signal stronger at " + distance + ": " + roofed + " / " + open);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theGroundLossIsCheapWithoutABudget(GameTestHelper helper) {
        for (double distance : new double[]{100, 1000, 5000}) {
            BuildingTrace.Budget spent = new BuildingTrace.Budget(0);
            Vec3 radio = new Vec3(0.5, 1.62, distance), tip = new Vec3(0.5, 49.5, 0.5);
            Reflections.effectiveLoss(tower(false), LOSS, radio, tip, 100.0,
                    Frequency.ofHundredths(10_000).wavelengthBlocks(), 5f, settings(true, true), spent);
            check(helper, spent.reads() > 0 && spent.reads() <= PathLossCache.Settings.DEFAULTS.readBudget() / 20,
                    "the ground goes over the budget by little: " + spent.reads());
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void wallBounceReachesAroundAnObstacle(GameTestHelper helper) {
        Vec3 a = new Vec3(0.5, 1.5, 0.5), b = new Vec3(20.5, 1.5, 0.5);
        float blocked = 100f;
        float loss = Reflections.effectiveLoss(WALL, LOSS, a, b, 100.0,
                Frequency.ofHundredths(10_000).wavelengthBlocks(), blocked, settings(false, true),
                new BuildingTrace.Budget(Integer.MAX_VALUE));
        check(helper, loss < blocked * 0.5f, "a wall bounce is much cheaper than a dead direct path: " + loss);
        check(helper, loss > 0f && loss < 40f, "the bounce still has a real cost: " + loss);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void audioPitchResamplesWithoutChangingLength(GameTestHelper helper) {
        short[] voice = new short[960];
        Arrays.fill(voice, (short) 10_000);
        short[] shifted = RadioStatic.apply(voice, 1f, 1f, 1.05f);
        check(helper, shifted.length == voice.length, "a pitch shift never changes the packet length");
        check(helper, !Arrays.equals(voice, shifted), "unity quality still allows a pitch shift");
        check(helper, RadioStatic.apply(voice, 1f, 1f, 1f) == voice, "unity pitch and quality is still untouched");
        helper.succeed();
    }
}

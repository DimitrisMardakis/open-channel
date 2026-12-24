package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.RadioNetwork.RadioDevice;
import dev.openchannel.radio.RadioNetwork.Snapshot;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.signal.BlockLoss;
import dev.openchannel.signal.BlockSource;
import dev.openchannel.signal.Escape;
import dev.openchannel.signal.BuildingTrace;
import dev.openchannel.signal.PathLossCache;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.voice.AudioRouting;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BuildingTests {
    private static final BlockLoss LOSS = new BlockLoss(BlockLoss.Materials.DEFAULTS);
    private static final Frequency F = Frequency.ofHundredths(9835);
    private static final SignalModel MODEL = SignalModel.forRange(256, 12);
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();

    private static boolean near(double actual, double expected, double tolerance) {
        return Math.abs(actual - expected) <= tolerance;
    }

    private static final double FAN = 8;

    private static float trace(BlockSource blocks, Vec3 a, Vec3 b) {
        return BuildingTrace.lossDb(blocks, LOSS, a, b, 24, FAN, new BuildingTrace.Budget(Integer.MAX_VALUE));
    }

    @GameTest(template = "empty")
    public static void blocksCostWhatTheirMaterialCosts(GameTestHelper helper) {
        check(helper, LOSS.lossPerBlock(Blocks.AIR.defaultBlockState()) == 0f, "air is free");
        check(helper, LOSS.lossPerBlock(STONE) == 8f, "stone counts as solid");
        check(helper, LOSS.lossPerBlock(Blocks.DIRT.defaultBlockState()) == 8f, "so does dirt");
        check(helper, LOSS.lossPerBlock(Blocks.GLASS.defaultBlockState()) == 2f, "glass is light");
        check(helper, LOSS.lossPerBlock(Blocks.OAK_LEAVES.defaultBlockState()) == 2f, "leaves are light");
        check(helper, LOSS.lossPerBlock(Blocks.WHITE_WOOL.defaultBlockState()) == 2f, "wool is light");
        check(helper, LOSS.lossPerBlock(Blocks.OAK_PLANKS.defaultBlockState()) == 4f, "planks are wood");
        check(helper, LOSS.lossPerBlock(Blocks.IRON_BLOCK.defaultBlockState()) == 30f, "iron is metal");
        check(helper, LOSS.lossPerBlock(Blocks.CUT_COPPER.defaultBlockState()) == 30f, "untagged copper: metal by its sound");
        check(helper, LOSS.lossPerBlock(Blocks.WATER.defaultBlockState()) == 10f, "water");
        check(helper, LOSS.lossPerBlock(Blocks.SHORT_GRASS.defaultBlockState()) == 0f, "grass you walk through is free");
        check(helper, LOSS.lossPerBlock(ModBlocks.RADIO.get().defaultBlockState()) == 0f, "radios never block radios");
        check(helper, LOSS.lossPerBlock(ModBlocks.SECTOR_PANEL.get().defaultBlockState()) == 0f,
                "a sector panel does not block the tower it hangs on");
        check(helper, LOSS.lossPerBlock(ModBlocks.FM_DIPOLE.get().defaultBlockState()) == 0f, "and neither does a dipole");
        check(helper, LOSS.lossPerBlock(ModBlocks.COLLINEAR.get().defaultBlockState()) == 0f, "or a collinear");

        BlockState slab = Blocks.STONE_SLAB.defaultBlockState();
        check(helper, LOSS.lossPerBlock(slab) == 8f, "a slab is stone where the line passes through it");
        check(helper, LOSS.lossPerBlock(slab.setValue(SlabBlock.WATERLOGGED, true)) == 10f, "a waterlogged slab: water");
        check(helper, LOSS.lossPerBlock(Blocks.OAK_DOOR.defaultBlockState()) == 4f, "a door is a full panel of wood");
        check(helper, LOSS.lossPerBlock(Blocks.GLASS_PANE.defaultBlockState()) == 2f, "a pane is a window");
        check(helper, LOSS.lossPerBlock(Blocks.IRON_BARS.defaultBlockState()) == 30f, "iron bars are metal mesh");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void wallsCostByWhatTheLineCrosses(GameTestHelper helper) {
        BlockSource stoneWall = (x, y, z) -> x == 5 ? STONE : BlockSource.AIR;
        Vec3 a = new Vec3(0.5, 0.5, 0.5);
        check(helper, near(trace(stoneWall, a, new Vec3(10.5, 0.5, 0.5)), 8, 0.01), "straight through one block: 8 dB");
        check(helper, near(trace(stoneWall, a, new Vec3(10.5, 0.5, 10.5)), 8 * Math.sqrt(2), 0.01),
                "through it at 45 degrees: a longer path, more loss");

        BlockSource window = (x, y, z) -> x == 5 ? Blocks.GLASS.defaultBlockState() : BlockSource.AIR;
        check(helper, near(trace(window, a, new Vec3(10.5, 0.5, 0.5)), 2, 0.01), "a window costs little");

        BlockSource buriedEnds = (x, y, z) -> x == 5 || (y == 0 && z == 0 && (x == 0 || x == 10)) ? STONE : BlockSource.AIR;
        check(helper, near(trace(buriedEnds, a, new Vec3(10.5, 0.5, 0.5)), 8, 0.01), "the radios' own blocks never count");

        BlockState closedDoor = Blocks.OAK_DOOR.defaultBlockState();
        BlockState openDoor = closedDoor.setValue(BlockStateProperties.OPEN, true);
        Vec3 beyondDoor = new Vec3(0.5, 0.5, 10.5);
        float closed = trace((x, y, z) -> z == 5 ? closedDoor : BlockSource.AIR, a, beyondDoor);
        check(helper, near(closed, 4, 0.01), "a closed wooden door: one panel of wood, " + closed);
        BlockSource bars = (x, y, z) -> z == 5 ? Blocks.IRON_BARS.defaultBlockState() : BlockSource.AIR;
        check(helper, near(trace(bars, a, beyondDoor), 30, 0.01), "a wall of iron bars blocks like solid metal");
        check(helper, trace((x, y, z) -> z == 5 ? openDoor : BlockSource.AIR, a, beyondDoor) == 0f,
                "an open door swings out of the way and lets it through");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void openingsNearTheLineLetSomeSignalThrough(GameTestHelper helper) {
        Vec3 inside = new Vec3(0.5, 0.5, 3.5);
        Vec3 outside = new Vec3(0.5, 0.5, 12.5);
        BlockState glass = Blocks.GLASS.defaultBlockState();
        BlockState iron = Blocks.IRON_BLOCK.defaultBlockState();

        BlockSource wall = (x, y, z) -> z == 5 ? STONE : BlockSource.AIR;
        float plain = trace(wall, inside, outside);
        check(helper, near(plain, 8, 0.01), "a plain stone wall: 8 dB whichever line crosses it, " + plain);

        float onLine = trace((x, y, z) -> z == 5 ? (x == 0 && y == 0 ? glass : STONE) : BlockSource.AIR, inside, outside);
        check(helper, near(onLine, 3.55, 0.1), "a window on the line: mostly through the glass, " + onLine);

        float beside = trace((x, y, z) -> z == 5 ? (x == 1 && y == 0 ? glass : STONE) : BlockSource.AIR, inside, outside);
        check(helper, near(beside, 6.87, 0.1), "a window beside the line helps a little, " + beside);
        float above = trace((x, y, z) -> z == 5 ? (x == 0 && y == 1 ? glass : STONE) : BlockSource.AIR, inside, outside);
        check(helper, near(above, beside, 0.01), "the same above the line, " + above);

        float far = trace((x, y, z) -> z == 5 ? (x == 2 && y == 0 ? glass : STONE) : BlockSource.AIR, inside, outside);
        check(helper, near(far, 8, 0.01), "a window two blocks off does not help, " + far);
        check(helper, onLine < beside && beside < plain, "closer windows help more: a gradual change");

        float pillar = trace((x, y, z) -> x == 0 && y == 0 && z == 5 ? iron : BlockSource.AIR, inside, outside);
        check(helper, pillar > 3 && pillar < 5, "a lone iron block casts only a small shadow, " + pillar);
        float sheet = trace((x, y, z) -> Math.max(Math.abs(x), Math.abs(y)) <= 2 && z == 5 ? iron : BlockSource.AIR,
                inside, outside);
        check(helper, near(sheet, 30, 0.01), "a sheet of iron blocks, " + sheet);

        float straightOnly = BuildingTrace.lossDb((x, y, z) -> z == 5 ? (x == 1 && y == 0 ? glass : STONE)
                : BlockSource.AIR, LOSS, inside, outside, 24, 0, new BuildingTrace.Budget(Integer.MAX_VALUE));
        check(helper, near(straightOnly, 8, 0.01), "fanBlocks 0: just the straight line");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void onlyBlocksNearEachEndAreChecked(GameTestHelper helper) {
        BlockSource solid = (x, y, z) -> STONE;
        Vec3 a = new Vec3(0.5, 0.5, 0.5);
        BuildingTrace.Budget budget = new BuildingTrace.Budget(Integer.MAX_VALUE);
        float far = BuildingTrace.lossDb(solid, LOSS, a, new Vec3(100.5, 0.5, 0.5), 24, FAN, budget);
        check(helper, near(far, 8 * 47, 0.05), "24 blocks from each end minus the radios' own half blocks: " + far);
        check(helper, budget.reads() <= 200, "the fan gives up quickly in solid rock: " + budget.reads() + " reads");

        BuildingTrace.Budget capped = new BuildingTrace.Budget(Integer.MAX_VALUE);
        float dead = BuildingTrace.lossDb(solid, LOSS, a, new Vec3(100.5, 0.5, 0.5), 24, FAN, 50f, capped);
        check(helper, dead >= 50f && capped.reads() < budget.reads(), "once the link is dead, tracing stops early: "
                + capped.reads() + " reads");

        float close = trace(solid, a, new Vec3(30.5, 0.5, 0.5));
        check(helper, near(close, 8 * 29, 0.05), "a short link is checked end to end: " + close);
        check(helper, BuildingTrace.lossDb(solid, LOSS, a, new Vec3(30.5, 0.5, 0.5), 0, FAN,
                new BuildingTrace.Budget(10)) == 0f, "trace length 0 turns it off");

        BuildingTrace.Budget unloaded = new BuildingTrace.Budget(Integer.MAX_VALUE);
        check(helper, BuildingTrace.lossDb((x, y, z) -> null, LOSS, a, new Vec3(30.5, 0.5, 0.5), 24, FAN, unloaded) == 0f,
                "unloaded chunks cost nothing and are never loaded");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void realBlocksInTheWorldAreTraced(GameTestHelper helper) {
        Vec3 a = helper.absoluteVec(new Vec3(0.5, 1.5, 1.5));
        Vec3 b = helper.absoluteVec(new Vec3(2.5, 1.5, 1.5));
        ServerLevel level = helper.getLevel();
        check(helper, trace(BlockSource.of(level), a, b) == 0f, "open air between them");
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.IRON_BLOCK);
        check(helper, near(trace(BlockSource.of(level), a, b), 30, 0.01), "an iron block between radios 2 blocks apart");
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.OAK_PLANKS);
        check(helper, near(trace(BlockSource.of(level), a, b), 4, 0.01), "swapped for planks");
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.GLASS);
        check(helper, near(trace(BlockSource.of(level), a, b), 2, 0.01), "swapped for glass");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void buildingLossWeakensTheSignal(GameTestHelper helper) {
        UUID speaker = UUID.randomUUID(), listener = UUID.randomUUID();
        List<RadioDevice> devices = List.of(
                new RadioDevice(UUID.randomUUID(), speaker, Level.OVERWORLD, new Vec3(0, 64, 0), F, true, true),
                new RadioDevice(UUID.randomUUID(), listener, Level.OVERWORLD, new Vec3(64, 64, 0), F, true, true));
        float open = AudioRouting.plan(Snapshot.of(devices, List.of(), MODEL), speaker, 48).inEar().get(listener);
        float walled = AudioRouting.plan(Snapshot.of(devices, List.of(), MODEL, (x, y) -> 6f), speaker, 48)
                .inEar().get(listener);
        float thicker = AudioRouting.plan(Snapshot.of(devices, List.of(), MODEL, (x, y) -> 20f), speaker, 48)
                .inEar().get(listener);
        check(helper, open == 1f, "64 blocks on open ground: clear");
        check(helper, near(walled, 0.85, 0.01), "6 dB of walls: a little static, " + walled);
        check(helper, near(thicker, 0.5, 0.01), "20 dB of them: half quality, " + thicker);
        check(helper, AudioRouting.plan(Snapshot.of(devices, List.of(), MODEL, (x, y) -> 100f), speaker, 48).isEmpty(),
                "a bunker cuts it off");
        helper.succeed();
    }

    private static final PathLossCache.Settings ROOMY = new PathLossCache.Settings(24, FAN, 3.0, 8, 3, 512,
            100_000, 40, 1.0, Escape.Search.DEFAULTS, 0, 0.031_25, 4.0, 400, 0.25, 3);

    private static RadioDevice set(double x, double gainDb) {
        return new RadioDevice(UUID.randomUUID(), UUID.randomUUID(), Level.OVERWORLD, new Vec3(x, 64, 0), F,
                true, true, gainDb);
    }

    private static PathLossCache.Stats weigh(List<RadioDevice> devices) {
        return new PathLossCache().update(Snapshot.of(devices, List.of(), MODEL), d -> (x, y, z) -> Blocks.AIR.defaultBlockState(), LOSS,
                ROOMY, id -> false, 0);
    }

    @GameTest(template = "empty")
    public static void sealingARoomIsFeltOnTheNextTick(GameTestHelper helper) {
        java.util.Set<BlockPos> walls = new java.util.HashSet<>();
        BlockSource world = new BlockSource() {
            @Override
            public BlockState get(int x, int y, int z) {
                return walls.contains(new BlockPos(x, y, z)) ? Blocks.IRON_BLOCK.defaultBlockState() : AIR;
            }

            @Override
            public int surface(int x, int z) {
                return walls.contains(new BlockPos(x, 68, z)) ? 69 : NO_SURFACE;
            }
        };
        RadioDevice inside = new RadioDevice(UUID.randomUUID(), UUID.randomUUID(), Level.OVERWORLD,
                new Vec3(0.5, 65.5, 0.5), Frequency.ofHundredths(5000), true, true);
        dev.openchannel.signal.Antenna mast = Checks.fmMast(UUID.randomUUID(),
                Level.OVERWORLD, new Vec3(200, 64, 0), 10, Set.of(Frequency.ofHundredths(5000)), false);
        dev.openchannel.signal.Relay relay = new dev.openchannel.signal.Relay(List.of(mast), Level.OVERWORLD, MODEL,
                dev.openchannel.signal.PathLosses.NONE, dev.openchannel.signal.Relay.Settings.DEFAULTS);
        Snapshot snapshot = Snapshot.of(List.of(inside), List.of(), MODEL)
                .withRelays(java.util.Map.of(Level.OVERWORLD, relay));
        PathLossCache cache = new PathLossCache();
        PathLossCache.Settings settings = PathLossCache.Settings.DEFAULTS;
        cache.update(snapshot, d -> world, LOSS, settings, id -> false, 0);
        check(helper, cache.coverLossDb(inside) == 0f, "in the open, no cover: " + cache.coverLossDb(inside));
        check(helper, cache.entryLossDb(inside, mast) == 0f, "and nothing between it and the tower: "
                + cache.entryLossDb(inside, mast));

        for (int x = -2; x <= 2; x++) {
            for (int y = 63; y <= 68; y++) {
                for (int z = -2; z <= 2; z++) {
                    if (Math.abs(x) == 2 || Math.abs(z) == 2 || y == 63 || y == 68) walls.add(new BlockPos(x, y, z));
                }
            }
        }
        cache.blockChanged(2, 65, 0, settings);
        cache.update(snapshot, d -> world, LOSS, settings, id -> false, 1);
        check(helper, cache.coverLossDb(inside) >= 30f, "sealed in iron, felt on the very next tick: "
                + cache.coverLossDb(inside));
        check(helper, cache.entryLossDb(inside, mast) >= 25f, "and so does the link to the tower, which is what is heard: "
                + cache.entryLossDb(inside, mast));
        float sealed = cache.entryLossDb(inside, mast);

        walls.remove(new BlockPos(2, 65, 0));
        cache.blockChanged(2, 65, 0, settings);
        cache.update(snapshot, d -> world, LOSS, settings, id -> false, 2);
        check(helper, cache.coverLossDb(inside) < 30f, "and a block knocked out is felt as quickly: "
                + cache.coverLossDb(inside));
        check(helper, cache.entryLossDb(inside, mast) < sealed, "on the link to the tower too: "
                + cache.entryLossDb(inside, mast) + " against " + sealed);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void walkingIntoASealedRoomIsFeltAtOnceHoweverFarTheTower(GameTestHelper helper) {
        BlockSource world = new BlockSource() {
            private boolean room(int x, int y, int z) {
                if (Math.abs(x) > 2 || Math.abs(z) > 2 || y < 63 || y > 68) return false;
                return Math.abs(x) == 2 || Math.abs(z) == 2 || y == 63 || y == 68;
            }

            @Override
            public BlockState get(int x, int y, int z) {
                return room(x, y, z) ? Blocks.IRON_BLOCK.defaultBlockState() : AIR;
            }

            @Override
            public int surface(int x, int z) {
                return room(x, 68, z) ? 69 : NO_SURFACE;
            }
        };
        Vec3 out = new Vec3(0.5, 65.5, 3.5), in = new Vec3(0.5, 65.5, 0.5);
        for (int away : new int[]{30, 100, 200, 320, 1000, 2000}) {
            dev.openchannel.signal.Antenna mast = Checks.fmMast(UUID.randomUUID(),
                    Level.OVERWORLD, new Vec3(away, 64, 0), 48, Set.of(F), false);
            dev.openchannel.signal.Relay relay = new dev.openchannel.signal.Relay(List.of(mast), Level.OVERWORLD, MODEL,
                    dev.openchannel.signal.PathLosses.NONE, dev.openchannel.signal.Relay.Settings.DEFAULTS);
            UUID id = UUID.randomUUID(), holder = UUID.randomUUID();
            PathLossCache cache = new PathLossCache();
            float[] heard = new float[3];
            for (int tick = 0; tick < 3; tick++) {
                RadioDevice radio = new RadioDevice(id, holder, Level.OVERWORLD, tick == 1 ? in : out, F, true, true);
                cache.update(Snapshot.of(List.of(radio), List.of(), MODEL)
                                .withRelays(java.util.Map.of(Level.OVERWORLD, relay)), d -> world, LOSS,
                        PathLossCache.Settings.DEFAULTS, one -> false, tick);
                heard[tick] = cache.entryLossDb(radio, mast);
            }
            check(helper, heard[1] >= heard[0] + 25f, away + " blocks away, walking in is felt at once: "
                    + heard[0] + " then " + heard[1]);
            check(helper, heard[2] <= heard[0] + 1f, away + " blocks away, and so is walking out: " + heard[2]);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aLoudSetIsHeardWhereTheSquaresWouldNotLook(GameTestHelper helper) {
        double twoDoublings = 4 * SignalModel.DEFAULT_CLEAR_MARGIN_DB;
        check(helper, weigh(List.of(set(0, 0), set(1000, 0))).links() == 0,
                "two plain sets a kilometre apart hear nothing, as they always did");
        check(helper, weigh(List.of(set(0, 12.04), set(1000, 12.04))).links() == 1,
                "two worth a doubling each do hear each other");
        check(helper, weigh(List.of(set(0, 0), set(1000, 24.08))).links() == 1,
                "and so does a plain set against one worth two doublings: it is the sum that counts");
        check(helper, weigh(List.of(set(1000, 24.08), set(0, 0))).links() == 1,
                "whichever order they come in");
        check(helper, weigh(List.of(set(0, 0), set(1000, twoDoublings))).links() == 1, "sanity, both ways round");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void oneLoudSetDoesNotMakeTheWholeCrowdDearer(GameTestHelper helper) {
        int crowd = 200;
        List<RadioDevice> plain = new ArrayList<>();
        for (int i = 0; i < crowd; i++) plain.add(set(i * 250.0, 0));
        List<RadioDevice> andOneLoud = new ArrayList<>(plain);
        andOneLoud.add(set(crowd * 125.0, 36.0));

        int alone = weigh(plain).checked();
        int withLoud = weigh(andOneLoud).checked();
        helper.getLevel().getServer().sendSystemMessage(net.minecraft.network.chat.Component.literal(
                crowd + " plain sets weigh " + alone + " pairs; with one loud one, " + withLoud
                        + "; every pair would be " + (crowd + 1) * crowd / 2));

        check(helper, alone < crowd * 4, "the squares prune the crowd to a handful each: " + alone);
        check(helper, withLoud - alone <= crowd, "and the loud one adds at most the crowd itself: "
                + (withLoud - alone));
        check(helper, withLoud < (crowd + 1) * crowd / 8,
                "which is nothing like weighing every pair: " + withLoud + " against " + (crowd + 1) * crowd / 2);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void cacheTracesSpeakersFirstWithinItsBudget(GameTestHelper helper) {
        UUID speaker = UUID.randomUUID();
        List<RadioDevice> devices = new ArrayList<>();
        devices.add(new RadioDevice(UUID.randomUUID(), speaker, Level.OVERWORLD, new Vec3(0.5, 0.5, 0.5), F, true, true));
        for (int i = 1; i <= 9; i++) {
            devices.add(new RadioDevice(UUID.randomUUID(), UUID.randomUUID(), Level.OVERWORLD,
                    new Vec3(0.5, 0.5, 0.5 + i * 4), F, true, true));
        }
        BlockSource solid = (x, y, z) -> STONE;
        PathLossCache cache = new PathLossCache();
        PathLossCache.Settings tight = new PathLossCache.Settings(24, FAN, 3.0, 8, 3, 512, 150, 40, 1.0,
                Escape.Search.DEFAULTS, 0, 0.031_25, 4.0, 400, 0.25, 3);
        Set<UUID> speaking = Set.of(speaker);
        Snapshot snapshot = Snapshot.of(devices, List.of(), MODEL);

        PathLossCache.Stats first = cache.update(snapshot, d -> solid, LOSS, tight, speaking::contains, 0);
        check(helper, first.links() == 45, "10 radios, 45 links: " + first.links());
        check(helper, first.traced() > 0 && first.waiting() > 0, "the budget runs out on the first tick: " + first);
        RadioDevice talker = devices.get(0);
        check(helper, cache.lossDb(talker, devices.get(1)) > 0f, "the speaker's links go first");
        check(helper, cache.lossDb(devices.get(8), devices.get(9)) == 0f, "the others wait");

        long tick = 1;
        while (cache.update(snapshot, d -> solid, LOSS, tight, speaking::contains, tick).waiting() > 0 && tick < 200) tick++;
        check(helper, tick < 200, "everything gets traced within a few seconds");
        check(helper, cache.lossDb(devices.get(8), devices.get(9)) > 0f, "including the quiet ones");

        PathLossCache.Settings roomy = new PathLossCache.Settings(24, FAN, 3.0, 8, 3, 512, 100_000, 40, 1.0,
                Escape.Search.DEFAULTS, 0, 0.031_25, 4.0, 400, 0.25, 3);
        check(helper, cache.update(snapshot, d -> solid, LOSS, roomy, speaking::contains, ++tick).traced() == 0,
                "nothing moved, nothing aged: nothing to do");

        List<RadioDevice> moved = new ArrayList<>(devices);
        RadioDevice last = devices.get(9);
        moved.set(9, last.at(last.position().add(2, 0, 0)));
        PathLossCache.Stats afterMove = cache.update(Snapshot.of(moved, List.of(), MODEL), d -> solid, LOSS, roomy,
                speaking::contains, ++tick);
        check(helper, afterMove.traced() == 9, "one radio moved: only its 9 links are traced again, " + afterMove);

        check(helper, roomy.maxAgeFor(10) == roomy.maxAgeTicks(), "a short link: the plain refresh");
        check(helper, roomy.maxAgeFor(256) > roomy.maxAgeTicks() * 4, "a 256-block link waits much longer: "
                + roomy.maxAgeFor(256));
        check(helper, roomy.maxAgeFor(100_000) <= roomy.ageCapTicks(), "but never longer than the cap");
        check(helper, near(roomy.moveBlocksFor(20), 1.0, 0.001), "a short link re-traces on a block of movement");
        check(helper, roomy.moveBlocksFor(256) > 3.9, "a long one wants real movement: " + roomy.moveBlocksFor(256));
        check(helper, roomy.moveBlocksFor(100_000) <= roomy.moveCapBlocks(), "but never more than the cap");

        PathLossCache.Stats aged = cache.update(Snapshot.of(moved, List.of(), MODEL), d -> solid, LOSS, roomy,
                speaking::contains, tick + 60);
        check(helper, aged.traced() == 45, "and in the end every link is checked again: " + aged.traced());
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void quietLinksOnlyGetASliceOfTheBudget(GameTestHelper helper) {
        List<RadioDevice> devices = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            devices.add(new RadioDevice(UUID.randomUUID(), UUID.randomUUID(), Level.OVERWORLD,
                    new Vec3(0.5, 0.5, 0.5 + i * 3), F, true, true));
        }
        BlockSource solid = (x, y, z) -> STONE;
        PathLossCache.Settings settings = new PathLossCache.Settings(24, FAN, 3.0, 8, 3, 512, 1_000, 40, 1.0,
                Escape.Search.DEFAULTS, 0, 0.031_25, 4.0, 400, 0.25, 3);
        Snapshot snapshot = Snapshot.of(devices, List.of(), MODEL);

        PathLossCache cache = new PathLossCache();
        PathLossCache.Stats quiet = cache.update(snapshot, d -> solid, LOSS, settings, id -> false, 0);
        check(helper, quiet.reads() <= 250 + 200, "nobody speaking: a slice of the budget, " + quiet.reads()
                + " reads of 1000");
        check(helper, quiet.waiting() > 0, "the rest wait their turn: " + quiet.waiting());

        PathLossCache busy = new PathLossCache();
        PathLossCache.Stats talking = busy.update(snapshot, d -> solid, LOSS, settings,
                id -> id.equals(devices.get(0).holder()), 0);
        check(helper, talking.reads() > quiet.reads(), "somebody speaking: their links get the lot, "
                + talking.reads() + " reads");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void spreadOutRadiosCostLittleToSortThrough(GameTestHelper helper) {
        Random random = new Random(7);
        Bench.Ids ids = new Bench.Ids(7);
        double across = 6_000;
        List<RadioDevice> devices = new ArrayList<>();
        for (int i = 0; i < 300; i++) {
            devices.add(new RadioDevice(ids.next(), ids.next(), Level.OVERWORLD,
                    new Vec3(random.nextDouble() * across - across / 2, 64, random.nextDouble() * across - across / 2),
                    F, true, true));
        }
        BlockSource air = (x, y, z) -> BlockSource.AIR;
        PathLossCache.Settings settings = PathLossCache.Settings.DEFAULTS;
        PathLossCache cache = new PathLossCache();

        int warmUp = 20, ticks = 200;
        long total = 0, worst = 0;
        PathLossCache.Stats last = null;
        Bench.Load load = new Bench.Load();
        for (int tick = 0; tick < warmUp + ticks; tick++) {
            for (int i = 0; i < devices.size(); i++) {
                RadioDevice was = devices.get(i);
                devices.set(i, was.at(
                        was.position().add(random.nextDouble() - 0.5, 0, random.nextDouble() - 0.5)));
            }
            long start = System.nanoTime();
            last = cache.update(Snapshot.of(devices, List.of(), MODEL), d -> air, LOSS, settings, id -> false, tick);
            long elapsed = System.nanoTime() - start;
            load.sample(tick >= warmUp);
            if (tick >= warmUp) {
                total += elapsed;
                worst = Math.max(worst, elapsed);
            }
        }
        double averageMs = total / 1e6 / ticks;
        OpenChannel.LOGGER.info("Spread benchmark: 300 radios over {} blocks square: {} ms per tick on average, "
                        + "{} ms at worst, {} pairs checked a tick for {} links; machine {}",
                (int) across, String.format("%.3f", averageMs), String.format("%.3f", worst / 1e6),
                last.checked(), last.links(), load);
        check(helper, averageMs < load.allowance(1.0),
                "sorting through a spread-out crowd stays cheap: " + averageMs + " ms, machine " + load);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void blocksChangingNearALinkReTraceIt(GameTestHelper helper) {
        List<RadioDevice> devices = List.of(
                new RadioDevice(UUID.randomUUID(), UUID.randomUUID(), Level.OVERWORLD, new Vec3(0.5, 0.5, 0.5), F,
                        true, true),
                new RadioDevice(UUID.randomUUID(), UUID.randomUUID(), Level.OVERWORLD, new Vec3(40.5, 0.5, 0.5), F,
                        true, true));
        BlockSource solid = (x, y, z) -> STONE;
        PathLossCache.Settings roomy = new PathLossCache.Settings(24, FAN, 3.0, 8, 3, 512, 100_000, 40, 1.0,
                Escape.Search.DEFAULTS, 0, 0.031_25, 4.0, 400, 0.25, 3);
        Snapshot snapshot = Snapshot.of(devices, List.of(), MODEL);
        PathLossCache cache = new PathLossCache();

        cache.update(snapshot, d -> solid, LOSS, roomy, id -> false, 0);
        check(helper, cache.update(snapshot, d -> solid, LOSS, roomy, id -> false, 1).traced() == 0,
                "nothing changed, nothing to do");

        cache.blockChanged(5_000, 0, 5_000, roomy);
        check(helper, cache.update(snapshot, d -> solid, LOSS, roomy, id -> false, 2).traced() == 0,
                "a block far from the link: still nothing to do");

        cache.blockChanged(20, 0, 0, roomy);
        check(helper, cache.update(snapshot, d -> solid, LOSS, roomy, id -> false, 3).traced() == 1,
                "a block on the link's path: traced again at once");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void buildingLossStaysCheapForACrowd(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(1, 1, 1));
        ChunkPos centre = new ChunkPos(origin);
        List<ChunkPos> forced = new ArrayList<>();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                ChunkPos chunk = new ChunkPos(centre.x + dx, centre.z + dz);
                if (level.setChunkForced(chunk.x, chunk.z, true)) forced.add(chunk);
            }
        }
        helper.runAfterDelay(40, () -> {
            try {
                runCrowdBenchmark(helper, level, origin);
            } finally {
                forced.forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, false));
            }
        });
    }

    private static void runCrowdBenchmark(GameTestHelper helper, ServerLevel level, BlockPos origin) {
        Random random = new Random(7);
        Bench.Ids ids = new Bench.Ids(7);
        List<RadioDevice> devices = new ArrayList<>();
        for (int i = 0; i < 110; i++) {
            boolean placed = i >= 100;
            Vec3 position = Vec3.atCenterOf(origin).add(random.nextDouble() * 70 - 35, random.nextDouble() * 6,
                    random.nextDouble() * 70 - 35);
            devices.add(new RadioDevice(ids.next(), placed ? null : ids.next(), level.dimension(),
                    position, F, !placed, true));
        }
        int loadedCorners = 0;
        for (RadioDevice device : devices) {
            BlockPos pos = BlockPos.containing(device.position());
            if (level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null) loadedCorners++;
        }
        check(helper, loadedCorners == devices.size(), "the benchmark area is loaded: " + loadedCorners);

        PathLossCache cache = new PathLossCache();
        PathLossCache.Settings settings = PathLossCache.Settings.DEFAULTS;
        Set<UUID> speaking = Set.of(devices.get(0).holder(), devices.get(1).holder());
        int warmUp = 60, ticks = 200;
        long total = 0, worst = 0, reads = 0, traced = 0;
        int waiting = 0, links = 0;
        Bench.Load load = new Bench.Load();
        for (int tick = 0; tick < warmUp + ticks; tick++) {
            for (int i = 0; i < 100; i++) {
                if (random.nextInt(5) != 0) continue;
                RadioDevice d = devices.get(i);
                devices.set(i, d.at(
                        d.position().add(random.nextDouble() * 0.6 - 0.3, 0, random.nextDouble() * 0.6 - 0.3)));
            }
            Snapshot snapshot = Snapshot.of(devices, List.of(), MODEL, cache);
            long start = System.nanoTime();
            PathLossCache.Stats stats = cache.update(snapshot, d -> BlockSource.of(level), LOSS, settings,
                    speaking::contains, tick);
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
        double averageMs = total / 1e6 / ticks;
        OpenChannel.LOGGER.info("Building loss benchmark: {} links on one frequency: {} ms per tick on average, {} ms "
                        + "at worst, {} block reads and {} links traced per tick, {} waiting at the end; machine {}",
                links, String.format("%.3f", averageMs), String.format("%.3f", worst / 1e6), reads / ticks,
                traced / ticks, waiting, load);
        check(helper, reads / ticks <= settings.readBudget() + 200, "the read budget holds: " + reads / ticks);
        check(helper, averageMs < load.allowance(2.0),
                "building loss for a crowd costs under 2 ms per tick: " + averageMs + ", machine " + load);
        helper.succeed();
    }

    @net.minecraft.gametest.framework.GameTest(template = "tall")
    public static void everyBaseStyleHoldsATower(net.minecraft.gametest.framework.GameTestHelper helper) {
        var foot = new net.minecraft.core.BlockPos(1, 1, 1);
        helper.setBlock(foot.above(), dev.openchannel.registry.ModBlocks.TEST_LATTICE.get().defaultBlockState()
                .setValue(dev.openchannel.block.TestLatticeBlock.CABLE, dev.openchannel.block.LatticeCable.HARDLINE));
        for (var one : dev.openchannel.block.BaseStyle.values()) {
            helper.setBlock(foot, dev.openchannel.registry.ModBlocks.ANTENNA_BASE.get().defaultBlockState()
                    .setValue(dev.openchannel.block.AntennaBaseBlock.STYLE, one));
            var at = helper.absolutePos(foot);
            var state = helper.getBlockState(foot);
            Checks.check(helper, dev.openchannel.block.LatticeTower.measure(helper.getLevel(), at).counted() == 1
                    && dev.openchannel.block.LatticeTower.baseBelow(helper.getLevel(), at.above()).equals(at), one + " holds the tower");
            Checks.check(helper, !state.isSolidRender(helper.getLevel(), at)
                    && state.getShape(helper.getLevel(), at).max(net.minecraft.core.Direction.Axis.Y) == 1, one + " reaches the lattice");
        }
        helper.succeed();
    }

    @net.minecraft.gametest.framework.GameTest(template = "tall")
    public static void everyBaseHasItsOwnItem(net.minecraft.gametest.framework.GameTestHelper helper) {
        var foot = new net.minecraft.core.BlockPos(1, 1, 1);
        var at = helper.absolutePos(foot);
        var names = new java.util.HashSet<String>();
        for (var style : dev.openchannel.block.BaseStyle.values()) {
            helper.setBlock(foot.below(), net.minecraft.world.level.block.Blocks.STONE);
            helper.setBlock(foot, net.minecraft.world.level.block.Blocks.AIR);
            var item = dev.openchannel.registry.ModBlocks.baseItem(style);
            var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
            var stack = new net.minecraft.world.item.ItemStack(item);
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
            stack.useOn(new net.minecraft.world.item.context.UseOnContext(player, net.minecraft.world.InteractionHand.MAIN_HAND,
                    new net.minecraft.world.phys.BlockHitResult(at.getBottomCenter(), net.minecraft.core.Direction.UP, at.below(), false)));
            var state = helper.getBlockState(foot);
            Checks.check(helper, state.is(dev.openchannel.registry.ModBlocks.ANTENNA_BASE.get())
                    && state.getValue(dev.openchannel.block.AntennaBaseBlock.STYLE) == style, style + " places its own base");
            var drops = net.minecraft.world.level.block.Block.getDrops(state, helper.getLevel(), at, null);
            Checks.check(helper, drops.size() == 1 && drops.getFirst().is(item), style + " drops itself");
            Checks.check(helper, state.getBlock().getCloneItemStack(helper.getLevel(), at, state).is(item), style + " is picked as itself");
            names.add(item.getDescriptionId());
        }
        Checks.check(helper, names.size() == 3, "each base has its own name");
        Checks.check(helper, dev.openchannel.registry.ModBlocks.ANTENNA_BASE.get().asItem()
                == dev.openchannel.registry.ModBlocks.ANTENNA_BASE_ITEM.get(), "the block still stands for the concrete one");
        helper.succeed();
    }

    @net.minecraft.gametest.framework.GameTest(template = "tall")
    public static void theCableGoesToTheOneConnector(net.minecraft.gametest.framework.GameTestHelper helper) {
        var foot = new net.minecraft.core.BlockPos(1, 1, 1);
        var at = helper.absolutePos(foot);
        var facing = dev.openchannel.block.AntennaBaseBlock.FACING;
        var base = dev.openchannel.registry.ModBlocks.ANTENNA_BASE.get();
        for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
            player.setYRot(side.getOpposite().toYRot());
            var placed = base.getStateForPlacement(new net.minecraft.world.item.context.BlockPlaceContext(player,
                    net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY,
                    new net.minecraft.world.phys.BlockHitResult(at.getCenter(), net.minecraft.core.Direction.UP, at, false)));
            Checks.check(helper, placed.getValue(facing) == side, "the connector faces whoever placed it: " + side);
            helper.setBlock(foot, placed);
            for (var rack : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                Checks.check(helper, dev.openchannel.block.AntennaBaseBlock.socketSide(helper.getLevel(), at, at.relative(rack, 5)) == side,
                        "a rack to the " + rack + " still uses the connector on the " + side);
            }
            var tip = at.getCenter().add(side.getStepX() * 0.49, -0.125, side.getStepZ() * 0.49);
            var back = at.getCenter().add(side.getStepX() * -0.49, -0.125, side.getStepZ() * -0.49);
            var shape = helper.getBlockState(foot).getShape(helper.getLevel(), at).move(at.getX(), at.getY(), at.getZ());
            Checks.check(helper, shape.toAabbs().stream().anyMatch(box -> box.contains(tip))
                    && shape.toAabbs().stream().noneMatch(box -> box.contains(back)), "only that side has a connector: " + side);
        }
        helper.succeed();
    }

    @net.minecraft.gametest.framework.GameTest(template = "tall")
    public static void theMainframeAndTheRackDropThemselves(net.minecraft.gametest.framework.GameTestHelper helper) {
        var foot = new net.minecraft.core.BlockPos(1, 1, 1);
        var at = helper.absolutePos(foot);
        var level = helper.getLevel();
        var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        player.setOnGround(true);
        var module = dev.openchannel.registry.ModItems.TRANSMITTER.get();
        var hardness = java.util.Map.of(dev.openchannel.registry.ModBlocks.MAINFRAME.get(), 2.0f,
                dev.openchannel.registry.ModBlocks.EQUIPMENT_RACK.get(), 1.5f);
        hardness.forEach((block, was) -> {
            helper.setBlock(foot, block);
            var state = helper.getBlockState(foot);
            boolean rack = level.getBlockEntity(at) instanceof dev.openchannel.block.RackBlockEntity;
            if (level.getBlockEntity(at) instanceof dev.openchannel.block.RackBlockEntity filled) {
                Checks.check(helper, filled.insert(0, new net.minecraft.world.item.ItemStack(module)), "a module goes in");
            }
            Checks.check(helper, player.hasCorrectToolForDrops(state), block + " drops for an empty hand");
            Checks.check(helper, Math.abs(state.getDestroyProgress(player, level, at) - 1 / was / 100) < 1e-6,
                    block + " takes as long to break as before");
            Checks.check(helper, block.getExplosionResistance() == was, block + " is as blast proof as before");
            level.destroyBlock(at, true, player);
            var around = new net.minecraft.world.phys.AABB(at).inflate(2);
            var dropped = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, around);
            int itself = dropped.stream().filter(one -> one.getItem().is(block.asItem())).mapToInt(one -> one.getItem().getCount()).sum();
            int modules = dropped.stream().filter(one -> one.getItem().is(module)).mapToInt(one -> one.getItem().getCount()).sum();
            Checks.check(helper, itself == 1, block + " drops itself once, not " + itself);
            Checks.check(helper, modules == (rack ? 1 : 0), block + " drops what is in it once, not " + modules);
            dropped.forEach(net.minecraft.world.entity.Entity::discard);
        });
        helper.succeed();
    }
}

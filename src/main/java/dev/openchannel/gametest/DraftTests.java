package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.draft.DraftAntenna;
import dev.openchannel.draft.DraftLink;
import dev.openchannel.draft.DraftPayloads;
import dev.openchannel.draft.DraftPin;
import dev.openchannel.draft.DraftingTableBlockEntity;
import dev.openchannel.draft.GroundSheet;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.BlockLoss;
import dev.openchannel.signal.BlockSource;
import dev.openchannel.signal.BuildingTrace;
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.PathLossCache;
import dev.openchannel.signal.PathTrace;
import dev.openchannel.signal.Relay;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.signal.TerrainMemory;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntBinaryOperator;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DraftTests {
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final PathLossCache.Settings SETTINGS = HorizonTests.settings();
    private static final SignalModel SIGNAL = SignalModel.physical(SignalModel.pathLossDb(256), 12.0, 40.0,
            BandPlan.DEFAULT, new SignalModel.Receiver(SignalModel.DEFAULT_TRANSMIT_POWER_DBM,
            SignalModel.DEFAULT_NOISE_FIGURE_DB, SignalModel.DEFAULT_SENSITIVITY_DBM));
    private static final IntBinaryOperator FLAT = (x, z) -> HorizonTests.GROUND;
    private static final IntBinaryOperator HILL = (x, z) -> Math.abs(x - 600) < 80 ? 130 : HorizonTests.GROUND;
    private static final IntBinaryOperator ROLLING = (x, z) -> (int) (80 + 22 * Math.sin(x / 140.0) + 12 * Math.cos(x / 53.0));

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

    private static final BlockSource UNEXPLORED = new BlockSource() {
        @Override
        public BlockState get(int x, int y, int z) {
            return null;
        }

        @Override
        public int surface(int x, int z) {
            return BlockSource.UNKNOWN;
        }
    };

    private static DraftPin pin(int x, DraftAntenna antenna) {
        return DraftPin.at("Tower", x, 0).with(antenna);
    }

    private static DraftLink link(DraftPin from, DraftPin to, BlockSource ground) {
        return DraftLink.between(from, to, Level.OVERWORLD, ground, SIGNAL, SETTINGS);
    }

    @GameTest(template = "empty")
    public static void thePlanAndTheTowersAgree(GameTestHelper helper) {
        List<DraftPin> kinds = List.of(pin(0, DraftAntenna.TOWER), pin(0, DraftAntenna.TOWER).tall(12),
                pin(0, DraftAntenna.DIPOLE), pin(0, DraftAntenna.DIPOLE).with(Feeder.THIN).tall(90),
                pin(0, DraftAntenna.PANEL).aimed(4), pin(0, DraftAntenna.PANEL).aimed(12));
        BlockSource ground = new Ground(FLAT);
        boolean partly = false;
        for (DraftPin from : kinds) {
            for (DraftPin like : kinds) {
                for (int apart : new int[]{300, 1_500, 2_200, 3_500, 6_000}) {
                    DraftPin to = new DraftPin(UUID.randomUUID(), "", apart, 0, like.antenna(), like.frequency(),
                            like.height(), 12, like.cable());
                    DraftLink link = link(from, to, ground);
                    Antenna a = from.standingOn(Level.OVERWORLD, HorizonTests.GROUND)
                            .cabledTo(UUID.randomUUID(), Feeder.NONE, 0);
                    Antenna b = to.standingOn(Level.OVERWORLD, HorizonTests.GROUND);
                    Relay relay = new Relay(List.of(a, b), Level.OVERWORLD, SIGNAL, (dimension, one, two) -> link.groundDb(),
                            Relay.Settings.DEFAULTS);
                    float real = relay.reachFromAntennasWithPath(Set.of(a.id()), from.frequency(), 0).at(1);
                    float planned = link.thereDb() == DraftLink.DEAF ? 0f
                            : (float) (SIGNAL.quality(link.thereDb(), from.frequency())
                                    * (1 - Relay.Settings.DEFAULTS.hopLoss()));
                    partly |= real > 0.05f && real < 0.9f;
                    check(helper, Math.abs(real - planned) < 1e-3f, from.antenna() + " " + from.height() + " to "
                            + to.antenna() + " over " + apart + " blocks: planned " + planned + ", really " + real);
                }
            }
        }
        check(helper, partly, "and some of those links were neither perfect nor dead");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void thePlanSeesTheSameGroundAsTheTowers(GameTestHelper helper) {
        BlockLoss materials = new BlockLoss(BlockLoss.Materials.DEFAULTS);
        for (IntBinaryOperator height : List.of(FLAT, HILL, ROLLING)) {
            BlockSource ground = new Ground(height);
            for (int apart : new int[]{400, 1_200, 2_000, 3_000}) {
                for (int tall : new int[]{16, 32, 80}) {
                    DraftPin from = pin(0, DraftAntenna.DIPOLE).tall(tall), to = pin(apart, DraftAntenna.DIPOLE).tall(tall);
                    DraftLink link = link(from, to, ground);
                    float real = PathTrace.lossDb(ground, materials,
                            from.standingOn(Level.OVERWORLD, height.applyAsInt(0, 0)).tip(),
                            to.standingOn(Level.OVERWORLD, height.applyAsInt(apart, 0)).tip(), SETTINGS,
                            Float.POSITIVE_INFINITY, new BuildingTrace.Budget(Integer.MAX_VALUE));
                    check(helper, Math.abs(link.groundDb() - real) < 3f, "ground over " + apart + " blocks with "
                            + tall + " block towers: planned " + link.groundDb() + " dB, really " + real + " dB");
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aHillInTheWayCostsAPlannedLink(GameTestHelper helper) {
        DraftPin from = pin(0, DraftAntenna.DIPOLE), to = pin(1_200, DraftAntenna.DIPOLE);
        DraftLink open = link(from, to, new Ground(FLAT)), hidden = link(from, to, new Ground(HILL));
        check(helper, open.groundDb() == 0f && open.bestDb() > 0, "nothing is in the way on flat ground: " + open);
        check(helper, hidden.groundDb() > 5f && hidden.bestDb() < open.bestDb() - 5, "a hill is: " + hidden);
        check(helper, !open.guess() && link(from, to, UNEXPLORED).guess(), "only unexplored land makes it a guess");
        check(helper, open.turned().thereDb() == open.backDb() && open.turned().from() == to, "and it turns around");
        DraftLink mixed = link(from, pin(300, DraftAntenna.TOWER), new Ground(FLAT));
        check(helper, mixed.thereDb() == DraftLink.DEAF, "a bare tower does not hear FM: " + mixed);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aPlanIsSavedAndStaysOnTheItem(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 1, 1);
        helper.setBlock(at, ModBlocks.DRAFTING_TABLE.get());
        DraftingTableBlockEntity table = helper.getBlockEntity(at);
        List<DraftPin> plan = List.of(pin(-70, DraftAntenna.PANEL).aimed(5).named("North"),
                pin(900, DraftAntenna.TOWER).tall(71).with(Feeder.HARDLINE));
        plan.forEach(table::put);
        CompoundTag saved = table.saveWithoutMetadata(helper.getLevel().registryAccess());
        DraftingTableBlockEntity back = new DraftingTableBlockEntity(at, ModBlocks.DRAFTING_TABLE.get().defaultBlockState());
        back.loadWithComponents(saved, helper.getLevel().registryAccess());
        check(helper, back.pins().equals(plan), "the pins come back as saved: " + back.pins());

        List<ItemStack> drops = Block.getDrops(table.getBlockState(), helper.getLevel(), helper.absolutePos(at), table);
        check(helper, drops.size() == 1 && drops.getFirst().has(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA),
                "a broken table drops with its plan: " + drops);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aTableTakesOnlySoManyPins(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 1, 1);
        helper.setBlock(at, ModBlocks.DRAFTING_TABLE.get());
        DraftingTableBlockEntity table = helper.getBlockEntity(at);
        DraftPin first = pin(0, DraftAntenna.TOWER);
        check(helper, table.put(first), "the first pin goes on");
        for (int i = 1; i < DraftingTableBlockEntity.MOST_PINS; i++) table.put(pin(i, DraftAntenna.TOWER));
        check(helper, !table.put(pin(-1, DraftAntenna.TOWER)), "a full plan takes no more");
        check(helper, table.put(first.movedTo(5, 5)), "but the pins on it still move");
        check(helper, table.remove(first.id()) && table.put(pin(-1, DraftAntenna.TOWER)), "and one taken off makes room");
        check(helper, table.pins().size() == DraftingTableBlockEntity.MOST_PINS, "never more than the limit");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aPinOnlyHoldsWhatATowerCouldBe(GameTestHelper helper) {
        DraftPin wild = new DraftPin(UUID.randomUUID(), "x".repeat(500), Integer.MAX_VALUE, Integer.MIN_VALUE,
                DraftAntenna.DIPOLE, Frequency.ofHundredths(100), 9_999, -1, Feeder.NONE);
        DraftPin tame = wild.checked(OpenChannelConfig.DEFAULT_BAND);
        check(helper, tame.name().length() == DraftPin.NAME_LIMIT, "the name is cut to its limit");
        check(helper, tame.height() == dev.openchannel.block.AntennaMast.MOST_BLOCKS, "no taller than a tower gets");
        check(helper, tame.aim() == DraftPin.AIMS - 1 && DraftPin.CABLES.contains(tame.cable()), "a real aim and cable");
        check(helper, DraftAntenna.DIPOLE.fits(tame.frequency()), "and a dipole stays on FM: " + tame.frequency());
        check(helper, !DraftAntenna.TOWER.fits(Frequency.ofHundredths(9_800)), "a bare tower does not");
        check(helper, DraftPin.frequencyOf("1000").equals(DraftPin.frequencyOf("1.00")), "1000 is kHz");
        check(helper, DraftPin.frequencyOf("98").orElseThrow().hundredths() == 9_800, "98 is MHz");
        check(helper, pin(0, DraftAntenna.TOWER).with(DraftAntenna.DIPOLE).frequency()
                .equals(DraftAntenna.DIPOLE.usualFrequency()), "another antenna brings its own band");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void plansAndGroundSurviveTheWire(GameTestHelper helper) {
        List<DraftPin> pins = new ArrayList<>();
        for (DraftAntenna antenna : DraftAntenna.values()) pins.add(pin(-900, antenna).aimed(3).with(Feeder.HARDLINE));
        ByteBuf buffer = Unpooled.buffer();
        DraftPayloads.Plan plan = new DraftPayloads.Plan(new BlockPos(1, 2, 3), pins, true);
        DraftPayloads.Plan.STREAM_CODEC.encode(buffer, plan);
        check(helper, plan.equals(DraftPayloads.Plan.STREAM_CODEC.decode(buffer)) && !buffer.isReadable(), "a plan does");

        short[] heights = new short[GroundSheet.CELLS * GroundSheet.CELLS];
        for (int i = 0; i < heights.length; i++) heights[i] = (short) (i - 64);
        for (short[] each : List.of(heights, new short[0])) {
            GroundSheet sheet = new GroundSheet(new GroundSheet.Key(2, -3, 7), each);
            GroundSheet.STREAM_CODEC.encode(buffer, sheet);
            GroundSheet back = GroundSheet.STREAM_CODEC.decode(buffer);
            check(helper, back.key().equals(sheet.key()) && java.util.Arrays.equals(back.heights(), each)
                    && !buffer.isReadable(), "and so does the ground");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 800)
    public static void theMapShowsOnlyExploredLand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        TerrainMemory memory = TerrainMemory.of(level, 8, true);
        BlockPos here = helper.absolutePos(new BlockPos(1, 1, 1));
        int farX = 3_000_000, farZ = 3_000_000;
        memory.remember(level.getChunk(here));
        memory.height(farX, farZ);
        AtomicReference<GroundSheet> near = new AtomicReference<>(), far = new AtomicReference<>(),
                wide = new AtomicReference<>();
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, memory.height(here.getX(), here.getZ()) != BlockSource.UNKNOWN
                        && memory.height(farX, farZ) != BlockSource.UNKNOWN, "one place visited, one only estimated"))
                .thenExecute(() -> {
                    ask(memory, GroundSheet.Key.at(0, here.getX(), here.getZ()), near);
                    ask(memory, GroundSheet.Key.at(0, farX, farZ), far);
                    ask(memory, GroundSheet.Key.at(2, here.getX(), here.getZ()), wide);
                })
                .thenWaitUntil(() -> check(helper, near.get() != null && far.get() != null && wide.get() != null,
                        "the ground is handed out"))
                .thenExecute(() -> {
                    try {
                        int real = memory.height(here.getX(), here.getZ());
                        check(helper, near.get().at(here.getX(), here.getZ()) == real,
                                "visited land has its height: " + near.get().at(here.getX(), here.getZ()) + ", " + real);
                        check(helper, wide.get().at(here.getX(), here.getZ()) != TerrainMemory.UNEXPLORED,
                                "also from further away");
                        check(helper, far.get().at(farX, farZ) == TerrainMemory.UNEXPLORED,
                                "land the generator only guessed at stays blank");
                    } finally {
                        memory.close();
                    }
                })
                .thenSucceed();
    }

    private static void ask(TerrainMemory memory, GroundSheet.Key key, AtomicReference<GroundSheet> into) {
        memory.survey(key.x() * key.tiles(), key.z() * key.tiles(), key.tiles(), GroundSheet.CELLS,
                heights -> into.set(new GroundSheet(key, heights)));
    }
}

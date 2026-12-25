package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.draft.DraftAntenna;
import dev.openchannel.draft.DraftLink;
import dev.openchannel.draft.DraftPayloads;
import dev.openchannel.draft.DraftPin;
import dev.openchannel.draft.DraftReach;
import dev.openchannel.draft.DraftSpot;
import dev.openchannel.draft.DraftTower;
import dev.openchannel.draft.DraftingTableBlock;
import dev.openchannel.draft.DraftingTableBlockEntity;
import dev.openchannel.draft.GroundSheet;
import dev.openchannel.rack.modules.Duplexer;
import dev.openchannel.rack.modules.LandlineRack;
import dev.openchannel.rack.modules.ModuleRadio;
import dev.openchannel.rack.modules.Receiver;
import dev.openchannel.rack.modules.Transmitter;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaMatch;
import dev.openchannel.signal.AutoTune;
import dev.openchannel.signal.BlockLoss;
import dev.openchannel.signal.BlockSource;
import dev.openchannel.signal.BuildingTrace;
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.PathLossCache;
import dev.openchannel.signal.PathTrace;
import dev.openchannel.signal.Reflections;
import dev.openchannel.signal.Relay;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.signal.TerrainMemory;
import dev.openchannel.signal.WorldTerrain;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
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
    private static final PathLossCache.Settings HEARD = new PathLossCache.Settings(SETTINGS.traceBlocks(),
            SETTINGS.fanBlocks(), SETTINGS.wavelengthBlocks(), SETTINGS.coarseCellBlocks(), SETTINGS.farEdges(),
            SETTINGS.maxFarSamples(), SETTINGS.readBudget(), SETTINGS.maxAgeTicks(), SETTINGS.moveBlocks(),
            SETTINGS.escape(), SETTINGS.scatterFloorDb(), SETTINGS.moveShare(), SETTINGS.moveCapBlocks(),
            SETTINGS.ageCapTicks(), SETTINGS.idleShare(), SETTINGS.mastsPerRadio(), true, true,
            SETTINGS.worldRadiusBlocks());
    private static final IntBinaryOperator FLAT = (x, z) -> HorizonTests.GROUND;
    private static final IntBinaryOperator HILL = (x, z) -> Math.abs(x - 600) < 80 ? 130 : HorizonTests.GROUND;
    private static final IntBinaryOperator ROLLING = (x, z) -> (int) (80 + 22 * Math.sin(x / 140.0) + 12 * Math.cos(x / 53.0));
    private static final IntBinaryOperator ROUGH = (x, z) -> (int) (90 + 35 * Math.sin(x / 210.0 + z / 330.0)
            + 14 * Math.cos(z / 61.0) + 5 * Math.sin(x / 17.0));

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

    private static final BlockSource SEA = new BlockSource() {
        @Override
        public BlockState get(int x, int y, int z) {
            return y < 63 ? Blocks.WATER.defaultBlockState() : BlockSource.AIR;
        }

        @Override
        public int surface(int x, int z) {
            return 63;
        }
    };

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
                pin(0, DraftAntenna.PANEL).aimed(90), pin(0, DraftAntenna.PANEL).aimed(270));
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
        List<DraftPin> plan = List.of(pin(-70, DraftAntenna.PANEL).aimed(112.5).named("North"),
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

    private static BlockPos placeTable(GameTestHelper helper, net.minecraft.world.entity.player.Player player,
                                       Direction looking, BlockPos at) {
        BlockPos floor = helper.absolutePos(at.below());
        player.setYRot(looking.toYRot());
        ItemStack stack = new ItemStack(ModBlocks.DRAFTING_TABLE_ITEM.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(floor), Direction.UP, floor, false)));
        return at.relative(looking.getClockWise());
    }

    private static int tablesOnTheGround(GameTestHelper helper, boolean withPlan) {
        return (int) helper.getEntities(net.minecraft.world.entity.EntityType.ITEM).stream()
                .filter(item -> item.getItem().is(ModBlocks.DRAFTING_TABLE_ITEM.get()) && withPlan
                        == item.getItem().has(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA)).count();
    }

    @GameTest(template = "empty")
    public static void aTableIsTwoBlocksWithOnePlan(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 2, 1);
        helper.setBlock(at.below(), Blocks.STONE);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        for (Direction looking : Direction.Plane.HORIZONTAL) {
            BlockPos other = placeTable(helper, player, looking, at);
            BlockState left = helper.getBlockState(at), right = helper.getBlockState(other);
            check(helper, left.is(ModBlocks.DRAFTING_TABLE.get()) && right.is(ModBlocks.DRAFTING_TABLE.get()),
                    "looking " + looking + " it takes the block to the right too: " + left + ", " + right);
            check(helper, left.getValue(DraftingTableBlock.FACING) == looking.getOpposite()
                    && left.getValue(DraftingTableBlock.HALF) == DraftingTableBlock.Half.LEFT
                    && right == left.setValue(DraftingTableBlock.HALF, DraftingTableBlock.Half.RIGHT), "the halves match");
            check(helper, helper.getLevel().getBlockEntity(helper.absolutePos(at)) instanceof DraftingTableBlockEntity
                    && helper.getLevel().getBlockEntity(helper.absolutePos(other)) == null, "and only the left one has a plan");
            for (BlockPos part : List.of(at, other)) {
                VoxelShape outline = helper.getBlockState(part).getShape(helper.getLevel(), helper.absolutePos(part));
                VoxelShape solid = helper.getBlockState(part).getCollisionShape(helper.getLevel(), helper.absolutePos(part));
                Direction.Axis deep = looking.getAxis(), wide = looking.getClockWise().getAxis();
                check(helper, outline.min(wide) == 0 && outline.max(wide) == 1 && outline.max(Direction.Axis.Y) <= 1
                        && outline.min(deep) >= 0 && outline.max(deep) <= 1, "the outline stays in its block: " + outline.bounds());
                Vec3 middle = Vec3.atLowerCornerOf(BlockPos.ZERO).add(0.5, 0, 0.5);
                Vec3 near = middle.relative(looking, -0.4), far = middle.relative(looking, 0.4);
                double low = topAt(outline, near), high = topAt(outline, far);
                check(helper, low > 0.5 && high > low + 0.25, "it rises away from the player: " + low + " to " + high);
                check(helper, topAt(solid, near) > 0.6, "and nobody walks up it by accident: " + topAt(solid, near));
            }
            for (boolean rightEnd : new boolean[]{false, true}) {
                BlockPos end = helper.absolutePos(rightEnd ? other : at);
                List<Vec3> side = DraftingTableBlock.boardSide(left, helper.absolutePos(at), rightEnd);
                check(helper, side.equals(DraftingTableBlock.boardSide(right, helper.absolutePos(other), rightEnd)),
                        "both halves show the same outline");
                VoxelShape aimed = helper.getBlockState(rightEnd ? other : at).getShape(helper.getLevel(), end);
                Vec3 outward = Vec3.atLowerCornerOf(looking.getClockWise().getNormal()).scale(rightEnd ? 1 : -1);
                for (Vec3 corner : side) {
                    Vec3 inBlock = corner.subtract(Vec3.atLowerCornerOf(end));
                    check(helper, Math.abs(inBlock.subtract(0.5, 0, 0.5).dot(outward) - 0.5) < 1e-6,
                            "the outline ends where the table ends: " + inBlock);
                    check(helper, aimed.bounds().inflate(0.03).contains(inBlock), "and fits what you aim at: " + inBlock);
                }
                for (int top : new int[]{1, 2}) {
                    Vec3 corner = side.get(top).subtract(Vec3.atLowerCornerOf(end));
                    double hit = topAt(aimed, corner.subtract(outward.scale(0.01)).relative(looking, top == 1 ? 0.01 : -0.01));
                    check(helper, Math.abs(corner.y - hit) < 0.04, "with the same slope: " + corner.y + ", " + hit);
                }
            }
            helper.getLevel().setBlock(helper.absolutePos(at), Blocks.AIR.defaultBlockState(), 3);
            check(helper, helper.getBlockState(other).isAir(), "without the left half the right one goes too");
        }
        helper.setBlock(at.relative(Direction.EAST), Blocks.STONE);
        placeTable(helper, player, Direction.NORTH, at);
        check(helper, helper.getBlockState(at).isAir(), "with something in the way there is no table");
        helper.succeed();
    }

    private static double topAt(VoxelShape shape, Vec3 spot) {
        return shape.toAabbs().stream().filter(box -> box.minX <= spot.x && box.maxX >= spot.x && box.minZ <= spot.z
                && box.maxZ >= spot.z).mapToDouble(box -> box.maxY).max().orElse(0);
    }

    @GameTest(template = "empty")
    public static void eitherHalfGivesBackOneTableWithThePlan(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 2, 1);
        helper.setBlock(at.below(), Blocks.STONE);
        for (boolean creative : new boolean[]{false, true}) {
            for (boolean onTheRight : new boolean[]{false, true}) {
                for (boolean planned : new boolean[]{false, true}) {
                    helper.killAllEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class);
                    var player = helper.makeMockPlayer(creative ? GameType.CREATIVE : GameType.SURVIVAL);
                    BlockPos other = placeTable(helper, player, Direction.NORTH, at);
                    DraftingTableBlockEntity table = helper.getBlockEntity(at);
                    if (planned) table.put(pin(5, DraftAntenna.TOWER));
                    ServerLevel level = helper.getLevel();
                    BlockPos hit = helper.absolutePos(onTheRight ? other : at);
                    BlockState state = level.getBlockState(hit);
                    var entity = level.getBlockEntity(hit);
                    state.getBlock().playerWillDestroy(level, hit, state, player);
                    level.removeBlock(hit, false);
                    if (!creative) state.getBlock().playerDestroy(level, player, hit, state, entity, ItemStack.EMPTY);
                    String how = (creative ? "creative" : "survival") + (onTheRight ? ", right half" : ", left half")
                            + (planned ? ", with pins" : ", empty");
                    check(helper, helper.getBlockState(at).isAir() && helper.getBlockState(other).isAir(), how + ": both halves go");
                    int full = tablesOnTheGround(helper, true), empty = tablesOnTheGround(helper, false);
                    check(helper, full == (planned ? 1 : 0) && empty == (planned || creative ? 0 : 1),
                            how + ": " + full + " with a plan and " + empty + " without on the ground");
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aTableFromBeforeKeepsItsPlan(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 2, 1);
        helper.setBlock(at, ModBlocks.DRAFTING_TABLE.get());
        DraftingTableBlockEntity table = helper.getBlockEntity(at);
        table.put(pin(5, DraftAntenna.TOWER));
        BlockPos beside = at.relative(DraftingTableBlock.towardsOther(helper.getBlockState(at)));
        helper.setBlock(beside, Blocks.STONE);
        check(helper, helper.getBlockState(at).isAir() && tablesOnTheGround(helper, true) == 1,
                "a half without the other one comes off as an item with its plan");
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
        check(helper, tame.aim() == 359 && DraftPin.CABLES.contains(tame.cable()), "a real aim and cable");
        check(helper, DraftAntenna.DIPOLE.fits(tame.frequency()), "and a dipole stays on FM: " + tame.frequency());
        check(helper, !DraftAntenna.TOWER.fits(Frequency.ofHundredths(9_800)), "a bare tower does not");
        check(helper, DraftPin.frequencyOf("1000").equals(DraftPin.frequencyOf("1.00")), "1000 is kHz");
        check(helper, DraftPin.frequencyOf("98").orElseThrow().hundredths() == 9_800, "98 is MHz");
        check(helper, pin(0, DraftAntenna.TOWER).with(DraftAntenna.DIPOLE).frequency()
                .equals(DraftAntenna.DIPOLE.usualFrequency()), "another antenna brings its own band");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aLogPeriodicPinPointsOnlyWhereTheBlockCan(GameTestHelper helper) {
        List<DraftAntenna> fixed = List.of(DraftAntenna.LOG_PERIODIC_1, DraftAntenna.LOG_PERIODIC_2, DraftAntenna.LOG_PERIODIC_3);
        for (DraftAntenna antenna : DraftAntenna.values()) {
            for (int aim = 0; aim < 360; aim++) {
                DraftPin free = pin(0, DraftAntenna.PANEL).aimed(aim), planned = pin(0, antenna).aimed(aim);
                if (!fixed.contains(antenna)) {
                    check(helper, planned.aim() == aim, antenna + " keeps every direction: " + planned.aim());
                    continue;
                }
                double off = Math.abs(dev.openchannel.block.PanelAim.turn(free.aim(), planned.aim()));
                check(helper, planned.aim() % 90 == 0 && off <= 45, antenna + " goes to the nearest side: "
                        + free.aim() + " to " + planned.aim());
                check(helper, free.with(antenna).aim() == planned.aim(), "also when a pin changes its antenna");

                var saved = (net.minecraft.nbt.CompoundTag) DraftPin.CODEC
                        .encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, planned).getOrThrow();
                saved.remove("degrees");
                saved.putInt("aim", aim % 16);
                DraftPin old = pin(0, antenna).aimed(aim % 16 * 22.5);
                DraftPin loaded = DraftPin.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, saved).getOrThrow();
                check(helper, loaded.aim() == old.aim(), "an old pin loads with the nearest side: " + aim % 16 + " to " + loaded.aim());
            }
        }
        for (int clicks = 0; clicks < 16; clicks++) {
            DraftPin turned = pin(0, DraftAntenna.PANEL).aimed(clicks * 22.5);
            var saved = (net.minecraft.nbt.CompoundTag) DraftPin.CODEC
                    .encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, turned).getOrThrow();
            check(helper, DraftPin.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, saved).getOrThrow().equals(turned), "it saves");
            saved.remove("degrees");
            saved.putInt("aim", clicks);
            check(helper, DraftPin.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, saved).getOrThrow().equals(turned),
                    "an old pin keeps its direction: " + turned.aim());
        }
        check(helper, pin(0, DraftAntenna.LOG_PERIODIC_2).aimed(359).aim() == 0, "just left of north is north");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void plansAndGroundSurviveTheWire(GameTestHelper helper) {
        List<DraftPin> pins = new ArrayList<>();
        for (DraftAntenna antenna : DraftAntenna.values()) pins.add(pin(-900, antenna).aimed(67).with(Feeder.HARDLINE));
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

    @GameTest(template = "empty", timeoutTicks = 100_000)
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

    @GameTest(template = "empty", timeoutTicks = 100_000)
    public static void landStaysOnTheMapWhenItsChunkUnloads(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ChunkPos chunk = new ChunkPos(20_000, 20_000);
        BlockPos hill = chunk.getMiddleBlockPosition(120);
        GroundSheet.Key key = GroundSheet.Key.at(0, hill.getX(), hill.getZ());
        TerrainMemory memory = WorldTerrain.of(level);
        AtomicReference<GroundSheet> before = new AtomicReference<>(), after = new AtomicReference<>();
        level.setChunkForced(chunk.x, chunk.z, true);
        level.getChunk(chunk.x, chunk.z);
        level.setBlockAndUpdate(hill, STONE);
        level.setChunkForced(chunk.x, chunk.z, false);
        DraftPayloads.survey(level, memory, new GroundSheet.Key(0, key.x(), key.z() + 3), before::set);
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, level.getChunkSource().getChunkNow(chunk.x, chunk.z) == null,
                        "the chunk unloads"))
                .thenWaitUntil(() -> {
                    DraftPayloads.survey(level, memory, key, after::set);
                    check(helper, before.get() != null && after.get() != null, "the ground is read");
                    check(helper, after.get().at(hill.getX(), hill.getZ()) == 121,
                            "the last known ground stays: " + after.get().at(hill.getX(), hill.getZ()));
                })
                .thenExecute(() -> {
                    check(helper, before.get().blank(), "land nobody loaded is blank");
                    check(helper, level.getChunkSource().getChunkNow(chunk.x, chunk.z) == null,
                            "and looking at the map does not load the chunk again");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 100_000)
    public static void theMapFollowsBuildingInALoadedChunk(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ChunkPos chunk = new ChunkPos(20_100, 20_000);
        BlockPos hill = chunk.getMiddleBlockPosition(90);
        TerrainMemory memory = WorldTerrain.of(level);
        AtomicReference<GroundSheet> seen = new AtomicReference<>();
        level.setChunkForced(chunk.x, chunk.z, true);
        level.getChunk(chunk.x, chunk.z);
        helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    level.setBlockAndUpdate(hill, STONE);
                    DraftPayloads.survey(level, memory, GroundSheet.Key.at(0, hill.getX(), hill.getZ()), seen::set);
                })
                .thenWaitUntil(() -> check(helper, seen.get() != null, "the ground is read"))
                .thenExecute(() -> {
                    level.setChunkForced(chunk.x, chunk.z, false);
                    check(helper, seen.get().at(hill.getX(), hill.getZ()) == 91,
                            "a hill built just now is on the map: " + seen.get().at(hill.getX(), hill.getZ()));
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 100_000)
    public static void theMapNeverGeneratesLand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ChunkPos chunk = new ChunkPos(20_300, 20_000);
        BlockPos there = chunk.getMiddleBlockPosition(0);
        TerrainMemory memory = WorldTerrain.of(level);
        List<GroundSheet> sheets = new java.util.concurrent.CopyOnWriteArrayList<>();
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, memory.height(there.getX(), there.getZ()) != BlockSource.UNKNOWN,
                        "the towers have their own guess of ungenerated land"))
                .thenExecute(() -> {
                    for (int scale = 0; scale <= GroundSheet.COARSEST; scale++) {
                        DraftPayloads.survey(level, memory, GroundSheet.Key.at(scale, there.getX(), there.getZ()), sheets::add);
                    }
                })
                .thenWaitUntil(() -> check(helper, sheets.size() == GroundSheet.COARSEST + 1, "every zoom is read"))
                .thenIdle(40)
                .thenExecute(() -> {
                    for (GroundSheet sheet : sheets) {
                        check(helper, sheet.at(there.getX(), there.getZ()) == TerrainMemory.UNEXPLORED,
                                "ungenerated land is blank at zoom " + sheet.key().scale());
                    }
                    check(helper, level.getChunkSource().getChunk(chunk.x, chunk.z, ChunkStatus.EMPTY, false) == null,
                            "and nobody started to generate it");
                })
                .thenSucceed();
    }

    private static int groundAt(ServerLevel level, BlockPos at) {
        return TerrainMemory.groundOf(level.getChunk(at), at.getX(), at.getZ());
    }

    private static int topAt(ServerLevel level, BlockPos at) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ());
    }

    @GameTest(template = "empty", timeoutTicks = 100_000)
    public static void aTowerHalfwayIsNoHillInLoadedLand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ChunkPos first = new ChunkPos(20_600, 20_000);
        int chunks = 7;
        for (int i = 0; i < chunks; i++) {
            level.setChunkForced(first.x + i, first.z, true);
            level.getChunk(first.x + i, first.z);
        }
        helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    BlockSource live = BlockSource.of(level);
                    int fromX = first.getMinBlockX() + 5, z = first.getMinBlockZ() + 8, toX = fromX + 100, middle = fromX + 52;
                    int land = Integer.MIN_VALUE;
                    for (int x = fromX; x <= toX; x++) land = Math.max(land, live.surface(x, z));
                    Vec3 a = new Vec3(fromX + 0.5, land + 10.5, z + 0.5), b = new Vec3(toX + 0.5, land + 10.5, z + 0.5);
                    float open = lossDb(live, a, b);
                    BlockPos foot = new BlockPos(middle, live.surface(middle, z), z);
                    standing(level, foot, 40);
                    check(helper, topAt(level, foot) == foot.getY() + 41, "a tower stands halfway");
                    float behindTower = lossDb(BlockSource.of(level), a, b);
                    for (int i = 0; i <= 40; i++) level.setBlockAndUpdate(foot.above(i), STONE);
                    float behindStone = lossDb(BlockSource.of(level), a, b);
                    for (int i = 40; i >= 0; i--) level.setBlockAndUpdate(foot.above(i), Blocks.AIR.defaultBlockState());
                    for (int i = 0; i < chunks; i++) level.setChunkForced(first.x + i, first.z, false);
                    check(helper, Math.abs(behindTower - open) < 0.01, "it costs nothing: " + behindTower + " dB, without it " + open);
                    check(helper, behindStone > open + 3, "stone just as high does: " + behindStone);
                })
                .thenSucceed();
    }

    private static float lossDb(BlockSource blocks, Vec3 a, Vec3 b) {
        return PathTrace.lossDb(blocks, new BlockLoss(BlockLoss.Materials.DEFAULTS), a, b, SETTINGS, Float.POSITIVE_INFINITY,
                new BuildingTrace.Budget(Integer.MAX_VALUE));
    }

    @GameTest(template = "tall", skyAccess = true)
    public static void aTowerIsNotGround(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockSource live = BlockSource.of(level);
        BlockPos foot = helper.absolutePos(RebroadcastTests.NEAR_FOOT), beside = foot.east(), house = foot.offset(2, 0, 2);
        int ground = groundAt(level, foot), groundBeside = groundAt(level, beside);
        RebroadcastTests.tower(helper, RebroadcastTests.NEAR_FOOT);
        helper.setBlock(RebroadcastTests.NEAR_FOOT.above(4).east(), ModBlocks.TEST_LATTICE.get().defaultBlockState());
        check(helper, topAt(level, foot) == foot.getY() + 6 && topAt(level, beside) == foot.getY() + 5,
                "a tower with an arm stands there: " + topAt(level, foot) + ", " + topAt(level, beside) + " on " + foot.getY());
        check(helper, live.surface(foot.getX(), foot.getZ()) == ground
                && live.surface(beside.getX(), beside.getZ()) == groundBeside, "loaded land says the same as the map");
        check(helper, groundAt(level, foot) == ground, "the ground under it stays: " + groundAt(level, foot) + ", " + ground);
        check(helper, groundAt(level, beside) == groundBeside, "also under an arm with air below it: "
                + groundAt(level, beside) + ", " + groundBeside);

        level.setBlockAndUpdate(house, STONE);
        level.setBlockAndUpdate(house.above(), STONE);
        level.setBlockAndUpdate(house.above(2), ModBlocks.TEST_LATTICE.get().defaultBlockState());
        check(helper, groundAt(level, house) == house.getY() + 2,
                "a house under a lattice still counts: " + groundAt(level, house) + " on " + house.getY());
        level.setBlockAndUpdate(house.above(3), STONE);
        check(helper, groundAt(level, house) == house.getY() + 4, "and so does a roof over one");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100_000)
    public static void towersThrowNoShadowOnTheHearingArea(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ChunkPos chunk = new ChunkPos(20_500, 20_000);
        int x = chunk.getMinBlockX() + 6, z = chunk.getMinBlockZ() + 10;
        int nextX = chunk.getMinBlockX() + 13, nextZ = chunk.getMinBlockZ() + 3;
        TerrainMemory memory = WorldTerrain.of(level);
        AtomicReference<GroundSheet> seen = new AtomicReference<>();
        int[] land = new int[1];
        level.setChunkForced(chunk.x, chunk.z, true);
        level.getChunk(chunk.x, chunk.z);
        helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    land[0] = BlockSource.of(level).surface(x, z);
                    standing(level, new BlockPos(x, land[0], z), 6);
                    standing(level, new BlockPos(nextX, land[0], nextZ), 49);
                    check(helper, topAt(level, new BlockPos(nextX, 0, nextZ)) == land[0] + 50, "two real towers stand there");
                    DraftPayloads.survey(level, memory, GroundSheet.Key.at(0, x, z), seen::set);
                })
                .thenWaitUntil(() -> check(helper, seen.get() != null, "the ground is read"))
                .thenExecute(() -> {
                    level.setChunkForced(chunk.x, chunk.z, false);
                    GroundSheet sheet = seen.get();
                    check(helper, sheet.at(x, z) != TerrainMemory.UNEXPLORED && sheet.at(nextX, nextZ) != TerrainMemory.UNEXPLORED,
                            "the land under both is on the map");
                    BlockSource flat = new Ground((atX, atZ) -> land[0]);
                    BlockSource mapped = new Ground((atX, atZ) -> chunk.equals(new ChunkPos(atX >> 4, atZ >> 4))
                            ? sheet.at(atX, atZ) : land[0]);
                    Antenna tower = Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, new Vec3(x + 0.5, land[0], z + 0.5), 6,
                            Set.of(), true, Feeder.HARDLINE).withFmDipole();
                    Frequency fm = DraftAntenna.DIPOLE.usualFrequency();
                    for (int way = 0; way < 360; way += 10) {
                        Vec3 ear = DraftReach.earAt(x + 0.5 + Math.sin(Math.toRadians(way)) * 60,
                                z + 0.5 - Math.cos(Math.toRadians(way)) * 60, flat);
                        double open = DraftReach.spareDb(tower, fm, ear, flat, SIGNAL, HEARD);
                        double shown = DraftReach.spareDb(tower, fm, ear, mapped, SIGNAL, HEARD);
                        check(helper, open > 0 && Math.abs(open - shown) < 0.5,
                                "a handheld hears it at " + way + " degrees: " + shown + " dB, without towers " + open);
                    }
                })
                .thenSucceed();
    }

    private static void standing(ServerLevel level, BlockPos foot, int height) {
        for (int i = 0; i < height; i++) {
            level.setBlockAndUpdate(foot.above(i), ModBlocks.TEST_LATTICE.get().defaultBlockState());
        }
        level.setBlockAndUpdate(foot.above(height), ModBlocks.FM_DIPOLE.get().defaultBlockState());
    }

    private static float reached(List<Antenna> antennas, Antenna from, Frequency frequency, int to, DraftLink link) {
        return new Relay(antennas, from.dimension(), SIGNAL, (dimension, one, two) -> link.groundDb(),
                Relay.Settings.DEFAULTS).reachFromAntennasWithPath(Set.of(from.id()), frequency, 0).at(to);
    }

    private static float planned(double db, Frequency frequency) {
        return db == DraftLink.DEAF ? 0f
                : (float) (SIGNAL.quality(db, frequency) * (1 - Relay.Settings.DEFAULTS.hopLoss()));
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void yourOwnTowersAreOnTheMapAsTheyReallyAre(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos foot = helper.absolutePos(RebroadcastTests.NEAR_FOOT);
        RebroadcastTests.tower(helper, RebroadcastTests.NEAR_FOOT);
        Checks.mainframe(helper, RebroadcastTests.CABINET);
        RackBlockEntity radios = RebroadcastTests.rack(helper, RebroadcastTests.LOWER);
        radios.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        radios.insert(2, new ItemStack(ModItems.RECEIVER.get()));
        RebroadcastTests.rack(helper, RebroadcastTests.UPPER).insert(0, new ItemStack(ModItems.DUPLEXER.get()));
        RebroadcastTests.nearLine(helper);
        UUID owner = UUID.randomUUID(), friend = UUID.randomUUID(), stranger = UUID.randomUUID();
        helper.runAfterDelay(10, () -> {
            ModuleRadio.stateOf(radios, 0).setFrequency(RebroadcastTests.SEND);
            ModuleRadio.stateOf(radios, 2).setFrequency(RebroadcastTests.HEAR);
            RebroadcastTests.cable(helper, RebroadcastTests.port(helper, RebroadcastTests.LOWER, 0,
                    Transmitter.behaviour(), "RF"), duplexer(helper, "TX"), "transmitter");
            RebroadcastTests.cable(helper, RebroadcastTests.port(helper, RebroadcastTests.LOWER, 2,
                    Receiver.behaviour(), "RF"), duplexer(helper, "RX"), "receiver");
            RebroadcastTests.cable(helper, duplexer(helper, "Antenna"), RebroadcastTests.port(helper,
                    RebroadcastTests.NEAR_LINE, 0, LandlineRack.behaviour(), "RF"), "tower");
            AntennaStore store = AntennaStore.of(level);
            store.setAntennaName(foot, "Home");
            Vec3 near = Vec3.atCenterOf(foot);
            check(helper, DraftTower.of(level, owner, near).isEmpty(), "a rack nobody owns is on nobody's map");

            RackBlockEntity line = (RackBlockEntity) helper.getBlockEntity(RebroadcastTests.NEAR_LINE);
            LandlineRack.placedBy(line.moduleAt(0), owner);
            LandlineRack.toggleTrusted(line.moduleAt(0), friend);
            line.moduleChanged();
            check(helper, DraftTower.of(level, stranger, near).isEmpty(), "a stranger never gets to see it");
            check(helper, DraftTower.of(level, friend, near).size() == 1, "a trusted player does");
            List<DraftTower> mine = DraftTower.of(level, owner, near);
            check(helper, mine.size() == 1, "and so does its owner: " + mine);
            DraftTower tower = mine.getFirst();
            check(helper, tower.name().equals("Home") && tower.x() == foot.getX() && tower.z() == foot.getZ()
                    && tower.kind() == DraftAntenna.DIPOLE, "with its name, place and antenna: " + tower);
            check(helper, tower.sends().equals(List.of(RebroadcastTests.SEND))
                    && tower.hears().equals(List.of(RebroadcastTests.HEAR)), "and its frequencies: " + tower);

            ByteBuf buffer = Unpooled.buffer();
            DraftPayloads.Towers.STREAM_CODEC.encode(buffer, new DraftPayloads.Towers(foot, mine));
            DraftTower shown = DraftPayloads.Towers.STREAM_CODEC.decode(buffer).towers().getFirst();
            check(helper, !buffer.isReadable() && shown.sends().equals(tower.sends()) && shown.hears().equals(tower.hears())
                    && shown.antenna().gainDb() == tower.antenna().gainDb(), "all of it reaches the player");

            Antenna real = store.antennas(level).stream().filter(one -> one.id().equals(tower.id())).findFirst().orElseThrow();
            BlockSource ground = new Ground((x, z) -> foot.getY());
            boolean partly = false;
            for (int apart : new int[]{200, 600, 1_000, 1_400, 2_500}) {
                DraftPin pin = DraftPin.at("", foot.getX() + apart, foot.getZ()).on(RebroadcastTests.HEAR);
                DraftLink link = DraftLink.between(shown, pin, level.dimension(), ground, SIGNAL, SETTINGS);
                Antenna other = pin.standingOn(level.dimension(), foot.getY());
                float out = reached(List.of(real, other), real, RebroadcastTests.SEND, 1, link);
                float in = reached(List.of(other.cabledTo(UUID.randomUUID(), Feeder.NONE, 0), real), other,
                        RebroadcastTests.HEAR, 1, link);
                partly |= out > 0.05f && out < 0.9f;
                check(helper, Math.abs(out - planned(link.thereDb(), RebroadcastTests.SEND)) < 1e-3f,
                        "out over " + apart + ": " + link + ", really " + out);
                check(helper, Math.abs(in - planned(link.backDb(), RebroadcastTests.HEAR)) < 1e-3f,
                        "in over " + apart + ": " + link + ", really " + in);
            }
            check(helper, partly, "and some of those links were neither perfect nor dead");

            store.setPowered(foot, false);
            check(helper, DraftTower.of(level, owner, near).size() == 1, "it stays on the map without power");
            helper.setBlock(RebroadcastTests.NEAR_FOOT, Blocks.AIR);
            check(helper, DraftTower.of(level, owner, near).isEmpty(), "and goes when its base goes");
            helper.succeed();
        });
    }

    private static dev.openchannel.rack.Cabling.ModulePort duplexer(GameTestHelper helper, String jack) {
        return RebroadcastTests.port(helper, RebroadcastTests.UPPER, 0, Duplexer.behaviour(), jack);
    }

    @GameTest(template = "empty")
    public static void aTowerUsesTheFrequencyTheOtherEndTakes(GameTestHelper helper) {
        Frequency am = DraftAntenna.TOWER.usualFrequency(), fm = DraftAntenna.DIPOLE.usualFrequency();
        Antenna mast = Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, new Vec3(0.5, HorizonTests.GROUND, 0.5), 50,
                Set.of(), true, Feeder.HARDLINE).withFmDipole();
        BlockSource ground = new Ground(FLAT);
        DraftTower both = new DraftTower(mast, List.of(am, fm), List.of());
        DraftPin tower = pin(800, DraftAntenna.TOWER), dipole = pin(800, DraftAntenna.DIPOLE);
        double onAm = between(new DraftTower(mast, List.of(am), List.of()), tower, ground).thereDb();
        double onFm = between(new DraftTower(mast, List.of(fm), List.of()), dipole, ground).thereDb();
        check(helper, onAm > 0 && between(both, tower, ground).thereDb() == onAm, "a bare tower gets its AM: " + onAm);
        check(helper, onFm > 0 && between(both, dipole, ground).thereDb() >= onFm, "a dipole gets at least its FM: " + onFm);
        check(helper, between(new DraftTower(mast, List.of(), List.of(fm)), dipole, ground).thereDb() == DraftLink.DEAF,
                "a tower that only listens sends nothing");

        long before = AutoTune.generation();
        DraftTower motor = new DraftTower(mast.withMatch(AntennaMatch.AUTO), List.of(am), List.of());
        check(helper, between(motor, tower, ground).thereDb() > 0, "a tower with a motor sends its own frequency");
        check(helper, between(motor, tower.on(Frequency.ofHundredths(150)), ground).backDb() == DraftLink.DEAF,
                "and is not tuned to any other");
        check(helper, AutoTune.generation() == before && !AutoTune.calibrated(mast.id(), am), "the map never turns the real motor");

        DraftPin copy = both.copiedTo(dipole);
        check(helper, copy.id().equals(dipole.id()) && copy.x() == 800 && copy.antenna() == DraftAntenna.DIPOLE
                && copy.height() == 50 && copy.cable() == Feeder.HARDLINE && copy.frequency().equals(fm),
                "a new pin can be a copy of it: " + copy);
        helper.succeed();
    }

    private static DraftLink between(DraftTower from, DraftPin to, BlockSource ground) {
        return DraftLink.between(from, to, Level.OVERWORLD, ground, SIGNAL, SETTINGS);
    }

    private static DraftReach reach(DraftSpot from, BlockSource ground) {
        double most = DraftReach.mostBlocks(from, Level.OVERWORLD, ground, SIGNAL, HEARD);
        return DraftReach.around(from, most, Level.OVERWORLD, ground, SIGNAL, HEARD);
    }

    private static float realSpareDb(Antenna tower, Frequency frequency, Vec3 ear, BlockSource ground) {
        BlockLoss materials = new BlockLoss(BlockLoss.Materials.DEFAULTS);
        float loss = PathTrace.lossDb(ground, materials, ear, tower.tip(), SETTINGS, Float.POSITIVE_INFINITY,
                new BuildingTrace.Budget(Integer.MAX_VALUE), null, null, frequency.megahertz(), frequency.wavelengthBlocks());
        float heard = Reflections.effectiveLoss(ground, materials, ear, tower.tip(), frequency.megahertz(),
                frequency.wavelengthBlocks(), loss, HEARD, new BuildingTrace.Budget(Integer.MAX_VALUE));
        Relay relay = new Relay(List.of(tower), Level.OVERWORLD, SIGNAL, (dimension, one, two) -> 0f, Relay.Settings.DEFAULTS);
        return relay.bestArrival(relay.reachFromAntennasWithPath(Set.of(tower.id()), frequency, 0), ear, one -> heard,
                frequency).spareDb();
    }

    @GameTest(template = "empty")
    public static void aHandheldHearsAPinWhereTheMapSaysSo(GameTestHelper helper) {
        List<DraftPin> kinds = List.of(pin(0, DraftAntenna.DIPOLE), pin(0, DraftAntenna.DIPOLE).tall(90).with(Feeder.HARDLINE),
                pin(0, DraftAntenna.PANEL).aimed(90), pin(0, DraftAntenna.TOWER),
                pin(0, DraftAntenna.TOWER).on(Frequency.ofHundredths(150)).tall(33));
        for (BlockSource ground : List.of(new Ground(FLAT), new Ground(HILL), new Ground(ROLLING), new Ground(ROUGH), SEA)) {
            for (DraftPin pin : kinds) {
                Antenna tower = pin.standing(Level.OVERWORLD, ground).cabledTo(UUID.randomUUID(), Feeder.NONE, 0);
                List<Double> off = new ArrayList<>();
                int silent = 0, wrong = 0;
                for (int apart = 40; apart < 3_000; apart += 148) {
                    for (int way = 0; way < 360; way += 60) {
                        double x = 0.5 + Math.sin(Math.toRadians(way)) * apart, z = 0.5 - Math.cos(Math.toRadians(way)) * apart;
                        Vec3 ear = DraftReach.earAt(x, z, ground);
                        double planned = DraftReach.spareDb(tower, pin.frequency(), ear, ground, SIGNAL, HEARD);
                        float real = realSpareDb(tower, pin.frequency(), ear, ground);
                        if (planned > 0 != real > 0) wrong++;
                        if (real > 0) off.add(Math.abs(planned - real));
                        else silent++;
                    }
                }
                check(helper, off.size() > 20 && silent > 20, pin + " is heard near and not far: " + off.size() + ", " + silent);
                off.sort(null);
                check(helper, off.get(off.size() * 9 / 10) < 1.5, pin + " is off by " + off.get(off.size() * 9 / 10)
                        + " dB and more in one spot out of ten");
                check(helper, wrong * 25 < off.size(), pin + " is wrong about " + wrong + " spots of " + off.size());
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theHearingAreaFitsAndFollowsTheLand(GameTestHelper helper) {
        BlockSource flat = new Ground(FLAT);
        for (DraftPin pin : List.of(pin(0, DraftAntenna.DIPOLE), pin(0, DraftAntenna.PANEL), pin(0, DraftAntenna.TOWER),
                pin(0, DraftAntenna.TOWER).on(Frequency.ofHundredths(53)).tall(94).with(Feeder.HARDLINE),
                pin(0, DraftAntenna.DIPOLE).tall(200).with(Feeder.HARDLINE))) {
            DraftReach reach = reach(pin, flat);
            int side = reach.across(), clear = 0;
            for (int i = 0; i < side; i++) {
                for (int edge : new int[]{i, (side - 1) * side + i, i * side, i * side + side - 1}) {
                    check(helper, reach.spareDb()[edge] <= 0, "the whole area is on the map: " + pin);
                }
            }
            for (float spare : reach.spareDb()) if (spare >= SIGNAL.clearMarginDb()) clear++;
            check(helper, clear > 20, "with a clear part in the middle: " + pin + ", " + clear);
            check(helper, reach.blocks() / 2 < DraftReach.MOST_BLOCKS, "and it ends before the map gives up: " + reach.blocks());
        }
        DraftPin pin = pin(0, DraftAntenna.DIPOLE);
        check(helper, reach(pin.tall(80), flat).blocks() > reach(pin.tall(20), flat).blocks(), "taller reaches further");

        DraftReach open = reach(pin, flat), hidden = reach(pin, new Ground(HILL));
        check(helper, open.at(700, 0) - hidden.at(700, 0) > 5, "it is weaker behind a hill: " + open.at(700, 0) + ", "
                + hidden.at(700, 0));
        check(helper, Math.abs(open.at(-400, 0) - hidden.at(-400, 0)) < 1, "but not on the other side");
        check(helper, open.at(-600, 0) > reach(pin, SEA).at(-600, 0) + 3, "water takes more than land");
        DraftReach east = reach(pin(0, DraftAntenna.PANEL).aimed(90), flat);
        check(helper, east.at(300, 0) > east.at(-300, 0) + 10, "a panel is heard where it points");

        check(helper, reach(pin, UNEXPLORED).guessAt(300, 0) && !open.guessAt(300, 0), "unexplored land makes it a guess");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aTowerThatSendsNothingHasNoHearingArea(GameTestHelper helper) {
        Antenna mast = pin(0, DraftAntenna.DIPOLE).standing(Level.OVERWORLD, new Ground(FLAT));
        DraftTower listening = new DraftTower(mast, List.of(), List.of(DraftAntenna.DIPOLE.usualFrequency()));
        check(helper, DraftReach.mostBlocks(listening, Level.OVERWORLD, new Ground(FLAT), SIGNAL, SETTINGS) == 0,
                "nobody hears a tower that only listens");
        DraftTower bare = new DraftTower(pin(0, DraftAntenna.TOWER).standing(Level.OVERWORLD, new Ground(FLAT)),
                List.of(DraftAntenna.DIPOLE.usualFrequency()), List.of());
        check(helper, DraftReach.mostBlocks(bare, Level.OVERWORLD, new Ground(FLAT), SIGNAL, SETTINGS) == 0,
                "or one that sends FM without a dipole");
        helper.succeed();
    }

    private static void ask(TerrainMemory memory, GroundSheet.Key key, AtomicReference<GroundSheet> into) {
        memory.survey(key.x() * key.tiles(), key.z() * key.tiles(), key.tiles(), GroundSheet.CELLS,
                heights -> into.set(new GroundSheet(key, heights)));
    }
}

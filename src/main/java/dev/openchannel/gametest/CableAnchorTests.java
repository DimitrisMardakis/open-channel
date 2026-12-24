package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.CableAnchorBlock;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.cable.AnchorRows;
import dev.openchannel.cable.CableDrum;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.item.PatchCableItem;
import dev.openchannel.rack.Cabling;
import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.RackModuleItem;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.Wire;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.Feeder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import dev.openchannel.rack.CableColours;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Items;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CableAnchorTests {
    private static final BlockPos LEFT = new BlockPos(0, 1, 0);
    private static final BlockPos RIGHT = new BlockPos(3, 1, 0);
    private static final BlockPos ONE = new BlockPos(1, 3, 1);
    private static final BlockPos TWO = new BlockPos(2, 3, 1);
    private static final BlockPos FOOT = new BlockPos(3, 1, 3);

    private CableAnchorTests() {}

    private static void anchor(GameTestHelper helper, BlockPos at) {
        helper.setBlock(at.above(), Blocks.STONE);
        helper.setBlock(at, ModBlocks.CABLE_ANCHOR.get().defaultBlockState()
                .setValue(CableAnchorBlock.FACING, Direction.DOWN));
    }

    private static RackBlockEntity rack(GameTestHelper helper, BlockPos at, Item... modules) {
        helper.setBlock(at, ModBlocks.EQUIPMENT_RACK.get());
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(at);
        for (int i = 0; i < modules.length; i++) rack.insert(i * 2, new ItemStack(modules[i]));
        return rack;
    }

    private static Cabling.ModulePort port(GameTestHelper helper, BlockPos at, int bay, String name) {
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(at);
        var ports = ((RackModuleItem) rack.moduleAt(bay).getItem()).behaviour().ports();
        for (int i = 0; i < ports.size(); i++) {
            if (ports.get(i).name().equals(name)) {
                return new Cabling.ModulePort(new ModuleNode.Id(helper.absolutePos(at), bay), i);
            }
        }
        throw new IllegalArgumentException(name);
    }

    private static RackModuleStore store(GameTestHelper helper) {
        return RackModuleStore.of(helper.getLevel());
    }

    private static int dropped(GameTestHelper helper, Item item) {
        AABB around = new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(8);
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, around, one -> one.getItem().is(item)).stream()
                .mapToInt(one -> one.getItem().getCount()).sum();
    }

    private static void tower(GameTestHelper helper) {
        helper.setBlock(FOOT, ModBlocks.ANTENNA_BASE.get());
        for (int i = 1; i <= 4; i++) {
            helper.setBlock(FOOT.above(i), ModBlocks.TEST_LATTICE.get().defaultBlockState()
                    .setValue(TestLatticeBlock.CABLE, LatticeCable.HARDLINE));
        }
    }

    private static void use(Player player, BlockHitResult hit) {
        player.getMainHandItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
    }

    private static BlockHitResult onPort(GameTestHelper helper, BlockPos at, Cabling.ModulePort port) {
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(at);
        Direction back = RackFace.socketSide(rack.getBlockState().getValue(RackBlock.FACING));
        var behaviour = ((RackModuleItem) rack.moduleAt(port.node().bay()).getItem()).behaviour();
        BlockPos there = helper.absolutePos(at);
        return new BlockHitResult(RackFace.portPoint(there, back, port.node().bay(), behaviour.ports().get(port.port()), 0),
                back, there, false);
    }

    private static BlockHitResult onAnchor(GameTestHelper helper, BlockPos at) {
        BlockPos there = helper.absolutePos(at);
        return new BlockHitResult(Vec3.atCenterOf(there), Direction.DOWN, there, false);
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aCableIsHungOverAnchorsByHand(GameTestHelper helper) {
        rack(helper, LEFT, ModItems.RECEIVER.get());
        rack(helper, RIGHT, ModItems.TRANSMITTER.get());
        anchor(helper, ONE);
        anchor(helper, TWO);
        helper.runAfterDelay(5, () -> {
            Player player = helper.makeMockPlayer(GameType.SURVIVAL);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.PATCH_CABLE.get(), 2));
            use(player, onAnchor(helper, ONE));
            check(helper, PatchCableItem.pending(player.getMainHandItem()) == null, "an anchor is no first end");
            use(player, onPort(helper, RIGHT, port(helper, RIGHT, 0, "Audio")));
            use(player, onAnchor(helper, ONE));
            use(player, onAnchor(helper, ONE));
            check(helper, PatchCableItem.over(player.getMainHandItem()).isEmpty(), "a second click takes it off again");
            use(player, onAnchor(helper, TWO));
            use(player, onAnchor(helper, ONE));
            use(player, onPort(helper, LEFT, port(helper, LEFT, 0, "Audio")));
            check(helper, player.getMainHandItem().getCount() == 1, "one patch cable, however many anchors");
            check(helper, PatchCableItem.over(player.getMainHandItem()).isEmpty(), "the next cable starts clean");
            List<Wire> wires = store(helper).wiresOver(helper.absolutePos(ONE));
            check(helper, wires.size() == 1, "one cable hangs there: " + wires);
            List<BlockPos> order = List.of(helper.absolutePos(ONE), helper.absolutePos(TWO));
            boolean fromLeft = helper.absolutePos(LEFT).equals(wires.getFirst().from().at());
            check(helper, wires.getFirst().over().equals(fromLeft ? order : order.reversed()),
                    "the anchors are in order from its first end: " + wires);
            var registries = helper.getLevel().registryAccess();
            RackModuleStore loaded = RackModuleStore.load(store(helper).save(new CompoundTag(), registries), registries);
            check(helper, loaded.wiresOver(helper.absolutePos(TWO)).equals(wires), "and they survive a save");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aBrokenAnchorLetsGoButTheCableStaysPluggedIn(GameTestHelper helper) {
        rack(helper, LEFT, ModItems.RECEIVER.get());
        rack(helper, RIGHT, ModItems.TRANSMITTER.get());
        anchor(helper, ONE);
        anchor(helper, TWO);
        helper.runAfterDelay(5, () -> {
            BlockPos one = helper.absolutePos(ONE), two = helper.absolutePos(TWO);
            Cabling.Result got = Cabling.connect(helper.getLevel(), port(helper, LEFT, 0, "Audio"), List.of(one, two),
                    port(helper, RIGHT, 0, "Audio"));
            check(helper, got == Cabling.Result.DONE, "over two anchors: " + got);
            helper.destroyBlock(ONE.above());
            helper.assertBlockPresent(Blocks.AIR, ONE);
            List<Wire> left = store(helper).wiresOver(two);
            check(helper, left.size() == 1 && left.getFirst().over().equals(List.of(two)),
                    "an anchor falls with its ceiling and the cable keeps the other one: " + left);
            check(helper, dropped(helper, ModItems.PATCH_CABLE.get()) == 0, "no cable drops");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aRouteCountsByItsWholeLength(GameTestHelper helper) {
        rack(helper, LEFT, ModItems.RECEIVER.get());
        rack(helper, RIGHT, ModItems.TRANSMITTER.get());
        helper.runAfterDelay(5, () -> {
            BlockPos far = helper.absolutePos(LEFT).offset(0, 9, 0);
            Cabling.Result got = Cabling.connect(helper.getLevel(), port(helper, LEFT, 0, "Audio"), List.of(far),
                    port(helper, RIGHT, 0, "Audio"));
            check(helper, got == Cabling.Result.TOO_LONG, "nine blocks up and back is over sixteen: " + got);
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void coaxOverAnAnchorCostsTheDetourAndGivesItBack(GameTestHelper helper) {
        tower(helper);
        Checks.landlineRack(helper, LEFT);
        anchor(helper, ONE);
        helper.runAfterDelay(5, () -> {
            BlockPos one = helper.absolutePos(ONE), foot = helper.absolutePos(FOOT), left = helper.absolutePos(LEFT);
            int straight = left.distManhattan(foot) - 1, around = left.distManhattan(one) + one.distManhattan(foot) - 1;
            Cabling.ModulePort coax = port(helper, LEFT, 0, "Coax");
            Cabling.Base base = new Cabling.Base(foot);
            check(helper, around > straight, "the anchor is a detour");
            check(helper, Cabling.layCoax(helper.getLevel(), base, List.of(one), coax, Feeder.THIN, around - 1)
                    == Cabling.Result.COAX_NOT_ENOUGH, "one short for the detour");
            check(helper, Cabling.layCoax(helper.getLevel(), base, List.of(one), coax, Feeder.THIN, around)
                    == Cabling.Result.DONE, "and enough");
            helper.setBlock(ONE, Blocks.AIR);
            Item thin = ModItems.TEST_CABLE_THIN.get();
            check(helper, dropped(helper, thin) == around - straight, "the spare cable drops: " + dropped(helper, thin));
            helper.setBlock(FOOT, Blocks.AIR);
            check(helper, dropped(helper, thin) == around, "and the rest with the base: " + dropped(helper, thin));
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void cablesDropWhenWhatTheyArePluggedIntoGoes(GameTestHelper helper) {
        RackBlockEntity left = rack(helper, LEFT, ModItems.RECEIVER.get(), ModItems.RECEIVER.get());
        rack(helper, RIGHT, ModItems.TRANSMITTER.get(), ModItems.TRANSMITTER.get());
        helper.runAfterDelay(5, () -> {
            for (int bay = 0; bay < 4; bay += 2) {
                check(helper, Cabling.connect(helper.getLevel(), port(helper, LEFT, bay, "Audio"),
                        port(helper, RIGHT, bay, "Audio")) == Cabling.Result.DONE, "a cable in bay " + bay);
            }
            Item patch = ModItems.PATCH_CABLE.get();
            left.removeAt(0);
            check(helper, dropped(helper, patch) == 1, "taking a module out drops its cable: " + dropped(helper, patch));
            helper.setBlock(RIGHT, Blocks.AIR);
            check(helper, dropped(helper, patch) == 2, "breaking a rack drops the rest: " + dropped(helper, patch));
            helper.succeed();
        });
    }

    private static List<Wire> bundle(BlockPos anchor, Direction facing, Feeder... tiers) {
        boolean acrossX = facing.getAxis() == Direction.Axis.X;
        BlockPos from = anchor.relative(acrossX ? Direction.SOUTH : Direction.EAST, 4);
        BlockPos to = anchor.relative(acrossX ? Direction.NORTH : Direction.WEST, 4);
        List<Wire> wires = new ArrayList<>();
        for (Feeder tier : tiers) {
            wires.add(Wire.coax(Wire.End.of(new ModuleNode.Id(from, wires.size()), 0),
                    Wire.End.of(new ModuleNode.Id(to, wires.size()), 0), tier).over(List.of(anchor)));
        }
        return wires;
    }

    private static Feeder[] many(int count, Feeder tier) {
        Feeder[] tiers = new Feeder[count];
        Arrays.fill(tiers, tier);
        return tiers;
    }

    private static List<Direction.Axis> bars(Direction facing) {
        return Arrays.stream(Direction.Axis.values()).filter(axis -> axis != facing.getAxis()).toList();
    }

    private static List<CableDrum> drums(GameTestHelper helper, BlockPos anchor, Direction facing, Direction.Axis bar,
                                         List<Wire> wires) {
        Map<Wire, AnchorRows.Spot> spots = AnchorRows.spots(anchor, bar, wires);
        for (Wire wire : wires) {
            AnchorRows.Spot spot = spots.get(wire);
            double half = AnchorRows.pixels(wire.coax()) / 32.0, high = AnchorRows.DRUM / 32 + spot.out() + half;
            check(helper, Math.abs(spot.across()) + half <= 6.7001 / 16, "between the plates: " + spot);
            check(helper, high < AnchorRows.DRUM_HEIGHT / 16, "with room to the wall behind it: " + spot);
        }
        return wires.stream().map(wire -> AnchorRows.drum(anchor, facing, bar, spots.get(wire))).toList();
    }

    private static double apart(CableDrum a, CableDrum b) {
        return Math.hypot(a.axis().distanceTo(b.axis()), a.radius() - b.radius());
    }

    @GameTest(template = "empty")
    public static void cablesOnAnAnchorSitSideBySide(GameTestHelper helper) {
        BlockPos anchor = new BlockPos(5, 5, 5);
        for (Direction facing : Direction.values()) {
            for (Direction.Axis bar : bars(facing)) {
                for (Feeder[] tiers : List.of(many(OpenChannelConfig.DEFAULT_ANCHOR_THIN_CABLES, Feeder.NONE),
                        many(OpenChannelConfig.DEFAULT_ANCHOR_SHIELDED_CABLES, Feeder.SHIELDED),
                        many(OpenChannelConfig.DEFAULT_ANCHOR_HARDLINE_CABLES, Feeder.HARDLINE),
                        new Feeder[]{Feeder.NONE, Feeder.HARDLINE, Feeder.THIN, Feeder.SHIELDED, Feeder.THIN})) {
                    List<CableDrum> drums = drums(helper, anchor, facing, bar, bundle(anchor, facing, tiers));
                    for (int a = 0; a < drums.size(); a++) {
                        for (int b = 0; b < a; b++) {
                            double apart = apart(drums.get(a), drums.get(b));
                            double least = (AnchorRows.pixels(tiers[a]) + AnchorRows.pixels(tiers[b])) / 32.0;
                            check(helper, apart > least, facing + ": " + a + " and " + b + " are " + apart + " apart");
                        }
                    }
                }
                for (Feeder tier : Feeder.values()) {
                    List<CableDrum> crowded = drums(helper, anchor, facing, bar, bundle(anchor, facing, many(64, tier)));
                    check(helper, Set.copyOf(crowded).size() == 64, "even 64 cables each get a spot of their own");
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void cablesOnAnAnchorAreSortedByWhereTheyGo(GameTestHelper helper) {
        BlockPos anchor = new BlockPos(5, 5, 5);
        List<Wire> wires = new ArrayList<>();
        for (int side : new int[]{3, -4, 0}) {
            wires.add(Wire.of(Wire.End.of(new ModuleNode.Id(anchor.offset(side, 0, 5), 0), 0),
                    Wire.End.of(new ModuleNode.Id(anchor.offset(side, 0, -5), 0), 0)).over(List.of(anchor)));
        }
        Map<Wire, AnchorRows.Spot> spots = AnchorRows.spots(anchor, Direction.Axis.X, wires);
        double right = spots.get(wires.get(0)).across(), left = spots.get(wires.get(1)).across();
        double middle = spots.get(wires.get(2)).across();
        check(helper, left < middle && middle < right, "no cable has to cross another: " + left + ", " + middle + ", " + right);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void anAnchorsDrumLiesAcrossTheView(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 1, 1);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        for (Direction facing : Direction.values()) {
            BlockPos behind = at.relative(facing.getOpposite());
            helper.setBlock(behind, Blocks.STONE);
            for (float[] look : new float[][]{{0, 30}, {90, 30}, {180, -30}, {270, -30}, {45, 80}, {200, -80}, {20, 10}, {110, 10}}) {
                player.setYRot(look[0]);
                player.setXRot(look[1]);
                ItemStack stack = new ItemStack(ModBlocks.CABLE_ANCHOR_ITEM.get());
                player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                BlockPos wall = helper.absolutePos(behind);
                stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(
                        Vec3.atCenterOf(wall).relative(facing, 0.5), facing, wall, false)));
                BlockState state = helper.getBlockState(at);
                check(helper, state.is(ModBlocks.CABLE_ANCHOR.get()) && state.getValue(CableAnchorBlock.FACING) == facing,
                        "it hangs on the " + facing + " side: " + state);
                Direction.Axis bar = CableAnchorBlock.bar(state);
                Vec3 view = player.getViewVector(1);
                Direction.Axis other = bars(facing).stream().filter(axis -> axis != bar).findFirst().orElseThrow();
                check(helper, bar != facing.getAxis() && Math.abs(view.get(other)) >= Math.abs(view.get(bar)) - 1.0e-6,
                        "the drum lies across the view: " + bar + " for " + view);
                var outline = state.getShape(helper.getLevel(), helper.absolutePos(at)).bounds();
                check(helper, outline.min(bar) == 0 && outline.max(bar) == 1 && outline.max(other) - outline.min(other) < 0.5,
                        "and so does the outline: " + outline);
                check(helper, facing.getAxisDirection() == Direction.AxisDirection.POSITIVE
                        ? outline.min(facing.getAxis()) == 0 : outline.max(facing.getAxis()) == 1, "against its wall");
                for (var rotation : net.minecraft.world.level.block.Rotation.values()) {
                    BlockState rotated = state.rotate(helper.getLevel(), helper.absolutePos(at), rotation);
                    Direction wasAlong = Direction.get(Direction.AxisDirection.POSITIVE, bar);
                    check(helper, CableAnchorBlock.bar(rotated) == rotation.rotate(wasAlong).getAxis(), "it rotates along");
                }
                helper.setBlock(at, Blocks.AIR);
            }
            helper.setBlock(behind, Blocks.AIR);
        }
        helper.succeed();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aTurnedAnchorKeepsItsCables(GameTestHelper helper) {
        rack(helper, LEFT, ModItems.RECEIVER.get());
        rack(helper, RIGHT, ModItems.TRANSMITTER.get());
        anchor(helper, ONE);
        helper.runAfterDelay(5, () -> {
            BlockPos one = helper.absolutePos(ONE);
            check(helper, Cabling.connect(helper.getLevel(), port(helper, LEFT, 0, "Audio"), List.of(one),
                    port(helper, RIGHT, 0, "Audio")) == Cabling.Result.DONE, "a cable over the anchor");
            Player player = helper.makeMockPlayer(GameType.SURVIVAL);
            Direction.Axis before = CableAnchorBlock.bar(helper.getBlockState(ONE));
            helper.getBlockState(ONE).useWithoutItem(helper.getLevel(), player, onAnchor(helper, ONE));
            check(helper, CableAnchorBlock.bar(helper.getBlockState(ONE)) == before, "a plain click does nothing");
            player.setShiftKeyDown(true);
            helper.getBlockState(ONE).useWithoutItem(helper.getLevel(), player, onAnchor(helper, ONE));
            check(helper, CableAnchorBlock.bar(helper.getBlockState(ONE)) != before, "sneaking turns the drum");
            check(helper, store(helper).wiresOver(one).size() == 1, "and the cable stays on it");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void anAnchorTakesUpToItsLimitOfEachCable(GameTestHelper helper) {
        BlockPos anchor = new BlockPos(5, 5, 5);
        for (Feeder tier : Feeder.values()) {
            int most = OpenChannelConfig.anchorCables(tier);
            check(helper, AnchorRows.fits(bundle(anchor, Direction.DOWN, many(most, tier))), most + " of " + tier);
            check(helper, !AnchorRows.fits(bundle(anchor, Direction.DOWN, many(most + 1, tier))), "no more of " + tier);
        }
        List<Feeder> mixed = new ArrayList<>(List.of(many(OpenChannelConfig.anchorCables(Feeder.THIN), Feeder.THIN)));
        mixed.add(Feeder.HARDLINE);
        check(helper, !AnchorRows.fits(bundle(anchor, Direction.DOWN, mixed.toArray(Feeder[]::new))),
                "cables of different sizes share the room");
        helper.succeed();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aLowerLimitLeavesTheCablesOnAnAnchorAlone(GameTestHelper helper) {
        rack(helper, LEFT, ModItems.RECEIVER.get(), ModItems.RECEIVER.get());
        rack(helper, LEFT.above(), ModItems.RECEIVER.get());
        rack(helper, RIGHT, ModItems.TRANSMITTER.get(), ModItems.TRANSMITTER.get());
        rack(helper, RIGHT.above(), ModItems.TRANSMITTER.get());
        anchor(helper, ONE);
        helper.runAfterDelay(5, () -> {
            BlockPos one = helper.absolutePos(ONE);
            Cabling.ModulePort first = port(helper, LEFT, 0, "Audio"), firstTo = port(helper, RIGHT, 0, "Audio");
            check(helper, Cabling.connect(helper.getLevel(), first, List.of(one), firstTo) == Cabling.Result.DONE, "one");
            check(helper, Cabling.connect(helper.getLevel(), port(helper, LEFT, 2, "Audio"), List.of(one),
                    port(helper, RIGHT, 2, "Audio")) == Cabling.Result.DONE, "two");
            Cabling.ModulePort third = port(helper, LEFT.above(), 0, "Audio");
            Cabling.ModulePort thirdTo = port(helper, RIGHT.above(), 0, "Audio");
            List<Wire> before = store(helper).wiresOver(one);
            int was = OpenChannelConfig.ANCHOR_THIN_CABLES.get();
            try {
                OpenChannelConfig.ANCHOR_THIN_CABLES.set(1);
                check(helper, store(helper).wiresOver(one).equals(before) && before.size() == 2,
                        "both cables stay over the anchor");
                var registries = helper.getLevel().registryAccess();
                RackModuleStore loaded = RackModuleStore.load(store(helper).save(new CompoundTag(), registries), registries);
                check(helper, loaded.wiresOver(one).equals(before), "after a restart as well");
                drums(helper, one, Direction.DOWN, Direction.Axis.X, before);
                check(helper, Cabling.connect(helper.getLevel(), third, List.of(one), thirdTo)
                        == Cabling.Result.ANCHOR_FULL, "it takes no more");
                check(helper, Cabling.connect(helper.getLevel(), third, thirdTo) == Cabling.Result.DONE,
                        "other cables are not affected");
                check(helper, Cabling.unplug(helper.getLevel(), first) == 1, "a cable still comes off");
                check(helper, store(helper).wiresOver(one).size() == 1, "and the other one stays");
                check(helper, Cabling.connect(helper.getLevel(), first, List.of(one), firstTo)
                        == Cabling.Result.ANCHOR_FULL, "one is the limit now");
                OpenChannelConfig.ANCHOR_THIN_CABLES.set(2);
                check(helper, Cabling.connect(helper.getLevel(), first, List.of(one), firstTo) == Cabling.Result.DONE,
                        "a higher limit makes room again at once");
            } finally {
                OpenChannelConfig.ANCHOR_THIN_CABLES.set(was);
            }
            helper.succeed();
        });
    }

    private static Wire only(GameTestHelper helper) {
        List<Wire> wires = store(helper).wiresOver(helper.absolutePos(TWO));
        check(helper, wires.size() == 1, "one cable hangs there: " + wires);
        return wires.getFirst();
    }

    private static Player holding(GameTestHelper helper, Item item, int count) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(ONE)));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item, count));
        return player;
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aCarpetColoursTheCableAndTheColourStays(GameTestHelper helper) {
        rack(helper, LEFT, ModItems.RECEIVER.get());
        RackBlockEntity right = rack(helper, RIGHT, ModItems.TRANSMITTER.get());
        anchor(helper, ONE);
        anchor(helper, TWO);
        helper.runAfterDelay(5, () -> {
            BlockPos one = helper.absolutePos(ONE), two = helper.absolutePos(TWO);
            Cabling.connect(helper.getLevel(), port(helper, LEFT, 0, "Audio"), List.of(one, two), port(helper, RIGHT, 0, "Audio"));
            Vec3 at = Vec3.atCenterOf(one);
            Wire bare = only(helper);
            check(helper, bare.colour() == null, "a new cable has no colour");
            Player player = holding(helper, Items.RED_CARPET, 3);
            CableColours.Click click = CableColours.Click.on(bare, at, false);
            check(helper, CableColours.use(helper.getLevel(), player, click) == CableColours.Result.DONE, "it takes the colour");
            Wire red = only(helper);
            check(helper, red.colour() == DyeColor.RED && red.plain().equals(bare), "only the colour changed: " + red);
            check(helper, Wire.ORDER.compare(red, bare) == 0, "the colour is no reason to lay it another way");
            check(helper, player.getMainHandItem().getCount() == 2, "it takes one carpet");
            check(helper, CableColours.use(helper.getLevel(), player, click) == CableColours.Result.SAME
                    && player.getMainHandItem().getCount() == 2, "the same colour again costs nothing");
            var registries = helper.getLevel().registryAccess();
            RackModuleStore loaded = RackModuleStore.load(store(helper).save(new CompoundTag(), registries), registries);
            check(helper, loaded.wiresOver(two).equals(List.of(red)), "it survives a save");
            RackBlockEntity seen = new RackBlockEntity(right.getBlockPos(), right.getBlockState());
            seen.loadWithComponents(right.getUpdateTag(registries), registries);
            check(helper, seen.clientWires().contains(red), "players get to see it: " + seen.clientWires());
            helper.setBlock(ONE, Blocks.AIR);
            check(helper, only(helper).equals(red.without(one)) && only(helper).colour() == DyeColor.RED,
                    "it stays when an anchor goes: " + only(helper));
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.LIGHT_BLUE_CARPET));
            check(helper, CableColours.use(helper.getLevel(), player, click) == CableColours.Result.DONE
                    && only(helper).colour() == DyeColor.LIGHT_BLUE && player.getOffhandItem().isEmpty(), "the other hand works too");
            Player builder = holding(helper, Items.BLUE_CARPET, 1);
            builder.getAbilities().instabuild = true;
            check(helper, CableColours.use(helper.getLevel(), builder, click) == CableColours.Result.DONE
                    && builder.getMainHandItem().getCount() == 1, "free in creative");
            Player stripper = holding(helper, Items.LIME_CARPET, 1);
            check(helper, CableColours.use(helper.getLevel(), stripper, CableColours.Click.on(only(helper), at, true))
                    == CableColours.Result.DONE && only(helper).colour() == null
                    && stripper.getMainHandItem().getCount() == 1, "sneaking takes the colour off and no carpet");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aMadeUpColourPacketChangesNothing(GameTestHelper helper) {
        rack(helper, LEFT, ModItems.RECEIVER.get());
        rack(helper, RIGHT, ModItems.TRANSMITTER.get());
        anchor(helper, TWO);
        helper.runAfterDelay(5, () -> {
            Cabling.connect(helper.getLevel(), port(helper, LEFT, 0, "Audio"), List.of(helper.absolutePos(TWO)),
                    port(helper, RIGHT, 0, "Audio"));
            Wire wire = only(helper);
            Vec3 at = Vec3.atCenterOf(helper.absolutePos(TWO));
            CableColours.Click good = CableColours.Click.on(wire, at, false);
            Player player = holding(helper, Items.RED_CARPET, 1);
            Player far = holding(helper, Items.RED_CARPET, 1);
            far.setPos(at.add(20, 0, 0));
            Player visitor = holding(helper, Items.RED_CARPET, 1);
            visitor.getAbilities().mayBuild = false;
            Map<CableColours.Result, CableColours.Result> got = new java.util.EnumMap<>(CableColours.Result.class);
            got.put(CableColours.Result.NO_CARPET, CableColours.use(helper.getLevel(), holding(helper, Items.STONE, 1), good));
            got.put(CableColours.Result.NOT_ALLOWED, CableColours.use(helper.getLevel(), visitor, good));
            got.put(CableColours.Result.TOO_FAR, CableColours.use(helper.getLevel(), far, good));
            got.put(CableColours.Result.NO_CABLE, CableColours.use(helper.getLevel(), player,
                    new CableColours.Click(good.rack(), good.bay(), good.port() + 9, good.leaving(), at, false)));
            got.forEach((wanted, result) -> check(helper, wanted == result, "wanted " + wanted + ", got " + result));
            Player elsewhere = holding(helper, Items.RED_CARPET, 1);
            elsewhere.setPos(at.add(40, 0, 0));
            check(helper, CableColours.use(helper.getLevel(), elsewhere, CableColours.Click.on(wire, at.add(40, 0, 0), false))
                    == CableColours.Result.TOO_FAR, "a cable isn't where its anchors aren't");
            check(helper, CableColours.use(helper.getLevel(), player, CableColours.Click.on(wire,
                    new Vec3(Double.NaN, 0, 0), false)) == CableColours.Result.TOO_FAR, "nor nowhere");
            check(helper, only(helper).equals(wire) && player.getMainHandItem().getCount() == 1, "nothing changed");
            var buffer = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            var sent = new dev.openchannel.network.CableColourPayload(good);
            dev.openchannel.network.CableColourPayload.STREAM_CODEC.encode(buffer, sent);
            check(helper, sent.equals(dev.openchannel.network.CableColourPayload.STREAM_CODEC.decode(buffer)), "a good one arrives whole");
            helper.succeed();
        });
    }
}

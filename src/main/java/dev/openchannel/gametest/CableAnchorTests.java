package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.CableAnchorBlock;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.cable.AnchorRows;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.item.PatchCableItem;
import dev.openchannel.rack.Cabling;
import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.RackModuleItem;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.Wire;
import dev.openchannel.rack.modules.LandlineRack;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.Feeder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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

    private static List<Vec3> holds(GameTestHelper helper, BlockPos anchor, Direction facing, List<Wire> wires) {
        Map<Wire, AnchorRows.Spot> spots = AnchorRows.spots(wires);
        List<Vec3> holds = wires.stream().map(wire -> AnchorRows.hold(anchor, facing, wires, spots.get(wire))).toList();
        for (Vec3 hold : holds) check(helper, new AABB(anchor).contains(hold), "inside the anchor: " + hold);
        return holds;
    }

    @GameTest(template = "empty")
    public static void cablesOnAnAnchorSitSideBySide(GameTestHelper helper) {
        BlockPos anchor = new BlockPos(5, 5, 5);
        for (Direction facing : Direction.values()) {
            for (Feeder[] tiers : List.of(many(OpenChannelConfig.DEFAULT_ANCHOR_THIN_CABLES, Feeder.NONE),
                    many(OpenChannelConfig.DEFAULT_ANCHOR_SHIELDED_CABLES, Feeder.SHIELDED),
                    many(OpenChannelConfig.DEFAULT_ANCHOR_HARDLINE_CABLES, Feeder.HARDLINE),
                    new Feeder[]{Feeder.NONE, Feeder.HARDLINE, Feeder.THIN, Feeder.SHIELDED, Feeder.THIN})) {
                List<Wire> wires = bundle(anchor, facing, tiers);
                List<Vec3> holds = holds(helper, anchor, facing, wires);
                for (int a = 0; a < holds.size(); a++) {
                    for (int b = 0; b < a; b++) {
                        double apart = holds.get(a).distanceTo(holds.get(b));
                        double least = (AnchorRows.pixels(tiers[a]) + AnchorRows.pixels(tiers[b])) / 32.0;
                        check(helper, apart > least, facing + ": " + a + " and " + b + " are " + apart + " apart");
                    }
                }
            }
            for (Feeder tier : Feeder.values()) {
                List<Vec3> crowded = holds(helper, anchor, facing, bundle(anchor, facing, many(64, tier)));
                check(helper, Set.copyOf(crowded).size() == 64, "even 64 cables each get a spot of their own");
            }
        }
        helper.succeed();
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
                holds(helper, one, Direction.DOWN, before);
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
}

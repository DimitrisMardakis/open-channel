package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaBaseBlockEntity;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.MainframeBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.rack.modules.AntennaController;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.Frequency;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaMode;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ControllerBindingTests {
    private static final BlockPos FOOT = new BlockPos(0, 1, 0);
    private static final BlockPos CABLE = new BlockPos(1, 1, 0);
    private static final BlockPos CABINET = new BlockPos(2, 1, 0);
    private static final BlockPos RACK = new BlockPos(2, 2, 0);
    private static final BlockPos FOOT_TWO = new BlockPos(2, 1, 1);
    private static final Frequency A = Frequency.ofHundredths(9835);
    private static final Frequency B = Frequency.ofHundredths(10110);

    private ControllerBindingTests() {}

    private static BlockState lattice(LatticeCable cable) {
        return ModBlocks.TEST_LATTICE.get().defaultBlockState().setValue(TestLatticeBlock.CABLE, cable);
    }

    private static void tower(GameTestHelper helper, BlockPos foot, int height) {
        helper.setBlock(foot, ModBlocks.ANTENNA_BASE.get());
        for (int i = 1; i <= height; i++) helper.setBlock(foot.above(i), lattice(LatticeCable.HARDLINE));
    }

    private static void site(GameTestHelper helper) {
        tower(helper, FOOT, 4);
        helper.setBlock(CABLE, ModBlocks.SHIELDED_LANDLINE.get());
        Checks.mainframe(helper, CABINET);
        helper.setBlock(RACK, ModBlocks.EQUIPMENT_RACK.get());
    }

    private static RackBlockEntity rack(GameTestHelper helper) {
        return (RackBlockEntity) helper.getBlockEntity(RACK);
    }

    private static ItemStack controller() {
        return new ItemStack(ModItems.ANTENNA_CONTROLLER.get());
    }

    private static AntennaStore store(GameTestHelper helper) {
        return AntennaStore.of(helper.getLevel());
    }

    private static UUID siteId(GameTestHelper helper) {
        return MainframeBlock.siteIdAt(helper.getLevel().dimension(), helper.absolutePos(CABINET));
    }

    @Nullable
    private static Antenna standingAt(GameTestHelper helper, BlockPos relative) {
        Vec3 want = Vec3.atCenterOf(helper.absolutePos(relative));
        for (Antenna antenna : store(helper).antennas(helper.getLevel())) {
            if (antenna.controller().distanceToSqr(want) < 1.0e-6) return antenna;
        }
        return null;
    }

    private static AntennaBaseBlockEntity base(GameTestHelper helper, BlockPos relative) {
        return (AntennaBaseBlockEntity) helper.getBlockEntity(relative);
    }

    private static boolean claim(GameTestHelper helper, BlockPos rack, int bay, UUID player) {
        return AntennaController.claim(helper.getLevel(), helper.absolutePos(rack), bay, player);
    }

    private static AntennaController.Result bind(GameTestHelper helper, BlockPos rack, int bay, BlockPos base) {
        return AntennaController.bind(helper.getLevel(), helper.absolutePos(rack), bay, helper.absolutePos(base));
    }

    private static AntennaController.Result clear(GameTestHelper helper, BlockPos rack, int bay) {
        return AntennaController.clear(helper.getLevel(), helper.absolutePos(rack), bay);
    }

    private static AntennaController.Result rename(GameTestHelper helper, BlockPos rack, int bay, String name) {
        return AntennaController.rename(helper.getLevel(), helper.absolutePos(rack), bay, name);
    }

    private static AntennaController.Result setMode(GameTestHelper helper, BlockPos rack, int bay,
                                                    AntennaMode mode) {
        return AntennaController.setMode(helper.getLevel(), helper.absolutePos(rack), bay, mode);
    }

    private static AntennaController.Result putFrequency(GameTestHelper helper, BlockPos rack, int bay,
                                                         @Nullable Frequency replacing, Frequency now) {
        return AntennaController.putFrequency(helper.getLevel(), helper.absolutePos(rack), bay, replacing, now);
    }

    private static AntennaController.Result removeFrequency(GameTestHelper helper, BlockPos rack, int bay,
                                                            Frequency frequency) {
        return AntennaController.removeFrequency(helper.getLevel(), helper.absolutePos(rack), bay, frequency);
    }

    private static AntennaController.Result blockFrequency(GameTestHelper helper, BlockPos rack, int bay,
                                                           Frequency frequency, boolean blocked) {
        return AntennaController.blockFrequency(helper.getLevel(), helper.absolutePos(rack), bay, frequency,
                blocked);
    }

    private static AntennaController.Result setEverything(GameTestHelper helper, BlockPos rack, int bay,
                                                          boolean everything) {
        return AntennaController.setEverything(helper.getLevel(), helper.absolutePos(rack), bay, everything);
    }

    private static AntennaController.Result setKey(GameTestHelper helper, BlockPos rack, int bay, String key) {
        return AntennaController.setKey(helper.getLevel(), helper.absolutePos(rack), bay, key);
    }

    private static AntennaController.Result setLocked(GameTestHelper helper, BlockPos rack, int bay, UUID player,
                                                      boolean locked) {
        return AntennaController.setLocked(helper.getLevel(), helper.absolutePos(rack), bay, player, locked);
    }

    private static AntennaController.Result checkStructure(GameTestHelper helper, BlockPos rack, int bay) {
        return AntennaController.checkStructure(helper.getLevel(), helper.absolutePos(rack), bay);
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aControllerBindsToABaseOnItsOwnSite(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            RackBlockEntity rack = rack(helper);
            check(helper, rack.insert(0, controller()), "a controller unit fits a half rack");
            UUID owner = UUID.randomUUID();
            check(helper, claim(helper, RACK, 0, owner), "the first player to open it owns the unit");
            check(helper, bind(helper, RACK, 0, FOOT) == AntennaController.Result.DONE,
                    "binding to the wired base succeeds");
            ItemStack unit = rack.moduleAt(0);
            check(helper, helper.absolutePos(FOOT).equals(AntennaController.bound(unit)),
                    "the unit remembers its base");
            check(helper, owner.equals(AntennaController.owner(unit)), "and keeps its owner");
            check(helper, standingAt(helper, FOOT) != null && store(helper).snapshotOf(helper.absolutePos(FOOT)) != null,
                    "the base is still a standing antenna on the site");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aControllerBringsABaseWithNoLandlineOntoItsSite(GameTestHelper helper) {
        tower(helper, FOOT, 3);
        Checks.mainframe(helper, CABINET);
        helper.setBlock(RACK, ModBlocks.EQUIPMENT_RACK.get());
        RackBlockEntity rack = rack(helper);
        check(helper, rack.insert(0, controller()), "a controller unit is fitted");
        helper.runAfterDelay(10, () -> {
            check(helper, base(helper, FOOT).cabled() == null, "no landline, so the base is off the site");
            check(helper, bind(helper, RACK, 0, FOOT.above(10)) == AntennaController.Result.BASE_GONE,
                    "a place with no base is refused");
            check(helper, bind(helper, RACK, 0, FOOT) == AntennaController.Result.DONE,
                    "the controller's cable binds the lone base");
            check(helper, helper.absolutePos(FOOT).equals(AntennaController.bound(rack.moduleAt(0))),
                    "and the unit points at the base");
            check(helper, rack.siteId() != null && base(helper, FOOT).cabled() != null
                            && rack.siteId().equals(base(helper, FOOT).cabled().siteId()),
                    "which joins the rack's site through that cable");
            check(helper, AntennaController.clear(helper.getLevel(), helper.absolutePos(RACK), 0)
                    == AntennaController.Result.DONE, "clearing the binding");
            check(helper, base(helper, FOOT).cabled() == null, "takes the base back off the site");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aRackOffASiteCannotBind(GameTestHelper helper) {
        BlockPos lone = new BlockPos(1, 2, 1);
        helper.setBlock(lone, ModBlocks.EQUIPMENT_RACK.get());
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(lone);
        check(helper, rack.insert(0, controller()), "a controller unit is fitted");
        check(helper, bind(helper, lone, 0, FOOT) == AntennaController.Result.NO_SITE,
                "a rack without a mainframe has no site to bind on");
        check(helper, AntennaController.bound(rack.moduleAt(0)) == null, "nothing was bound");
        helper.succeed();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void oneControllerPerBaseAndClearFreesIt(GameTestHelper helper) {
        site(helper);
        tower(helper, FOOT_TWO, 3);
        helper.runAfterDelay(10, () -> {
            check(helper, base(helper, FOOT).cabled() != null, "the first base is wired by cable");
            check(helper, base(helper, FOOT_TWO).cabled() != null, "the second sits against the cabinet");
            RackBlockEntity rack = rack(helper);
            check(helper, rack.insert(0, controller()) && rack.insert(2, controller()),
                    "two controller units fit one rack");
            check(helper, bind(helper, RACK, 0, FOOT) == AntennaController.Result.DONE,
                    "the first controller takes the first base");
            check(helper, bind(helper, RACK, 2, FOOT) == AntennaController.Result.BASE_TAKEN,
                    "a second controller cannot take the same base");
            check(helper, AntennaController.bound(rack.moduleAt(2)) == null, "and stays unbound");
            check(helper, bind(helper, RACK, 2, FOOT_TWO) == AntennaController.Result.DONE,
                    "it can take the other base instead");
            check(helper, clear(helper, RACK, 0) == AntennaController.Result.DONE,
                    "clearing the first controller works");
            check(helper, AntennaController.bound(rack.moduleAt(0)) == null, "and detaches it");
            check(helper, clear(helper, RACK, 0) == AntennaController.Result.NOT_BOUND,
                    "clearing an unbound controller says so");
            check(helper, bind(helper, RACK, 0, FOOT) == AntennaController.Result.DONE,
                    "the freed base can now be bound again");
            check(helper, bind(helper, RACK, 0, FOOT_TWO) == AntennaController.Result.BASE_TAKEN,
                    "but not the one the other controller holds");
            check(helper, store(helper).basesOnSite(siteId(helper)).size() == 2,
                    "both bases are on the site");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void editsGoToTheBoundBaseAndSurviveRemeasuring(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            RackBlockEntity rack = rack(helper);
            check(helper, rack.insert(0, controller()), "a controller is fitted");
            UUID owner = UUID.randomUUID();
            check(helper, bind(helper, RACK, 0, FOOT) == AntennaController.Result.DONE,
                    "bound to the base");
            check(helper, rename(helper, RACK, 0, "Hilltop") == AntennaController.Result.DONE,
                    "rename goes through");
            check(helper, setMode(helper, RACK, 0, AntennaMode.LISTENING) == AntennaController.Result.DONE,
                    "mode goes through");
            check(helper, putFrequency(helper, RACK, 0, null, A) == AntennaController.Result.DONE,
                    "allowed frequency goes through");
            check(helper, putFrequency(helper, RACK, 0, null, B) == AntennaController.Result.DONE,
                    "second frequency goes through");
            check(helper, blockFrequency(helper, RACK, 0, B, true) == AntennaController.Result.DONE,
                    "blocking goes through");
            check(helper, putFrequency(helper, RACK, 0, null, A) == AntennaController.Result.ALREADY_LISTED,
                    "a listed frequency is refused");
            check(helper, setEverything(helper, RACK, 0, false) == AntennaController.Result.DONE,
                    "list mode goes through");
            check(helper, setKey(helper, RACK, 0, "secret") == AntennaController.Result.DONE,
                    "key goes on the unit");
            check(helper, setLocked(helper, RACK, 0, owner, true) == AntennaController.Result.DONE,
                    "locking goes on the unit");

            BlockPos foot = helper.absolutePos(FOOT);
            AntennaStore.Snapshot before = store(helper).snapshotOf(foot);
            check(helper, before != null && "Hilltop".equals(before.name()), "the base holds the name");
            check(helper, before != null && before.mode() == AntennaMode.LISTENING,
                    "the base holds the mode");
            check(helper, before != null && before.frequencies().contains(A) && before.frequencies().size() == 1,
                    "the base shares the allowed frequency");
            check(helper, before != null && before.blocked().contains(B) && before.blocked().size() == 1,
                    "the base shares the blocked frequency");
            check(helper, before != null && !before.everything(), "the base shares list mode");
            check(helper, before != null && before.siteList(), "and it is the shared site list");
            ItemStack unit = rack.moduleAt(0);
            check(helper, "secret".equals(AntennaController.key(unit)), "the unit carries the key");
            check(helper, AntennaController.locked(unit), "and the lock");

            AntennaBaseBlockEntity base = base(helper, FOOT);
            base.remeasure();
            check(helper, checkStructure(helper, RACK, 0) == AntennaController.Result.DONE,
                    "the structure check runs");
            AntennaStore.Snapshot after = store(helper).snapshotOf(foot);
            check(helper, after != null && "Hilltop".equals(after.name()) && after.mode() == AntennaMode.LISTENING,
                    "remeasuring keeps the name and mode");
            check(helper, after != null && after.frequencies().contains(A) && after.frequencies().size() == 1,
                    "remeasuring keeps the allowed list");
            check(helper, after != null && after.blocked().contains(B) && after.blocked().size() == 1,
                    "remeasuring keeps the blocked list");
            check(helper, after != null && !after.everything(), "remeasuring keeps list mode");

            Antenna antenna = standingAt(helper, FOOT);
            check(helper, antenna != null && "Hilltop".equals(antenna.name())
                            && antenna.mode() == AntennaMode.LISTENING,
                    "the network antenna carries the name and mode");
            check(helper, antenna != null && antenna.frequencies().contains(A)
                            && antenna.blocked().contains(B) && !antenna.passesEverything(),
                    "and the frequency plan");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void settingsStayOnTheBaseAcrossUnitSwaps(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            RackBlockEntity rack = rack(helper);
            check(helper, rack.insert(0, controller()), "first controller fitted");
            check(helper, bind(helper, RACK, 0, FOOT) == AntennaController.Result.DONE,
                    "first controller bound");
            check(helper, rename(helper, RACK, 0, "Hilltop") == AntennaController.Result.DONE,
                    "named through the first controller");
            check(helper, putFrequency(helper, RACK, 0, null, A) == AntennaController.Result.DONE,
                    "frequency set through the first controller");
            check(helper, clear(helper, RACK, 0) == AntennaController.Result.DONE,
                    "the first controller lets go");
            BlockPos foot = helper.absolutePos(FOOT);
            AntennaStore.Snapshot kept = store(helper).snapshotOf(foot);
            check(helper, kept != null && "Hilltop".equals(kept.name()) && kept.frequencies().contains(A),
                    "the base keeps its settings after clearing");
            check(helper, rack.removeAt(0).is(ModItems.ANTENNA_CONTROLLER.get()), "the old unit comes out");
            check(helper, rack.insert(0, controller()), "a fresh unit goes in");
            check(helper, bind(helper, RACK, 0, FOOT) == AntennaController.Result.DONE,
                    "the fresh unit binds to the same base");
            AntennaStore.Snapshot seen = store(helper).snapshotOf(foot);
            check(helper, seen != null && "Hilltop".equals(seen.name()) && seen.frequencies().contains(A),
                    "and sees the same settings on the base");
            Antenna antenna = standingAt(helper, FOOT);
            check(helper, antenna != null && "Hilltop".equals(antenna.name()),
                    "the network still knows the base by its name");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void unpluggingABasePullsTheSharedListBackIntoIt(GameTestHelper helper) {
        site(helper);
        tower(helper, FOOT_TWO, 3);
        helper.runAfterDelay(10, () -> {
            RackBlockEntity rack = rack(helper);
            check(helper, rack.insert(0, controller()), "a controller is fitted");
            check(helper, bind(helper, RACK, 0, FOOT) == AntennaController.Result.DONE,
                    "bound to the first base");
            check(helper, rename(helper, RACK, 0, "Hilltop") == AntennaController.Result.DONE,
                    "named");
            check(helper, putFrequency(helper, RACK, 0, null, A) == AntennaController.Result.DONE,
                    "shared frequency added");
            check(helper, setEverything(helper, RACK, 0, false) == AntennaController.Result.DONE,
                    "shared list mode set");
            BlockPos foot = helper.absolutePos(FOOT);
            BlockPos footTwo = helper.absolutePos(FOOT_TWO);
            AntennaStore.Snapshot other = store(helper).snapshotOf(footTwo);
            check(helper, other != null && other.siteList() && other.frequencies().contains(A)
                            && !other.everything(),
                    "the other base shares the site list");
            check(helper, AntennaController.clear(helper.getLevel(), helper.absolutePos(RACK), 0)
                    == AntennaController.Result.DONE, "the controller lets go, so only the landline holds it");

            helper.setBlock(CABLE, Blocks.AIR);
            helper.runAfterDelay(10, () -> {
                AntennaBaseBlockEntity first = base(helper, FOOT);
                check(helper, first.cabled() == null, "the cut base is off the site");
                AntennaStore.Snapshot pulled = store(helper).snapshotOf(foot);
                check(helper, pulled != null && !pulled.siteList(), "it has its own list now");
                check(helper, pulled != null && pulled.frequencies().contains(A),
                        "with the site's allowed frequency pulled back");
                check(helper, pulled != null && !pulled.everything(), "and the site's list mode pulled back");
                check(helper, pulled != null && "Hilltop".equals(pulled.name()),
                        "and its name is untouched");
                check(helper, store(helper).snapshotOf(footTwo).siteList(),
                        "the still-wired base keeps the shared list");
                Antenna antenna = standingAt(helper, FOOT);
                check(helper, antenna != null && antenna.cabled() == null && antenna.frequencies().contains(A)
                                && !antenna.passesEverything(),
                        "the network still passes what the pulled list allows");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void siteListEditsAreSharedByEveryWiredBase(GameTestHelper helper) {
        site(helper);
        tower(helper, FOOT_TWO, 3);
        helper.runAfterDelay(10, () -> {
            RackBlockEntity rack = rack(helper);
            check(helper, rack.insert(0, controller()), "a controller is fitted");
            check(helper, bind(helper, RACK, 0, FOOT) == AntennaController.Result.DONE,
                    "bound to the first base");
            check(helper, putFrequency(helper, RACK, 0, null, A) == AntennaController.Result.DONE,
                    "frequency added on one controller");
            BlockPos foot = helper.absolutePos(FOOT);
            BlockPos footTwo = helper.absolutePos(FOOT_TWO);
            AntennaStore.Snapshot first = store(helper).snapshotOf(foot);
            AntennaStore.Snapshot second = store(helper).snapshotOf(footTwo);
            check(helper, first != null && first.siteList() && first.frequencies().contains(A),
                    "the first base shows the shared frequency");
            check(helper, second != null && second.siteList() && second.frequencies().contains(A),
                    "so does every other base on the site");
            check(helper, removeFrequency(helper, RACK, 0, A) == AntennaController.Result.DONE,
                    "removing works through the controller");
            check(helper, !store(helper).snapshotOf(footTwo).frequencies().contains(A),
                    "and removes it from the shared site list");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void lockedControllersOnlyTakeChangesFromOwnerOrTrusted(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            RackBlockEntity rack = rack(helper);
            check(helper, rack.insert(0, controller()), "a controller is fitted");
            UUID owner = UUID.randomUUID();
            UUID trusted = UUID.randomUUID();
            UUID stranger = UUID.randomUUID();
            check(helper, claim(helper, RACK, 0, owner), "the unit is claimed");
            check(helper, AntennaController.owner(rack.moduleAt(0)).equals(owner), "with that owner");
            check(helper, setLocked(helper, RACK, 0, stranger, true) == AntennaController.Result.NOT_YOURS,
                    "a stranger cannot lock it");
            check(helper, setLocked(helper, RACK, 0, owner, true) == AntennaController.Result.DONE,
                    "the owner locks it");
            ItemStack unit = rack.moduleAt(0);
            check(helper, AntennaController.mayChange(unit, owner), "the owner may change it");
            check(helper, !AntennaController.mayChange(unit, stranger), "a stranger may not");
            AntennaController.toggleTrusted(unit, trusted);
            rack.moduleChanged();
            check(helper, AntennaController.trusted(rack.moduleAt(0)).contains(trusted), "a trusted player is kept");
            check(helper, AntennaController.mayChange(rack.moduleAt(0), trusted), "the trusted player may change it");
            AntennaController.toggleTrusted(rack.moduleAt(0), trusted);
            rack.moduleChanged();
            check(helper, !AntennaController.mayChange(rack.moduleAt(0), trusted), "and may be untrusted again");
            check(helper, setLocked(helper, RACK, 0, owner, false) == AntennaController.Result.DONE,
                    "the owner unlocks it");
            check(helper, AntennaController.mayChange(rack.moduleAt(0), stranger), "now anyone may change it");
            helper.succeed();
        });
    }
}

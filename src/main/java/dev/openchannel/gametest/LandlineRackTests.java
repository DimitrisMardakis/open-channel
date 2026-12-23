package dev.openchannel.gametest;

import net.minecraft.nbt.CompoundTag;
import dev.openchannel.rack.circuit.ExplicitWiring;
import dev.openchannel.rack.circuit.Wire;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.RackModuleStore;
import java.util.List;
import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaBaseBlockEntity;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.MainframeBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.rack.modules.LandlineRack;
import dev.openchannel.rack.modules.TowerReading;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.Frequency;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaRole;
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
public final class LandlineRackTests {
    private static final BlockPos FOOT = new BlockPos(0, 1, 0);
    private static final BlockPos CABLE = new BlockPos(1, 1, 0);
    private static final BlockPos CABINET = new BlockPos(2, 1, 0);
    private static final BlockPos SPARE = new BlockPos(2, 2, 0);
    private static final BlockPos RACK = new BlockPos(1, 2, 0);
    private static final BlockPos FOOT_TWO = new BlockPos(3, 1, 1);
    private static final BlockPos RACK_TWO = new BlockPos(3, 1, 0);
    private static final Frequency A = Frequency.ofHundredths(9835);
    private static final Frequency B = Frequency.ofHundredths(10110);

    private LandlineRackTests() {}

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
        helper.setBlock(SPARE, ModBlocks.EQUIPMENT_RACK.get());
        Checks.landlineRack(helper, RACK);
    }

    private static void second(GameTestHelper helper) {
        tower(helper, FOOT_TWO, 3);
        Checks.landlineRack(helper, RACK_TWO);
    }

    private static RackBlockEntity rack(GameTestHelper helper) {
        return (RackBlockEntity) helper.getBlockEntity(RACK);
    }

    private static ItemStack landlineRack() {
        return new ItemStack(ModItems.LANDLINE_RACK.get());
    }

    @Nullable
    private static BlockPos bound(GameTestHelper helper, BlockPos rack) {
        return LandlineRack.bound(((RackBlockEntity) helper.getBlockEntity(rack)).moduleAt(0));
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

    private static LandlineRack.Result rename(GameTestHelper helper, BlockPos rack, int bay, String name) {
        return LandlineRack.rename(helper.getLevel(), helper.absolutePos(rack), bay, name);
    }

    private static LandlineRack.Result setLocked(GameTestHelper helper, BlockPos rack, int bay, UUID player,
                                                      boolean locked) {
        return LandlineRack.setLocked(helper.getLevel(), helper.absolutePos(rack), bay, player, locked);
    }

    private static LandlineRack.Result checkStructure(GameTestHelper helper, BlockPos rack, int bay) {
        return LandlineRack.checkStructure(helper.getLevel(), helper.absolutePos(rack), bay);
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aLandlinePlugsItsAntennaIntoTheLandlineRackByItself(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            check(helper, helper.absolutePos(FOOT).equals(bound(helper, RACK)), "the unit knows its base");
            check(helper, base(helper, FOOT).cabled() != null
                            && base(helper, FOOT).cabled().siteId().equals(siteId(helper)),
                    "the base is on the rack's site");
            check(helper, RackModuleStore.of(helper.getLevel()).wiresOf(siteId(helper)).equals(List.of(
                    LandlineRack.coaxWire(new ModuleNode.Id(helper.absolutePos(RACK), 0), helper.absolutePos(FOOT)))),
                    "with the coax as the site's one wire");
            check(helper, !rack(helper).fits(0, landlineRack()), "and nothing else fits in that rack");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aLandlineToTheMainframeAloneConnectsNoAntenna(GameTestHelper helper) {
        tower(helper, FOOT, 4);
        helper.setBlock(CABLE, ModBlocks.SHIELDED_LANDLINE.get());
        Checks.mainframe(helper, CABINET);
        helper.setBlock(SPARE, ModBlocks.EQUIPMENT_RACK.get());
        helper.runAfterDelay(10, () -> {
            check(helper, base(helper, FOOT).cabled() == null, "with no landline rack the base is on no site");
            Checks.landlineRack(helper, RACK);
            check(helper, base(helper, FOOT).cabled() != null, "fitting one connects it at once");
            check(helper, rack(helper).removeAt(0).is(ModItems.LANDLINE_RACK.get()), "taking it out");
            check(helper, base(helper, FOOT).cabled() == null, "disconnects it again");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 200)
    public static void aLandlineRackWithNoMainframeWaitsForOne(GameTestHelper helper) {
        tower(helper, FOOT, 4);
        helper.setBlock(CABLE, ModBlocks.SHIELDED_LANDLINE.get());
        helper.setBlock(SPARE, ModBlocks.EQUIPMENT_RACK.get());
        Checks.landlineRack(helper, RACK);
        helper.onEachTick(() -> Checks.feed(helper, CABINET));
        helper.runAfterDelay(10, () -> {
            check(helper, base(helper, FOOT).cabled() == null && bound(helper, RACK) == null,
                    "a rack with no mainframe has no site to offer");
            helper.setBlock(CABINET, ModBlocks.MAINFRAME.get());
            helper.runAfterDelay(30, () -> {
                check(helper, base(helper, FOOT).cabled() != null && helper.absolutePos(FOOT).equals(bound(helper, RACK)),
                        "once a mainframe stands by the racks the antenna connects");
                helper.setBlock(CABINET, Blocks.AIR);
                helper.runAfterDelay(30, () -> {
                    check(helper, base(helper, FOOT).cabled() == null && bound(helper, RACK) == null,
                            "and it lets go when the mainframe is gone");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aLandlineRackTakesOneAntennaAndTheNextOneWaits(GameTestHelper helper) {
        BlockPos waiting = new BlockPos(1, 1, 2), joint = new BlockPos(1, 1, 1);
        site(helper);
        helper.runAfterDelay(10, () -> {
            tower(helper, waiting, 3);
            helper.setBlock(joint, ModBlocks.SHIELDED_LANDLINE.get());
            check(helper, Checks.onCoax(helper, FOOT, RACK), "the first base keeps the rack");
            check(helper, base(helper, waiting).cabled() == null, "a second on the same landline finds it taken");
            BlockPos extra = new BlockPos(2, 1, 1);
            Checks.landlineRack(helper, extra);
            check(helper, Checks.onCoax(helper, waiting, extra), "a second landline rack on the run takes it");
            check(helper, Checks.onCoax(helper, FOOT, RACK), "and the first stays where it was");
            check(helper, store(helper).basesOnSite(siteId(helper)).size() == 2, "both are on the site");
            helper.setBlock(extra, Blocks.AIR);
            check(helper, base(helper, waiting).cabled() == null, "without that rack it is off again");
            helper.setBlock(FOOT, Blocks.AIR);
            check(helper, Checks.onCoax(helper, waiting, RACK), "until the first base goes and frees its rack");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aLandlineRackCarriedElsewhereForgetsItsAntenna(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            check(helper, bound(helper, RACK) != null, "connected to begin with");
            ItemStack taken = rack(helper).removeAt(0);
            RackBlockEntity spare = (RackBlockEntity) helper.getBlockEntity(SPARE);
            check(helper, spare.insert(0, taken), "moved to a rack no landline reaches");
            check(helper, bound(helper, SPARE) == null, "it has no antenna there");
            check(helper, base(helper, FOOT).cabled() == null, "and the antenna is off the site");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void editsGoToTheBoundBaseAndSurviveRemeasuring(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            RackBlockEntity rack = rack(helper);
            UUID owner = UUID.randomUUID();
            check(helper, helper.absolutePos(FOOT).equals(bound(helper, RACK)), "the landline connects the base");
            check(helper, rename(helper, RACK, 0, "Hilltop") == LandlineRack.Result.DONE,
                    "rename goes through");
            check(helper, setLocked(helper, RACK, 0, owner, true) == LandlineRack.Result.DONE,
                    "locking goes on the unit");

            BlockPos foot = helper.absolutePos(FOOT);
            AntennaStore.Snapshot before = store(helper).snapshotOf(foot);
            check(helper, before != null && "Hilltop".equals(before.name()), "the base holds the name");
            ItemStack unit = rack.moduleAt(0);
            check(helper, LandlineRack.locked(unit), "the unit carries the lock");

            AntennaBaseBlockEntity base = base(helper, FOOT);
            base.remeasure();
            check(helper, checkStructure(helper, RACK, 0) == LandlineRack.Result.DONE,
                    "the structure check runs");
            AntennaStore.Snapshot after = store(helper).snapshotOf(foot);
            check(helper, after != null && "Hilltop".equals(after.name()),
                    "remeasuring keeps the name");

            Antenna antenna = standingAt(helper, FOOT);
            check(helper, antenna != null && "Hilltop".equals(antenna.name())
                            && antenna.role() == AntennaRole.NOTHING,
                    "the network antenna carries the name, and does nothing with no radio module connected");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void settingsStayOnTheBaseAcrossUnitSwaps(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            RackBlockEntity rack = rack(helper);
            check(helper, helper.absolutePos(FOOT).equals(bound(helper, RACK)), "the landline connects the base");
            check(helper, rename(helper, RACK, 0, "Hilltop") == LandlineRack.Result.DONE,
                    "named through the first landline rack");
            BlockPos foot = helper.absolutePos(FOOT);
            AntennaStore.Snapshot kept = store(helper).snapshotOf(foot);
            check(helper, kept != null && "Hilltop".equals(kept.name()),
                    "the base holds its settings");
            check(helper, rack.removeAt(0).is(ModItems.LANDLINE_RACK.get()), "the old unit comes out");
            check(helper, rack.insert(0, landlineRack()), "a fresh unit goes in");
            check(helper, helper.absolutePos(FOOT).equals(bound(helper, RACK)), "the landline connects the base");
            AntennaStore.Snapshot seen = store(helper).snapshotOf(foot);
            check(helper, seen != null && "Hilltop".equals(seen.name()),
                    "and sees the same settings on the base");
            Antenna antenna = standingAt(helper, FOOT);
            check(helper, antenna != null && "Hilltop".equals(antenna.name()),
                    "the network still knows the base by its name");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void loadingDropsCablesLeftOverFromControllers(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            check(helper, ((RackBlockEntity) helper.getBlockEntity(SPARE)).insert(0,
                    new ItemStack(ModItems.TRANSMITTER.get())), "a transmitter is fitted");
            RackModuleStore modules = RackModuleStore.of(helper.getLevel());
            ModuleNode.Id transmitter = new ModuleNode.Id(helper.absolutePos(SPARE), 0);
            ModuleNode.Id gone = new ModuleNode.Id(helper.absolutePos(SPARE), 2);
            Wire coax = LandlineRack.coaxWire(new ModuleNode.Id(helper.absolutePos(RACK), 0), helper.absolutePos(FOOT));
            Wire toBase = Wire.of(Wire.End.of(transmitter, 0), Wire.End.antennaAt(helper.absolutePos(FOOT)));
            Wire toGone = Wire.of(Wire.End.of(transmitter, 0), Wire.End.of(gone, 0));
            var kept = modules.wiringOf(siteId(helper));
            modules.setWiringOf(siteId(helper), ExplicitWiring.write(List.of(coax, toBase, toGone)));
            var registries = helper.getLevel().registryAccess();
            RackModuleStore loaded = RackModuleStore.load(modules.save(new CompoundTag(), registries), registries);
            modules.setWiringOf(siteId(helper), kept);
            check(helper, loaded.wiresOf(siteId(helper)).equals(List.of(coax)),
                    "only the coax is left: " + loaded.wiresOf(siteId(helper)));
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void lockedLandlineRacksOnlyTakeChangesFromOwnerOrTrusted(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            RackBlockEntity rack = rack(helper);
            UUID owner = UUID.randomUUID();
            UUID trusted = UUID.randomUUID();
            UUID stranger = UUID.randomUUID();
            LandlineRack.placedBy(rack.moduleAt(0), owner);
            check(helper, owner.equals(LandlineRack.owner(rack.moduleAt(0))), "who puts it in owns it");
            check(helper, setLocked(helper, RACK, 0, stranger, true) == LandlineRack.Result.NOT_YOURS,
                    "a stranger cannot lock it");
            check(helper, setLocked(helper, RACK, 0, owner, true) == LandlineRack.Result.DONE,
                    "the owner locks it");
            ItemStack unit = rack.moduleAt(0);
            check(helper, LandlineRack.mayChange(unit, owner), "the owner may change it");
            check(helper, !LandlineRack.mayChange(unit, stranger), "a stranger may not");
            LandlineRack.toggleTrusted(unit, trusted);
            rack.moduleChanged();
            check(helper, LandlineRack.trusted(rack.moduleAt(0)).contains(trusted), "a trusted player is kept");
            check(helper, LandlineRack.mayChange(rack.moduleAt(0), trusted), "the trusted player may change it");
            LandlineRack.toggleTrusted(rack.moduleAt(0), trusted);
            rack.moduleChanged();
            check(helper, !LandlineRack.mayChange(rack.moduleAt(0), trusted), "and may be untrusted again");
            check(helper, setLocked(helper, RACK, 0, owner, false) == LandlineRack.Result.DONE,
                    "the owner unlocks it");
            check(helper, LandlineRack.mayChange(rack.moduleAt(0), stranger), "now anyone may change it");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aLandlineRackWithNoAntennaStillReads(GameTestHelper helper) {
        BlockPos loose = new BlockPos(4, 1, 4);
        site(helper);
        Checks.landlineRack(helper, loose);
        Checks.landlineRack(helper, RACK_TWO);
        helper.runAfterDelay(10, () -> {
            for (BlockPos each : List.of(loose, RACK_TWO, RACK)) {
                TowerReading view = Checks.reading(helper, each);
                boolean wired = each.equals(RACK);
                check(helper, (view.bound() != null) == wired && (view.tower() != null) == wired
                        && (view.warning() == null) == wired, "it reads with or without an antenna: " + view);
                check(helper, view.role() == AntennaRole.NOTHING, "and a tower with no radios does nothing");
            }
            helper.succeed();
        });
    }
}

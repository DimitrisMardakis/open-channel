package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaBaseBlockEntity;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.MainframeBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.rack.Cabling;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.RackModuleItem;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.modules.Transmitter;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModItems;
import dev.openchannel.radio.Frequency;
import dev.openchannel.station.Station;
import dev.openchannel.station.StationBlockEntity;
import dev.openchannel.station.StationStore;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Objects;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RackJoiningTests {
    private static final BlockPos CABINET = new BlockPos(0, 1, 0);
    private static final BlockPos HOME = new BlockPos(0, 2, 0);
    private static final BlockPos FOOT = new BlockPos(3, 1, 3);
    private static final BlockPos LINE = new BlockPos(3, 1, 2);
    private static final BlockPos FAR = new BlockPos(3, 2, 2);
    private static final BlockPos STUDIO = new BlockPos(0, 1, 3);

    private RackJoiningTests() {}

    private static RackBlockEntity rack(GameTestHelper helper, BlockPos at, Item... halves) {
        helper.setBlock(at, ModBlocks.EQUIPMENT_RACK.get());
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(at);
        for (int i = 0; i < halves.length; i++) {
            check(helper, rack.insert(i * 2, new ItemStack(halves[i])), "room for " + halves[i]);
        }
        return rack;
    }

    private static void station(GameTestHelper helper) {
        Checks.mainframe(helper, CABINET);
        rack(helper, HOME, ModItems.RECEIVER.get(), ModItems.RECEIVER.get());
    }

    private static void remote(GameTestHelper helper) {
        helper.setBlock(FOOT, ModBlocks.ANTENNA_BASE.get());
        for (int i = 1; i <= 4; i++) {
            helper.setBlock(FOOT.above(i), ModBlocks.TEST_LATTICE.get().defaultBlockState()
                    .setValue(TestLatticeBlock.CABLE, LatticeCable.HARDLINE));
        }
        Checks.landlineRack(helper, LINE);
        rack(helper, FAR, ModItems.TRANSMITTER.get(), ModItems.TRANSMITTER.get());
    }

    private static RackModuleStore store(GameTestHelper helper) {
        return RackModuleStore.of(helper.getLevel());
    }

    private static ModuleNode.Id id(GameTestHelper helper, BlockPos at, int bay) {
        return new ModuleNode.Id(helper.absolutePos(at), bay);
    }

    private static Cabling.ModulePort port(GameTestHelper helper, BlockPos at, int bay, String name) {
        ItemStack stack = store(helper).moduleAt(id(helper, at, bay));
        check(helper, stack != null, "a module at " + at + " bay " + bay);
        ModuleBehaviour behaviour = ((RackModuleItem) stack.getItem()).behaviour();
        for (int i = 0; i < behaviour.ports().size(); i++) {
            if (behaviour.ports().get(i).name().equals(name)) return new Cabling.ModulePort(id(helper, at, bay), i);
        }
        throw new IllegalArgumentException(name);
    }

    private static void cable(GameTestHelper helper, Cabling.Plug from, Cabling.Plug to, Cabling.Result wanted,
                              String what) {
        Cabling.Result got = Cabling.connect(helper.getLevel(), from, to);
        check(helper, got == wanted, what + ": " + got);
    }

    private static UUID siteId(GameTestHelper helper, BlockPos cabinet) {
        return MainframeBlock.siteIdAt(helper.getLevel().dimension(), helper.absolutePos(cabinet));
    }

    private static UUID siteOf(GameTestHelper helper, BlockPos rack) {
        UUID stored = store(helper).siteOf(helper.absolutePos(rack));
        UUID seen = ((RackBlockEntity) helper.getBlockEntity(rack)).siteId();
        check(helper, java.util.Objects.equals(stored, seen), "rack and store agree at " + rack);
        return stored;
    }

    private static boolean wired(GameTestHelper helper) {
        return ((AntennaBaseBlockEntity) helper.getBlockEntity(FOOT)).cabled() != null;
    }

    private static Transmitter.Status status(GameTestHelper helper) {
        return store(helper).routeOf(id(helper, FAR, 0)).status();
    }

    @GameTest(template = "tall", timeoutTicks = 200)
    public static void aPatchCableBringsAWholeGroupOfRacksIntoTheStation(GameTestHelper helper) {
        station(helper);
        remote(helper);
        helper.runAfterDelay(10, () -> {
            UUID site = siteId(helper, CABINET);
            check(helper, siteOf(helper, FAR) == null && siteOf(helper, LINE) == null && !wired(helper),
                    "racks standing apart belong to no station");
            cable(helper, port(helper, FAR, 0, "RF"), port(helper, LINE, 0, "RF"), Cabling.Result.DONE,
                    "loose racks can be cabled up first");
            check(helper, siteOf(helper, LINE) == null && status(helper) != Transmitter.Status.ON_AIR,
                    "which alone makes no station");
            Cabling.ModulePort from = port(helper, HOME, 0, "Audio"), to = port(helper, FAR, 0, "Audio");
            cable(helper, from, to, Cabling.Result.DONE, "one cable to the station");
            check(helper, site.equals(siteOf(helper, FAR)) && site.equals(siteOf(helper, LINE)),
                    "joins the rack it reaches and the one touching it");
            check(helper, wired(helper), "the antenna is on the station at once");
            check(helper, status(helper) == Transmitter.Status.ON_AIR, "and the transmitter is on air");
            check(helper, MainframeBlock.capacityAt(helper.getLevel(), helper.absolutePos(CABINET)) == 3,
                    "the mainframe counts all three racks");
            helper.runAfterDelay(45, () -> {
                check(helper, site.equals(siteOf(helper, LINE)) && wired(helper), "and it stays that way");
                check(helper, Cabling.unplug(helper.getLevel(), from) == 1, "unplugging hands back one cable");
                check(helper, siteOf(helper, FAR) == null && siteOf(helper, LINE) == null && !wired(helper),
                        "and the group is out again");
                check(helper, MainframeBlock.capacityAt(helper.getLevel(), helper.absolutePos(CABINET)) == 1,
                        "leaving the mainframe its own rack");
                cable(helper, port(helper, FAR, 2, "RF"), port(helper, LINE, 0, "RF"), Cabling.Result.PORT_IN_USE,
                        "the cable inside the group is still plugged in");
                cable(helper, to, from, Cabling.Result.DONE, "plugged back in from the other end");
                check(helper, status(helper) == Transmitter.Status.ON_AIR && wired(helper), "it all works again");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 200)
    public static void cablesOutliveTheirMainframe(GameTestHelper helper) {
        helper.onEachTick(() -> Checks.feed(helper, CABINET));
        helper.setBlock(CABINET, ModBlocks.MAINFRAME.get());
        rack(helper, HOME, ModItems.RECEIVER.get());
        remote(helper);
        helper.runAfterDelay(10, () -> {
            cable(helper, port(helper, FAR, 0, "RF"), port(helper, LINE, 0, "RF"), Cabling.Result.DONE, "RF");
            cable(helper, port(helper, HOME, 0, "Audio"), port(helper, FAR, 0, "Audio"), Cabling.Result.DONE, "audio");
            helper.setBlock(CABINET, Blocks.AIR);
            helper.runAfterDelay(45, () -> {
                check(helper, siteOf(helper, HOME) == null && siteOf(helper, FAR) == null
                        && siteOf(helper, LINE) == null, "without a mainframe no rack has a station");
                check(helper, !wired(helper), "nor the antenna");
                helper.setBlock(CABINET, ModBlocks.MAINFRAME.get());
                helper.runAfterDelay(45, () -> {
                    check(helper, siteId(helper, CABINET).equals(siteOf(helper, LINE)), "a new one picks them all up");
                    check(helper, wired(helper) && status(helper) == Transmitter.Status.ON_AIR,
                            "with every cable where it was: " + status(helper));
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aChainOfCablesIsOneStationAndSurvivesSaving(GameTestHelper helper) {
        BlockPos middle = new BlockPos(0, 6, 0), end = new BlockPos(0, 10, 0);
        station(helper);
        rack(helper, middle, ModItems.TRANSMITTER.get(), ModItems.RECEIVER.get());
        rack(helper, end, ModItems.TRANSMITTER.get());
        helper.runAfterDelay(10, () -> {
            UUID site = siteId(helper, CABINET);
            Cabling.ModulePort first = port(helper, HOME, 0, "Audio");
            cable(helper, port(helper, middle, 2, "Audio"), port(helper, end, 0, "Audio"), Cabling.Result.DONE, "far");
            cable(helper, first, port(helper, middle, 0, "Audio"), Cabling.Result.DONE, "near");
            check(helper, site.equals(siteOf(helper, end)), "the end of the chain is in, two cables away");
            var registries = helper.getLevel().registryAccess();
            RackModuleStore loaded = RackModuleStore.load(store(helper).save(new CompoundTag(), registries), registries);
            BlockPos far = helper.absolutePos(end);
            check(helper, site.equals(loaded.siteOf(far)) && site.equals(loaded.joinedSiteOf(far))
                    && loaded.joinedTo(site) == 2, "and still is after a reload");
            helper.setBlock(middle, Blocks.AIR);
            check(helper, siteOf(helper, end) == null, "breaking the rack in between cuts it off");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aPatchCableReachesSixteenBlocks(GameTestHelper helper) {
        BlockPos near = HOME.above(16), far = HOME.above(17);
        station(helper);
        rack(helper, far, ModItems.TRANSMITTER.get());
        helper.runAfterDelay(10, () -> {
            cable(helper, port(helper, HOME, 0, "Audio"), port(helper, far, 0, "Audio"), Cabling.Result.TOO_LONG,
                    "seventeen blocks is too far");
            check(helper, siteOf(helper, far) == null, "and joins nothing");
            rack(helper, near, ModItems.TRANSMITTER.get());
            cable(helper, port(helper, HOME, 0, "Audio"), port(helper, near, 0, "Audio"), Cabling.Result.DONE,
                    "sixteen is fine");
            check(helper, siteId(helper, CABINET).equals(siteOf(helper, far)), "bringing in the rack that touches it");
            Checks.landlineRack(helper, HOME.east());
            helper.runAfterDelay(2, () -> {
                cable(helper, port(helper, far, 0, "RF"), port(helper, HOME.east(), 0, "RF"), Cabling.Result.TOO_LONG,
                        "a landline rack that far is too far as well");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 200)
    public static void racksOfTwoMainframesStayApart(GameTestHelper helper) {
        BlockPos other = new BlockPos(0, 9, 0), otherRack = other.above(), between = new BlockPos(3, 6, 0);
        station(helper);
        Checks.mainframe(helper, other);
        rack(helper, otherRack, ModItems.TRANSMITTER.get(), ModItems.RECEIVER.get());
        rack(helper, between, ModItems.TRANSMITTER.get(), ModItems.RECEIVER.get());
        helper.runAfterDelay(10, () -> {
            Cabling.ModulePort home = port(helper, HOME, 0, "Audio");
            cable(helper, home, port(helper, otherRack, 0, "Audio"), Cabling.Result.WRONG_SITE, "not directly");
            cable(helper, home, port(helper, between, 0, "Audio"), Cabling.Result.DONE, "one joins a loose rack");
            cable(helper, port(helper, between, 2, "Audio"), port(helper, otherRack, 0, "Audio"),
                    Cabling.Result.WRONG_SITE, "so the other can't have it");
            BlockPos third = between.below();
            Checks.mainframe(helper, third);
            helper.runAfterDelay(45, () -> {
                check(helper, siteId(helper, third).equals(siteOf(helper, between)),
                        "a mainframe touching a rack comes before a cable");
                check(helper, siteId(helper, CABINET).equals(siteOf(helper, HOME)), "the first keeps its own");
                check(helper, Cabling.unplug(helper.getLevel(), home) == 0, "and the cable between them is gone");
                helper.succeed();
            });
        });
    }

    private static StationBlockEntity studio(GameTestHelper helper) {
        helper.setBlock(STUDIO, ModBlocks.STATION.get());
        StationBlockEntity studio = (StationBlockEntity) helper.getBlockEntity(STUDIO);
        studio.apply("Jazz", Frequency.ofHundredths(9835), "jazz.mp3", true);
        return studio;
    }

    private static void joins(GameTestHelper helper, StationBlockEntity studio, UUID site, String when) {
        Station stored = StationStore.of(helper.getLevel().getServer()).get(studio.stationId());
        check(helper, Objects.equals(site, studio.siteId()), when + ", the station is on " + studio.siteId());
        check(helper, stored != null && Objects.equals(studio.site(), stored.site())
                && studio.transmitters().equals(stored.transmitters()), when + ", the store agrees: " + stored);
        check(helper, studio.site() == null || studio.site().lossDb() == 0.0, "a patch cable costs no signal");
    }

    private static boolean onAir(GameTestHelper helper, StationBlockEntity studio) {
        return !Checks.feedOf(helper, studio.station()).antennas().isEmpty();
    }

    @GameTest(template = "tall", timeoutTicks = 200)
    public static void aRadioStationFollowsTheRackItIsCabledTo(GameTestHelper helper) {
        station(helper);
        remote(helper);
        StationBlockEntity studio = studio(helper);
        helper.runAfterDelay(10, () -> {
            UUID site = siteId(helper, CABINET);
            ModuleNode.Id transmitter = id(helper, FAR, 2);
            Cabling.Station output = new Cabling.Station(helper.absolutePos(STUDIO));
            Cabling.ModulePort audio = port(helper, FAR, 2, "Audio");
            joins(helper, studio, null, "without a cable");
            cable(helper, port(helper, FAR, 2, "RF"), port(helper, LINE, 0, "RF"), Cabling.Result.DONE, "to the tower");
            cable(helper, output, audio, Cabling.Result.DONE, "a loose rack takes a station");
            joins(helper, studio, null, "on a loose rack");
            check(helper, transmitter.equals(studio.transmitter()), "it knows its transmitter already");
            check(helper, !onAir(helper, studio), "but it isn't on air");

            Cabling.ModulePort home = port(helper, HOME, 0, "Audio");
            cable(helper, home, port(helper, FAR, 0, "Audio"), Cabling.Result.DONE, "the rack joins the mainframe");
            joins(helper, studio, site, "once its rack has a mainframe");
            check(helper, transmitter.equals(studio.transmitter()) && onAir(helper, studio), "and it is on air");
            studio.onLoad();
            joins(helper, studio, site, "after loading again");

            check(helper, Cabling.unplug(helper.getLevel(), home) == 1, "the rack leaves the mainframe");
            joins(helper, studio, null, "with its rack gone from the site");
            check(helper, !onAir(helper, studio), "and it is off air");
            cable(helper, home, port(helper, FAR, 0, "Audio"), Cabling.Result.DONE, "the rack comes back");
            joins(helper, studio, site, "back again");

            check(helper, Cabling.unplug(helper.getLevel(), output) == 1, "the station is unplugged");
            joins(helper, studio, null, "unplugged");
            check(helper, studio.transmitter() == null && !onAir(helper, studio), "and it feeds nothing");
            cable(helper, output, audio, Cabling.Result.DONE, "and plugged in once more");
            joins(helper, studio, site, "plugged in again");

            helper.setBlock(CABINET, Blocks.AIR);
            helper.runAfterDelay(45, () -> {
                joins(helper, studio, null, "without the mainframe");
                check(helper, transmitter.equals(studio.transmitter()), "but the cable stays in");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aRadioStationBesideOneMainframeCanBelongToAnother(GameTestHelper helper) {
        station(helper);
        BlockPos other = STUDIO.above();
        StationBlockEntity studio = studio(helper);
        Checks.mainframe(helper, other);
        rack(helper, other.above(), ModItems.TRANSMITTER.get());
        rack(helper, HOME.above(), ModItems.TRANSMITTER.get());
        helper.runAfterDelay(10, () -> {
            joins(helper, studio, null, "touching a mainframe without a cable");
            cable(helper, new Cabling.Station(helper.absolutePos(STUDIO)), port(helper, HOME.above(), 0, "Audio"),
                    Cabling.Result.DONE, "a cable to the other site");
            joins(helper, studio, siteId(helper, CABINET), "cabled past the mainframe it touches");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aCableCannotBringMoreRacksThanTheMainframeServes(GameTestHelper helper) {
        station(helper);
        for (int i = 1; i < MainframeBlock.MOST_RACKS - 1; i++) {
            helper.setBlock(HOME.above(i), ModBlocks.EQUIPMENT_RACK.get());
        }
        rack(helper, FAR, ModItems.TRANSMITTER.get());
        helper.setBlock(FAR.above(), ModBlocks.EQUIPMENT_RACK.get());
        helper.runAfterDelay(10, () -> {
            Cabling.ModulePort from = port(helper, HOME, 0, "Audio"), to = port(helper, FAR, 0, "Audio");
            cable(helper, from, to, Cabling.Result.TOO_MANY_RACKS, "fifteen and two more");
            helper.setBlock(FAR.above(), Blocks.AIR);
            cable(helper, from, to, Cabling.Result.DONE, "fifteen and one");
            check(helper, MainframeBlock.capacityAt(helper.getLevel(), helper.absolutePos(CABINET)) == 16,
                    "is a full station");
            helper.succeed();
        });
    }
}

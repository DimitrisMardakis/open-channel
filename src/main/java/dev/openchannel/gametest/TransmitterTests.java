package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.rack.Cabling;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.circuit.ExplicitWiring;
import dev.openchannel.rack.modules.LandlineRack;
import dev.openchannel.rack.modules.ModuleRadio;
import dev.openchannel.rack.modules.Transmitter;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.Wire;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.AntennaRole;
import dev.openchannel.signal.FmDipole;
import dev.openchannel.signal.PathLosses;
import dev.openchannel.signal.Relay;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.station.Station;
import dev.openchannel.station.StationBlockEntity;
import dev.openchannel.station.StationRouting;
import dev.openchannel.station.StationStore;
import dev.openchannel.station.StationView;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TransmitterTests {
    private static final BlockPos FOOT = new BlockPos(0, 1, 0);
    private static final BlockPos CABLE = new BlockPos(1, 1, 0);
    private static final BlockPos CABINET = new BlockPos(2, 1, 0);
    private static final BlockPos RACK = new BlockPos(2, 2, 0);
    private static final BlockPos LINE = new BlockPos(1, 2, 0);
    private static final BlockPos STATION = new BlockPos(3, 1, 0);
    private static final net.minecraft.core.Direction COLLINEAR_SIDE = net.minecraft.core.Direction.SOUTH;
    private static final Frequency F = Frequency.ofHundredths(9835);
    private static final Frequency AM = Frequency.ofHundredths(100);

    private TransmitterTests() {}

    private static BlockState lattice(LatticeCable cable) {
        return ModBlocks.TEST_LATTICE.get().defaultBlockState().setValue(TestLatticeBlock.CABLE, cable);
    }

    private static void site(GameTestHelper helper) {
        helper.setBlock(FOOT, ModBlocks.ANTENNA_BASE.get());
        for (int i = 1; i <= 4; i++) helper.setBlock(FOOT.above(i), lattice(LatticeCable.HARDLINE));
        helper.setBlock(FOOT.above(5), ModBlocks.FM_DIPOLE.get());
        helper.setBlock(CABLE, ModBlocks.SHIELDED_LANDLINE.get());
        Checks.mainframe(helper, CABINET);
        helper.setBlock(RACK, ModBlocks.EQUIPMENT_RACK.get());
        Checks.landlineRack(helper, LINE);
        helper.setBlock(STATION, ModBlocks.STATION.get());
    }

    private static List<RadioNetwork.Link> heard(GameTestHelper helper, Station station) {
        return heard(helper, station, F);
    }

    private static List<RadioNetwork.Link> heard(GameTestHelper helper, Station station, Frequency on) {
        SignalModel model = OpenChannelConfig.signalModel();
        Relay relay = new Relay(AntennaStore.of(helper.getLevel()).antennas(helper.getLevel()),
                helper.getLevel().dimension(), model, PathLosses.NONE, Relay.Settings.DEFAULTS)
                .withCircuits(RackModuleStore.of(helper.getLevel()).circuits());
        Vec3 near = Vec3.atCenterOf(helper.absolutePos(FOOT)).add(12, 0, 0);
        RadioNetwork.RadioDevice radio = new RadioNetwork.RadioDevice(UUID.randomUUID(), null,
                helper.getLevel().dimension(), near, on, false, true);
        RadioNetwork.Snapshot snapshot = RadioNetwork.Snapshot.of(List.of(radio), List.of(), model)
                .withRelays(Map.of(helper.getLevel().dimension(), relay));
        return StationRouting.receivers(snapshot, station, Checks.feedOf(helper, station));
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aMainframeWithoutPowerKeepsTheStationOffAirAndSaysSo(GameTestHelper helper) {
        helper.setBlock(FOOT, ModBlocks.ANTENNA_BASE.get());
        for (int i = 1; i <= 4; i++) helper.setBlock(FOOT.above(i), lattice(LatticeCable.HARDLINE));
        helper.setBlock(FOOT.above(5), ModBlocks.FM_DIPOLE.get());
        helper.setBlock(CABLE, ModBlocks.SHIELDED_LANDLINE.get());
        helper.setBlock(CABINET, ModBlocks.MAINFRAME.get());
        helper.setBlock(RACK, ModBlocks.EQUIPMENT_RACK.get());
        Checks.landlineRack(helper, LINE);
        helper.setBlock(STATION, ModBlocks.STATION.get());
        helper.runAfterDelay(10, () -> {
            if (!dev.openchannel.compat.PowerGridSupport.isEnabled()) {
                helper.succeed();
                return;
            }
            RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(RACK);
            StationBlockEntity studio = (StationBlockEntity) helper.getBlockEntity(STATION);
            studio.apply("Jazz", F, "jazz.mp3", true);
            rack.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
            BlockPos rackAt = helper.absolutePos(RACK);
            ModuleNode.Id transmitter = new ModuleNode.Id(rackAt, 0);
            Checks.feedTransmitter(helper, STATION, RACK);
            Checks.feedLandlineRack(helper, RACK, LINE);
            check(helper, RackModuleStore.of(helper.getLevel()).routeOf(transmitter).status()
                    == Transmitter.Status.ON_AIR, "the rack route is complete");
            check(helper, heard(helper, studio.station()).isEmpty(),
                    "but with the mainframe unpowered no radio hears the station");
            check(helper, StationView.siteProblem(helper.getLevel(), studio.site(), helper.absolutePos(FOOT))
                    == StationView.Status.NO_POWER, "and the station screen says the mainframe has no power");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void switchingATransmitterOffSilencesItsStation(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(RACK);
            StationBlockEntity studio = (StationBlockEntity) helper.getBlockEntity(STATION);
            studio.apply("Jazz", F, "jazz.mp3", true);
            rack.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
            ModuleNode.Id transmitter = new ModuleNode.Id(helper.absolutePos(RACK), 0);
            Checks.feedTransmitter(helper, STATION, RACK);
            Checks.feedLandlineRack(helper, RACK, LINE);
            RackModuleStore store = RackModuleStore.of(helper.getLevel());
            BlockPos base = helper.absolutePos(FOOT);
            check(helper, heard(helper, studio.station()).size() == 1, "switched on, the station is heard");
            check(helper, store.roles().get(base) == AntennaRole.TRANSMITS, "and its tower transmits");

            ModuleRadio.stateOf(rack, 0).setOn(false);
            check(helper, store.routeOf(transmitter).status() == Transmitter.Status.SWITCHED_OFF,
                    "switched off, the route says so: " + store.routeOf(transmitter).status());
            check(helper, heard(helper, studio.station()).isEmpty(), "and nobody hears the station");
            check(helper, store.roles().get(base) == null, "and the tower does nothing");
            check(helper, transmitter.equals(studio.transmitter()), "but the station stays cabled to it");

            ModuleRadio.stateOf(rack, 0).setOn(true);
            check(helper, heard(helper, studio.station()).size() == 1, "switched back on, it is heard again");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aStationGoesOutThroughItsTransmitterLandlineRackAndBase(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(RACK);
            StationBlockEntity studio = (StationBlockEntity) helper.getBlockEntity(STATION);
            studio.apply("Jazz", F, "jazz.mp3", true);
            check(helper, studio.siteId() != null, "the station is on the mainframe's site");
            check(helper, rack.insert(0, new ItemStack(ModItems.TRANSMITTER.get())), "a transmitter is fitted");
            BlockPos rackAt = helper.absolutePos(RACK);
            ModuleNode.Id transmitter = new ModuleNode.Id(rackAt, 0);
            ModuleNode.Id landlineRack = new ModuleNode.Id(helper.absolutePos(LINE), 0);

            check(helper, heard(helper, studio.station()).isEmpty(), "with no transmitter it is off air");
            Cabling.Result source = Checks.feedTransmitter(helper, STATION, RACK);
            check(helper, source == Cabling.Result.DONE, "the station binds to the transmitter: " + source);
            check(helper, heard(helper, studio.station()).isEmpty(), "a transmitter alone is still off air");

            Cabling.Result wire = Checks.feedLandlineRack(helper, RACK, LINE);
            check(helper, wire == Cabling.Result.DONE, "the transmitter wires to the landline rack: " + wire);
            check(helper, Checks.onCoax(helper, FOOT, LINE), "the landline plugs the base into the landline rack");

            Station station = studio.station();
            Transmitter.Route route = RackModuleStore.of(helper.getLevel()).routeOf(transmitter);
            check(helper, route.status() == Transmitter.Status.ON_AIR, "the route is complete: " + route.status());
            StationRouting.Feed feed = Checks.feedOf(helper, station);
            check(helper, !feed.antennas().isEmpty(), "the feed seeds from the bound base");
            List<RadioNetwork.Link> links = heard(helper, station);
            check(helper, links.size() == 1, "a radio near the base hears the station: " + links.size());
            check(helper, StationView.siteProblem(helper.getLevel(), station.site(), helper.absolutePos(FOOT)) == null,
                    "and the station screen reports no site problem");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void anAmStationGoesOutThroughItsTransmitterLandlineRackAndBase(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(RACK);
            StationBlockEntity studio = (StationBlockEntity) helper.getBlockEntity(STATION);
            studio.apply("Jazz", AM, "jazz.mp3", true);
            check(helper, studio.siteId() != null, "the station is on the mainframe's site");
            check(helper, rack.insert(0, new ItemStack(ModItems.TRANSMITTER.get())), "a transmitter is fitted");
            BlockPos rackAt = helper.absolutePos(RACK);
            ModuleNode.Id transmitter = new ModuleNode.Id(rackAt, 0);
            ModuleNode.Id landlineRack = new ModuleNode.Id(helper.absolutePos(LINE), 0);

            check(helper, heard(helper, studio.station(), AM).isEmpty(), "with no transmitter it is off air");
            Cabling.Result source = Checks.feedTransmitter(helper, STATION, RACK);
            check(helper, source == Cabling.Result.DONE, "the station binds to the transmitter: " + source);
            check(helper, heard(helper, studio.station(), AM).isEmpty(), "a transmitter alone is still off air");

            Cabling.Result wire = Checks.feedLandlineRack(helper, RACK, LINE);
            check(helper, wire == Cabling.Result.DONE, "the transmitter wires to the landline rack: " + wire);
            check(helper, Checks.onCoax(helper, FOOT, LINE), "the landline plugs the base into the landline rack");

            Station station = studio.station();
            Transmitter.Route route = RackModuleStore.of(helper.getLevel()).routeOf(transmitter);
            check(helper, route.status() == Transmitter.Status.ON_AIR, "the route is complete: " + route.status());
            StationRouting.Feed feed = Checks.feedOf(helper, station);
            check(helper, !feed.antennas().isEmpty(), "the feed seeds from the bound base");
            List<RadioNetwork.Link> links = heard(helper, station, AM);
            check(helper, links.size() == 1, "a radio near the base hears the station: " + links.size());
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void withTwoBasesOnOneSiteTheStationGoesOutOnlyFromTheBoundOne(GameTestHelper helper) {
        site(helper);
        helper.setBlock(RACK.above(), ModBlocks.EQUIPMENT_RACK.get());
        BlockPos footTwo = new BlockPos(2, 1, 1);
        helper.setBlock(footTwo, ModBlocks.ANTENNA_BASE.get());
        for (int i = 1; i <= 4; i++) helper.setBlock(footTwo.above(i), lattice(LatticeCable.HARDLINE));
        helper.setBlock(footTwo.above(5), ModBlocks.FM_DIPOLE.get());
        helper.setBlock(new BlockPos(3, 2, 0), ModBlocks.EQUIPMENT_RACK.get());
        helper.setBlock(new BlockPos(3, 2, 1), ModBlocks.EQUIPMENT_RACK.get());
        Checks.landlineRack(helper, new BlockPos(3, 1, 1));
        helper.runAfterDelay(10, () -> {
            RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(RACK);
            StationBlockEntity studio = (StationBlockEntity) helper.getBlockEntity(STATION);
            studio.apply("Jazz", F, "jazz.mp3", true);
            check(helper, studio.siteId() != null, "the station is on the mainframe's site");
            check(helper, rack.insert(0, new ItemStack(ModItems.TRANSMITTER.get())), "a transmitter is fitted");
            BlockPos rackAt = helper.absolutePos(RACK);
            ModuleNode.Id transmitter = new ModuleNode.Id(rackAt, 0);
            ModuleNode.Id landlineRack = new ModuleNode.Id(helper.absolutePos(LINE), 0);
            check(helper, Checks.feedTransmitter(helper, STATION, RACK) == Cabling.Result.DONE,
                    "the station binds to the transmitter");
            check(helper, Checks.feedLandlineRack(helper, RACK, LINE) == Cabling.Result.DONE,
                    "the transmitter wires to the landline rack");
            check(helper, Checks.onCoax(helper, FOOT, LINE), "the landline plugs the base into the landline rack");

            AntennaStore antennas = AntennaStore.of(helper.getLevel());
            check(helper, antennas.basesOnSite(studio.siteId()).size() == 2, "both bases sit on the one site");
            UUID bound = antennas.idAt(helper.absolutePos(FOOT));
            UUID other = antennas.idAt(helper.absolutePos(footTwo));
            check(helper, bound != null && other != null && !bound.equals(other),
                    "both bases are antennas on the store");
            Station station = studio.station();
            StationRouting.Feed feed = Checks.feedOf(helper, station);
            check(helper, feed.antennas().size() == 1 && feed.antennas().contains(bound),
                    "the feed seeds from the bound base only: " + feed.antennas());
            check(helper, !feed.antennas().contains(other), "and never from the other base on the site");
            check(helper, heard(helper, station).size() == 1, "a radio near the bound base hears the station");

            for (int i = 1; i <= 4; i++) helper.setBlock(FOOT.above(i), Blocks.AIR);
            helper.runAfterDelay(4, () -> {
                check(helper, AntennaStore.of(helper.getLevel()).idAt(helper.absolutePos(FOOT)) == null,
                        "the bound base's tower is gone");
                check(helper, AntennaStore.of(helper.getLevel()).idAt(helper.absolutePos(footTwo)) != null,
                        "the other base still stands on the same site");
                check(helper, heard(helper, studio.station()).isEmpty(),
                        "and the station is off air: the other base does not carry it");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void takingTheTransmitterModuleOutClearsTheStationBinding(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(RACK);
            StationBlockEntity studio = (StationBlockEntity) helper.getBlockEntity(STATION);
            studio.apply("Jazz", F, "jazz.mp3", true);
            check(helper, rack.insert(0, new ItemStack(ModItems.TRANSMITTER.get())), "a transmitter is fitted");
            BlockPos rackAt = helper.absolutePos(RACK);
            ModuleNode.Id transmitter = new ModuleNode.Id(rackAt, 0);
            ModuleNode.Id landlineRack = new ModuleNode.Id(helper.absolutePos(LINE), 0);
            check(helper, Checks.feedTransmitter(helper, STATION, RACK) == Cabling.Result.DONE,
                    "the station binds to the transmitter");
            check(helper, Checks.feedLandlineRack(helper, RACK, LINE) == Cabling.Result.DONE,
                    "the transmitter wires to the landline rack");
            check(helper, Checks.onCoax(helper, FOOT, LINE), "the landline plugs the base into the landline rack");
            UUID site = studio.siteId();
            check(helper, !heard(helper, studio.station()).isEmpty(), "the station is on air to start with");
            check(helper, rack.removeAt(0).is(ModItems.TRANSMITTER.get()), "the transmitter module comes out");
            check(helper, RackModuleStore.of(helper.getLevel()).routeOf(transmitter).status()
                    == Transmitter.Status.NO_TRANSMITTER, "the route is gone");
            check(helper, heard(helper, studio.station()).isEmpty(), "and the station is off air at once");
            List<Wire> wires = RackModuleStore.of(helper.getLevel()).wiresOf(site);
            check(helper, wires.stream().noneMatch(wire -> ExplicitWiring.touches(wire, transmitter)),
                    "the transmitter's wire is dropped");
            check(helper, wires.contains(Wire.of(Wire.End.of(landlineRack, LandlineRack.COAX_OUT),
                    Wire.End.antennaAt(helper.absolutePos(FOOT)))), "the landline rack's jack wire to the base stays");
            helper.runAfterDelay(5, () -> {
                check(helper, studio.transmitter() == null, "the station's binding is cleared");
                Station stored = StationStore.of(helper.getLevel().getServer()).get(studio.stationId());
                check(helper, stored != null && stored.transmitters().isEmpty(), "and the station store clears it too");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void breakingTheRackClearsTheStationBinding(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(RACK);
            StationBlockEntity studio = (StationBlockEntity) helper.getBlockEntity(STATION);
            studio.apply("Jazz", F, "jazz.mp3", true);
            check(helper, rack.insert(0, new ItemStack(ModItems.TRANSMITTER.get())), "a transmitter is fitted");
            BlockPos rackAt = helper.absolutePos(RACK);
            ModuleNode.Id transmitter = new ModuleNode.Id(rackAt, 0);
            ModuleNode.Id landlineRack = new ModuleNode.Id(helper.absolutePos(LINE), 0);
            check(helper, Checks.feedTransmitter(helper, STATION, RACK) == Cabling.Result.DONE,
                    "the station binds to the transmitter");
            check(helper, Checks.feedLandlineRack(helper, RACK, LINE) == Cabling.Result.DONE,
                    "the transmitter wires to the landline rack");
            check(helper, Checks.onCoax(helper, FOOT, LINE), "the landline plugs the base into the landline rack");
            UUID site = studio.siteId();
            check(helper, !heard(helper, studio.station()).isEmpty(), "the station is on air to start with");
            helper.setBlock(RACK, Blocks.AIR);
            check(helper, RackModuleStore.of(helper.getLevel()).routeOf(transmitter).status()
                    == Transmitter.Status.NO_TRANSMITTER, "the route is gone with the rack");
            check(helper, heard(helper, studio.station()).isEmpty(), "and the station is off air at once");
            check(helper, RackModuleStore.of(helper.getLevel()).wiresOf(site).stream()
                    .noneMatch(wire -> ExplicitWiring.touches(wire, transmitter)), "its wire is dropped");
            helper.runAfterDelay(5, () -> {
                check(helper, studio.transmitter() == null, "the station's binding is cleared");
                Station stored = StationStore.of(helper.getLevel().getServer()).get(studio.stationId());
                check(helper, stored != null && stored.transmitters().isEmpty(), "and the station store clears it too");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aStationWithoutACableIsOffAirAndForgetsItsTransmitter(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(RACK);
            StationBlockEntity studio = (StationBlockEntity) helper.getBlockEntity(STATION);
            studio.apply("Jazz", F, "jazz.mp3", true);
            check(helper, rack.insert(0, new ItemStack(ModItems.TRANSMITTER.get())), "a transmitter is fitted");
            check(helper, Checks.feedLandlineRack(helper, RACK, LINE) == Cabling.Result.DONE,
                    "the transmitter is cabled to the landline rack");
            Cabling.Station plug = new Cabling.Station(helper.absolutePos(STATION));

            studio.feedTransmitters(List.of(new ModuleNode.Id(helper.absolutePos(RACK), 0)));
            check(helper, heard(helper, studio.station()).isEmpty(), "a link left over from the old screen sends nothing");
            check(helper, Cabling.unplug(helper.getLevel(), plug) == 0, "and gives no cable back");
            studio.onLoad();
            check(helper, studio.transmitter() == null, "it is forgotten when the station loads");

            studio.feedTransmitters(List.of(new ModuleNode.Id(helper.absolutePos(RACK), 0)));
            check(helper, Checks.feedTransmitter(helper, STATION, RACK) == Cabling.Result.DONE,
                    "it doesn't stand in the way of a cable");
            check(helper, heard(helper, studio.station()).size() == 1, "and with a cable the station is heard");
            studio.onLoad();
            check(helper, studio.transmitter() != null, "a cabled station keeps its transmitter");
            check(helper, Cabling.unplug(helper.getLevel(), plug) == 1, "unplugging gives one cable back");
            check(helper, Cabling.unplug(helper.getLevel(), plug) == 0, "and only one");
            check(helper, heard(helper, studio.station()).isEmpty(), "and the station is off air");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void bindingsAndWiresSurviveSaveAndLoad(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(RACK);
            StationBlockEntity studio = (StationBlockEntity) helper.getBlockEntity(STATION);
            studio.apply("Jazz", F, "jazz.mp3", true);
            check(helper, rack.insert(0, new ItemStack(ModItems.TRANSMITTER.get())), "a transmitter is fitted");
            BlockPos rackAt = helper.absolutePos(RACK);
            ModuleNode.Id transmitter = new ModuleNode.Id(rackAt, 0);
            ModuleNode.Id landlineRack = new ModuleNode.Id(helper.absolutePos(LINE), 0);
            check(helper, Checks.feedTransmitter(helper, STATION, RACK) == Cabling.Result.DONE,
                    "the station binds to the transmitter");
            check(helper, Checks.feedLandlineRack(helper, RACK, LINE) == Cabling.Result.DONE,
                    "the transmitter wires to the landline rack");
            check(helper, Checks.onCoax(helper, FOOT, LINE), "the landline plugs the base into the landline rack");
            UUID site = studio.siteId();
            Wire wire = Wire.of(Wire.End.of(transmitter, 0), Wire.End.of(landlineRack, 0));
            check(helper, RackModuleStore.of(helper.getLevel()).wiresOf(site).contains(wire),
                    "the transmitter wire is stored as a Wire record");

            HolderLookup.Provider registries = helper.getLevel().registryAccess();
            CompoundTag rackTag = RackModuleStore.of(helper.getLevel()).save(new CompoundTag(), registries);
            RackModuleStore loadedRack = RackModuleStore.load(rackTag, registries);
            check(helper, loadedRack.wiresOf(site).contains(wire), "the wire comes back after a save and load");
            Transmitter.Route route = loadedRack.routeOf(transmitter);
            check(helper, route.status() == Transmitter.Status.ON_AIR, "the route is still on air: " + route.status());
            check(helper, landlineRack.equals(route.landlineRack()), "through the same landline rack");
            check(helper, helper.absolutePos(FOOT).equals(route.base()), "to the same base");

            StationStore stations = StationStore.of(helper.getLevel().getServer());
            StationStore loadedStations = StationStore.load(stations.save(new CompoundTag(), registries), registries);
            Station stored = loadedStations.get(studio.stationId());
            check(helper, stored != null && List.of(transmitter).equals(stored.transmitters()),
                    "the station store keeps the binding");

            CompoundTag stationTag = studio.saveWithFullMetadata(registries);
            StationBlockEntity loadedStudio = new StationBlockEntity(helper.absolutePos(STATION),
                    helper.getBlockState(STATION));
            loadedStudio.loadWithComponents(stationTag, registries);
            check(helper, transmitter.equals(loadedStudio.transmitter()), "the station block keeps the binding");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void anFmTowerNeedsAWorkingDipoleAndTheScreensSayWhy(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(RACK);
            StationBlockEntity studio = (StationBlockEntity) helper.getBlockEntity(STATION);
            studio.apply("Jazz", F, "jazz.mp3", true);
            rack.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
            ModuleRadio.stateOf(rack, 0).setFrequency(F);
            Checks.feedTransmitter(helper, STATION, RACK);
            Checks.feedLandlineRack(helper, RACK, LINE);
            dipoleIs(helper, studio, F, FmDipole.WORKS, "a dipole on a cabled tower works");

            helper.setBlock(FOOT.above(5), Blocks.AIR);
            dipoleIs(helper, studio, F, FmDipole.MISSING, "without one there is no FM");
            ModuleRadio.stateOf(rack, 0).setFrequency(AM);
            dipoleIs(helper, studio, AM, FmDipole.WORKS, "AM does not need it");
            ModuleRadio.stateOf(rack, 0).setFrequency(F);

            for (LatticeCable cable : new LatticeCable[]{LatticeCable.THIN, LatticeCable.SHIELDED, LatticeCable.HARDLINE}) {
                for (int i = 1; i <= 4; i++) helper.setBlock(FOOT.above(i), lattice(cable));
                helper.setBlock(FOOT.above(5), ModBlocks.FM_DIPOLE.get());
                dipoleIs(helper, studio, F, FmDipole.WORKS, "any cable will do: " + cable);
            }

            helper.setBlock(FOOT.above(3), lattice(LatticeCable.NONE));
            dipoleIs(helper, studio, F, FmDipole.NOT_CABLED, "a gap in the cable cuts it off");
            helper.setBlock(FOOT.above(3), lattice(LatticeCable.HARDLINE));
            dipoleIs(helper, studio, F, FmDipole.WORKS, "and closing the gap brings it back");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aCollinearCarriesItsPartOfTheBandAndTheScreensSayWhich(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(RACK);
            StationBlockEntity studio = (StationBlockEntity) helper.getBlockEntity(STATION);
            studio.apply("Jazz", F, "jazz.mp3", true);
            rack.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
            Checks.feedTransmitter(helper, STATION, RACK);
            Checks.feedLandlineRack(helper, RACK, LINE);
            helper.setBlock(FOOT.above(5), Blocks.AIR);
            for (int i = 2; i <= 4; i++) helper.setBlock(FOOT.above(i).relative(COLLINEAR_SIDE), ModBlocks.COLLINEAR.get()
                    .defaultBlockState().setValue(dev.openchannel.block.CollinearBlock.FACING, COLLINEAR_SIDE));
            BlockPos base = helper.absolutePos(FOOT);
            for (int hundredths : new int[]{9_800, 8_900}) {
                Frequency on = Frequency.ofHundredths(hundredths);
                boolean works = hundredths == 9_800;
                ModuleRadio.stateOf(rack, 0).setFrequency(on);
                FmDipole shown = Checks.reading(helper, LINE).dipole();
                check(helper, shown == (works ? FmDipole.WORKS : FmDipole.OUTSIDE), "the landline rack on " + on + ": " + shown);
                check(helper, (Checks.reading(helper, LINE).warning() == null) == works, "and its display");
                check(helper, !StationView.lacksDipole(helper.getLevel(), base, on)
                        && StationView.outsideCollinear(helper.getLevel(), base, on) != works, "the station on " + on);
                check(helper, StationView.outletsOf(studio).getFirst().problem() == (works ? null
                        : StationView.Status.OUTSIDE_COLLINEAR), "its screen on " + on);
                check(helper, heard(helper, studio.station().tunedTo(on), on).isEmpty() != works, "on the radio on " + on);
            }
            helper.succeed();
        });
    }

    private static void dipoleIs(GameTestHelper helper, StationBlockEntity studio, Frequency on, FmDipole wanted,
                                 String what) {
        FmDipole shown = Checks.reading(helper, LINE).dipole();
        check(helper, shown == wanted, what + ": the landline rack says " + shown);
        boolean works = wanted == FmDipole.WORKS;
        check(helper, StationView.lacksDipole(helper.getLevel(), helper.absolutePos(FOOT), on) != works,
                what + ": and so does the station");
        check(helper, heard(helper, studio.station().tunedTo(on), on).isEmpty() != works, what + ": on the radio");
    }
}

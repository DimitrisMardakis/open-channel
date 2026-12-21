package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.rack.modules.AntennaController;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.modules.Transmitter;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.PathLosses;
import dev.openchannel.signal.Relay;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.station.Station;
import dev.openchannel.station.StationBlockEntity;
import dev.openchannel.station.StationRouting;
import dev.openchannel.station.StationView;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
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
    private static final BlockPos STATION = new BlockPos(3, 1, 0);
    private static final Frequency F = Frequency.ofHundredths(9835);
    private static final Frequency AM = Frequency.ofHundredths(100);

    private TransmitterTests() {}

    private static BlockState lattice(LatticeCable cable) {
        return ModBlocks.TEST_LATTICE.get().defaultBlockState().setValue(TestLatticeBlock.CABLE, cable);
    }

    private static void site(GameTestHelper helper) {
        helper.setBlock(FOOT, ModBlocks.ANTENNA_BASE.get());
        for (int i = 1; i <= 4; i++) helper.setBlock(FOOT.above(i), lattice(LatticeCable.HARDLINE));
        helper.setBlock(CABLE, ModBlocks.SHIELDED_LANDLINE.get());
        Checks.mainframe(helper, CABINET);
        helper.setBlock(RACK, ModBlocks.EQUIPMENT_RACK.get());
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
        return StationRouting.receivers(snapshot, station, Transmitter.feedOf(helper.getLevel(), station));
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aMainframeWithoutPowerKeepsTheStationOffAirAndSaysSo(GameTestHelper helper) {
        helper.setBlock(FOOT, ModBlocks.ANTENNA_BASE.get());
        for (int i = 1; i <= 4; i++) helper.setBlock(FOOT.above(i), lattice(LatticeCable.HARDLINE));
        helper.setBlock(CABLE, ModBlocks.SHIELDED_LANDLINE.get());
        helper.setBlock(CABINET, ModBlocks.MAINFRAME.get());
        helper.setBlock(RACK, ModBlocks.EQUIPMENT_RACK.get());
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
            rack.insert(2, new ItemStack(ModItems.ANTENNA_CONTROLLER.get()));
            BlockPos rackAt = helper.absolutePos(RACK);
            ModuleNode.Id transmitter = new ModuleNode.Id(rackAt, 0);
            Transmitter.bindSource(helper.getLevel(), studio, transmitter);
            Transmitter.bindController(helper.getLevel(), transmitter, new ModuleNode.Id(rackAt, 2));
            AntennaController.bind(helper.getLevel(), rackAt, 2, helper.absolutePos(FOOT));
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
    public static void aStationGoesOutThroughItsTransmitterControllerAndBase(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(RACK);
            StationBlockEntity studio = (StationBlockEntity) helper.getBlockEntity(STATION);
            studio.apply("Jazz", F, "jazz.mp3", true);
            check(helper, studio.siteId() != null, "the station is on the mainframe's site");
            check(helper, rack.insert(0, new ItemStack(ModItems.TRANSMITTER.get())), "a transmitter is fitted");
            check(helper, rack.insert(2, new ItemStack(ModItems.ANTENNA_CONTROLLER.get())), "a controller is fitted");
            BlockPos rackAt = helper.absolutePos(RACK);
            ModuleNode.Id transmitter = new ModuleNode.Id(rackAt, 0);
            ModuleNode.Id controller = new ModuleNode.Id(rackAt, 2);

            check(helper, heard(helper, studio.station()).isEmpty(), "with no transmitter it is off air");
            Transmitter.Result source = Transmitter.bindSource(helper.getLevel(), studio, transmitter);
            check(helper, source == Transmitter.Result.DONE, "the station binds to the transmitter: " + source);
            check(helper, heard(helper, studio.station()).isEmpty(), "a transmitter alone is still off air");

            Transmitter.Result wire = Transmitter.bindController(helper.getLevel(), transmitter, controller);
            check(helper, wire == Transmitter.Result.DONE, "the transmitter wires to the controller: " + wire);
            AntennaController.Result base = AntennaController.bind(helper.getLevel(), rackAt, 2,
                    helper.absolutePos(FOOT));
            check(helper, base == AntennaController.Result.DONE, "the controller binds to the base: " + base);

            Station station = studio.station();
            Transmitter.Route route = RackModuleStore.of(helper.getLevel()).routeOf(transmitter);
            check(helper, route.status() == Transmitter.Status.ON_AIR, "the route is complete: " + route.status());
            StationRouting.Feed feed = Transmitter.feedOf(helper.getLevel(), station);
            check(helper, !feed.antennas().isEmpty(), "the feed seeds from the bound base");
            List<RadioNetwork.Link> links = heard(helper, station);
            check(helper, links.size() == 1, "a radio near the base hears the station: " + links.size());
            check(helper, StationView.siteProblem(helper.getLevel(), station.site(), helper.absolutePos(FOOT)) == null,
                    "and the station screen reports no site problem");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void anAmStationGoesOutThroughItsTransmitterControllerAndBase(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(RACK);
            StationBlockEntity studio = (StationBlockEntity) helper.getBlockEntity(STATION);
            studio.apply("Jazz", AM, "jazz.mp3", true);
            check(helper, studio.siteId() != null, "the station is on the mainframe's site");
            check(helper, rack.insert(0, new ItemStack(ModItems.TRANSMITTER.get())), "a transmitter is fitted");
            check(helper, rack.insert(2, new ItemStack(ModItems.ANTENNA_CONTROLLER.get())), "a controller is fitted");
            BlockPos rackAt = helper.absolutePos(RACK);
            ModuleNode.Id transmitter = new ModuleNode.Id(rackAt, 0);
            ModuleNode.Id controller = new ModuleNode.Id(rackAt, 2);

            check(helper, heard(helper, studio.station(), AM).isEmpty(), "with no transmitter it is off air");
            Transmitter.Result source = Transmitter.bindSource(helper.getLevel(), studio, transmitter);
            check(helper, source == Transmitter.Result.DONE, "the station binds to the transmitter: " + source);
            check(helper, heard(helper, studio.station(), AM).isEmpty(), "a transmitter alone is still off air");

            Transmitter.Result wire = Transmitter.bindController(helper.getLevel(), transmitter, controller);
            check(helper, wire == Transmitter.Result.DONE, "the transmitter wires to the controller: " + wire);
            AntennaController.Result base = AntennaController.bind(helper.getLevel(), rackAt, 2,
                    helper.absolutePos(FOOT));
            check(helper, base == AntennaController.Result.DONE, "the controller binds to the base: " + base);

            Station station = studio.station();
            Transmitter.Route route = RackModuleStore.of(helper.getLevel()).routeOf(transmitter);
            check(helper, route.status() == Transmitter.Status.ON_AIR, "the route is complete: " + route.status());
            StationRouting.Feed feed = Transmitter.feedOf(helper.getLevel(), station);
            check(helper, !feed.antennas().isEmpty(), "the feed seeds from the bound base");
            List<RadioNetwork.Link> links = heard(helper, station, AM);
            check(helper, links.size() == 1, "a radio near the base hears the station: " + links.size());
            helper.succeed();
        });
    }
}

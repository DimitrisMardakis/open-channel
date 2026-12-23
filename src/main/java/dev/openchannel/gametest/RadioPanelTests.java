package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.network.LampPayload;
import dev.openchannel.rack.Cabling;
import dev.openchannel.rack.Control;
import dev.openchannel.rack.Controls;
import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.RackModuleItem;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.modules.ModuleRadio;
import dev.openchannel.rack.modules.RadioPanel;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.FrequencyBand;
import dev.openchannel.radio.Hearing;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.PathLosses;
import dev.openchannel.signal.Relay;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.station.Station;
import dev.openchannel.station.StationBlockEntity;
import dev.openchannel.station.StationRouting;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RadioPanelTests {
    private static final BlockPos FOOT = new BlockPos(0, 1, 0);
    private static final BlockPos CABINET = new BlockPos(2, 1, 0);
    private static final BlockPos RACK = new BlockPos(2, 2, 0);
    private static final BlockPos LINE = new BlockPos(1, 2, 0);
    private static final BlockPos STATION = new BlockPos(3, 1, 0);
    private static final Frequency FM = Frequency.ofHundredths(9835);
    private static final Frequency OTHER_FM = Frequency.ofHundredths(8910);
    private static final int BAY = 0;

    private RadioPanelTests() {}

    private static RackBlockEntity rackWith(GameTestHelper helper, RackModuleItem module) {
        helper.setBlock(RACK, ModBlocks.EQUIPMENT_RACK.get().defaultBlockState()
                .setValue(RackBlock.FACING, Direction.NORTH));
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(RACK);
        check(helper, rack.insert(BAY, new ItemStack(module)), "the module fits");
        return rack;
    }

    private static ModuleBehaviour panelOf(RackBlockEntity rack) {
        return ((RackModuleItem) rack.moduleAt(BAY).getItem()).behaviour();
    }

    private static boolean use(GameTestHelper helper, String name, int steps) {
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(RACK);
        List<Control> controls = panelOf(rack).controls();
        for (int i = 0; i < controls.size(); i++) {
            if (controls.get(i).name().equals(name)) {
                return Controls.use(helper.getLevel(), new Controls.Place(helper.absolutePos(RACK), BAY, i), steps, null);
            }
        }
        throw new IllegalArgumentException(name);
    }

    private static boolean lit(RackBlockEntity rack, String name) {
        Lamp lamp = panelOf(rack).lamps().stream().filter(one -> one.name().equals(name)).findFirst().orElseThrow();
        return lamp.lit(rack.moduleAt(BAY), rack.statusOf(BAY));
    }

    private static Frequency tuned(RackBlockEntity rack) {
        return ModuleRadio.frequencyOf(rack.moduleAt(BAY));
    }

    private static void tower(GameTestHelper helper) {
        helper.setBlock(FOOT, ModBlocks.ANTENNA_BASE.get());
        for (int i = 1; i <= 4; i++) {
            helper.setBlock(FOOT.above(i), ModBlocks.TEST_LATTICE.get().defaultBlockState()
                    .setValue(TestLatticeBlock.CABLE, LatticeCable.HARDLINE));
        }
        helper.setBlock(FOOT.above(5), ModBlocks.FM_DIPOLE.get());
        helper.setBlock(new BlockPos(1, 1, 0), ModBlocks.SHIELDED_LANDLINE.get());
        Checks.mainframe(helper, CABINET);
        Checks.landlineRack(helper, LINE);
    }

    @GameTest(template = "empty")
    public static void theKnobsTuneAndThePowerSwitchSwitches(GameTestHelper helper) {
        FrequencyBand band = OpenChannelConfig.band();
        for (RackModuleItem module : List.of(ModItems.TRANSMITTER.get(), ModItems.RECEIVER.get())) {
            RackBlockEntity rack = rackWith(helper, module);
            ModuleRadio.stateOf(rack, BAY).setFrequency(FM);
            check(helper, use(helper, "Fine", 3) && tuned(rack).equals(band.step(FM, 3)), "FINE goes channel by channel");
            check(helper, use(helper, "Fine", -3) && tuned(rack).equals(FM), "and back");
            check(helper, use(helper, "Tune", 2) && tuned(rack).equals(band.step(FM, 200)), "TUNE goes faster");
            ModuleRadio.stateOf(rack, BAY).setFrequency(band.maximum());
            check(helper, use(helper, "Fine", 1) && tuned(rack).equals(band.minimum()),
                    "past the end it starts over, like every other radio: " + tuned(rack));
            use(helper, "Tune", Integer.MAX_VALUE);
            check(helper, band.contains(tuned(rack)), "a made-up turn stays in the band: " + tuned(rack));
            use(helper, "Tune", Integer.MIN_VALUE);
            check(helper, band.contains(tuned(rack)), "also the other way: " + tuned(rack));
            check(helper, use(helper, "Power", 1) && !ModuleRadio.isOn(rack.moduleAt(BAY)), "one press switches it off");
            check(helper, use(helper, "Power", 1) && ModuleRadio.isOn(rack.moduleAt(BAY)), "the next one on");
            helper.setBlock(RACK, net.minecraft.world.level.block.Blocks.AIR);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theBandButtonVisitsEveryBandAndComesBack(GameTestHelper helper) {
        RackBlockEntity rack = rackWith(helper, ModItems.TRANSMITTER.get());
        FrequencyBand allowed = OpenChannelConfig.band();
        ModuleRadio.stateOf(rack, BAY).setFrequency(allowed.minimum());
        List<BandPlan.Band> usable = BandPlan.DEFAULT.bands().stream()
                .filter(band -> band.contains(allowed.clamp(band.minimum()))).toList();
        check(helper, usable.size() > 1 && usable.getFirst().contains(tuned(rack)), "there are bands to visit");
        for (int i = 1; i <= usable.size(); i++) {
            use(helper, "Band", 1);
            BandPlan.Band wanted = usable.get(i % usable.size());
            check(helper, wanted.contains(tuned(rack)) && allowed.contains(tuned(rack)),
                    "press " + i + " lands in " + wanted.name() + ": " + tuned(rack));
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void tuningSavesIntoTheActivePresetAndIntoNoOther(GameTestHelper helper) {
        RackBlockEntity rack = rackWith(helper, ModItems.TRANSMITTER.get());
        ModuleRadio.stateOf(rack, BAY).setFrequency(FM);
        check(helper, ModuleRadio.activePreset(rack.moduleAt(BAY)) == 0, "a new one is on preset 1");
        check(helper, use(helper, "Preset 3", 1) && tuned(rack).equals(FM), "an empty preset starts where you were");
        ModuleRadio.stateOf(rack, BAY).setFrequency(OTHER_FM);
        var presets = ModuleRadio.presetsOf(rack.moduleAt(BAY));
        check(helper, presets.get(2).filter(OTHER_FM::equals).isPresent(), "tuning is saved in the active one");
        check(helper, presets.get(0).filter(FM::equals).isPresent() && presets.get(1).isEmpty()
                && presets.get(3).isEmpty(), "and in no other: " + presets);
        check(helper, use(helper, "Preset 1", 1) && tuned(rack).equals(FM), "preset 1 goes back");
        check(helper, use(helper, "Preset 3", 1) && tuned(rack).equals(OTHER_FM), "and preset 3 forward again: " + tuned(rack));
        check(helper, use(helper, "Preset 3", 1) && tuned(rack).equals(OTHER_FM), "the active one changes nothing");
        ItemStack taken = rack.removeAt(BAY);
        check(helper, ModuleRadio.activePreset(taken) == 2, "the module remembers which one was active");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aRadioModuleHasNoWindow(GameTestHelper helper) {
        RackBlockEntity rack = rackWith(helper, ModItems.TRANSMITTER.get());
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos at = helper.absolutePos(RACK);
        BlockHitResult bare = new BlockHitResult(RackFace.point(at, Direction.NORTH, 1.2, 0.2, 0), Direction.NORTH, at, false);
        check(helper, Controls.at(helper.getLevel(), at, Direction.NORTH, bare.getLocation()) == null, "this is bare panel");
        check(helper, helper.getBlockState(RACK).useWithoutItem(helper.getLevel(), player, bare) == InteractionResult.PASS,
                "a click on it does nothing");
        check(helper, rack.moduleAt(BAY).is(ModItems.TRANSMITTER.get()), "and the module stays");
        helper.succeed();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void onAirAndFaultFollowTheTransmitter(GameTestHelper helper) {
        tower(helper);
        RackBlockEntity rack = rackWith(helper, ModItems.TRANSMITTER.get());
        helper.runAfterDelay(10, () -> {
            ModuleRadio.stateOf(rack, BAY).setFrequency(FM);
            check(helper, lit(rack, "Fault") && !lit(rack, "On air"), "without a cable it is a fault");
            Checks.feedLandlineRack(helper, RACK, LINE);
            rack.refreshPanels();
            check(helper, lit(rack, "On air") && !lit(rack, "Fault"), "cabled to the tower it is on air");
            check(helper, lit(rack, "Preset 1") && !lit(rack, "Preset 2"), "only the active preset is lit");

            RackBlockEntity seen = new RackBlockEntity(rack.getBlockPos(), rack.getBlockState());
            seen.loadCustomOnly(rack.getUpdateTag(helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
            check(helper, lit(seen, "On air"), "a player who arrives later sees it too");
            check(helper, !rack.saveWithoutMetadata(helper.getLevel().registryAccess()).contains("lamps"),
                    "but it is never saved");

            helper.setBlock(FOOT.above(5), net.minecraft.world.level.block.Blocks.AIR);
            helper.runAfterDelay(5, () -> {
                rack.refreshPanels();
                check(helper, lit(rack, "Fault") && !lit(rack, "On air"), "FM without a dipole is a fault");
                use(helper, "Power", 1);
                for (Lamp lamp : panelOf(rack).lamps()) {
                    check(helper, !lit(rack, lamp.name()), "switched off, " + lamp.name() + " is dark");
                }
                check(helper, !Lamp.working(rack.statusOf(BAY)), "and so is the display");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aReceiverHearsVoicesAndStationsOnItsOwnFrequencyOnly(GameTestHelper helper) {
        tower(helper);
        RackBlockEntity rack = rackWith(helper, ModItems.RECEIVER.get());
        helper.setBlock(STATION, ModBlocks.STATION.get());
        helper.runAfterDelay(10, () -> {
            var dimension = helper.getLevel().dimension();
            ModuleRadio.stateOf(rack, BAY).setFrequency(FM);
            Cabling.Result cabled = Cabling.connect(helper.getLevel(), Checks.port(helper, RACK, BAY, "RF"),
                    Checks.port(helper, LINE, 0, "RF"));
            check(helper, cabled == Cabling.Result.DONE, "the receiver is cabled to the tower: " + cabled);
            rack.refreshPanels();
            check(helper, Lamp.working(rack.statusOf(BAY)) && !lit(rack, "Hearing"), "on, and nobody is talking");

            SignalModel model = OpenChannelConfig.signalModel();
            UUID tower = AntennaStore.of(helper.getLevel()).idAt(helper.absolutePos(FOOT));
            Relay relay = new Relay(AntennaStore.of(helper.getLevel()).antennas(helper.getLevel()), dimension, model,
                    PathLosses.NONE, Relay.Settings.DEFAULTS).withCircuits(RackModuleStore.of(helper.getLevel()).circuits());
            UUID talker = UUID.randomUUID();
            Vec3 near = Vec3.atCenterOf(helper.absolutePos(FOOT)).add(12, 0, 0);
            RadioNetwork.Snapshot snapshot = RadioNetwork.Snapshot.of(List.of(new RadioNetwork.RadioDevice(
                    UUID.randomUUID(), talker, dimension, near, FM, true, true)), List.of(), model)
                    .withRelays(Map.of(dimension, relay));
            Hearing talking = new Hearing(snapshot, dimension, List.of(), talker::equals);
            check(helper, talking.at(tower, FM), "somebody talking near the tower is heard");
            check(helper, !talking.at(tower, OTHER_FM), "but not on another frequency");
            float close = talking.heardAt(tower, FM).quality();
            Hearing farther = null;
            for (int away = 100; away <= 100_000 && (farther == null || farther.at(tower, FM)
                    && farther.heardAt(tower, FM).quality() >= close); away += 100) {
                farther = new Hearing(RadioNetwork.Snapshot.of(List.of(new RadioNetwork.RadioDevice(UUID.randomUUID(), talker,
                        dimension, near.add(away, 0, 0), FM, true, true)), List.of(), model)
                        .withRelays(Map.of(dimension, relay)), dimension, List.of(), talker::equals);
            }
            check(helper, farther.at(tower, FM) && farther.heardAt(tower, FM).quality() < close,
                    "and weaker from farther away");
            check(helper, !talking.at(UUID.randomUUID(), FM), "and not by a tower that isn't there");
            check(helper, !new Hearing(snapshot, dimension, List.of(), id -> false).at(tower, FM),
                    "a radio nobody talks into is not heard");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aPlayingStationLightsAReceiverOnItsFrequency(GameTestHelper helper) {
        tower(helper);
        RackBlockEntity rack = rackWith(helper, ModItems.TRANSMITTER.get());
        helper.setBlock(STATION, ModBlocks.STATION.get());
        helper.runAfterDelay(10, () -> {
            var dimension = helper.getLevel().dimension();
            ModuleRadio.stateOf(rack, BAY).setFrequency(FM);
            StationBlockEntity studio = (StationBlockEntity) helper.getBlockEntity(STATION);
            studio.apply("Jazz", FM, "jazz.mp3", true);
            Checks.feedTransmitter(helper, STATION, RACK);
            Checks.feedLandlineRack(helper, RACK, LINE);
            SignalModel model = OpenChannelConfig.signalModel();
            Relay relay = new Relay(AntennaStore.of(helper.getLevel()).antennas(helper.getLevel()), dimension, model,
                    PathLosses.NONE, Relay.Settings.DEFAULTS).withCircuits(RackModuleStore.of(helper.getLevel()).circuits());
            RadioNetwork.Snapshot snapshot = RadioNetwork.Snapshot.of(List.of(), List.of(), model)
                    .withRelays(Map.of(dimension, relay));
            Station station = studio.station();
            StationRouting.Airing airing = new StationRouting.Airing(station, Checks.feedOf(helper, station));
            UUID tower = AntennaStore.of(helper.getLevel()).idAt(helper.absolutePos(FOOT));
            Hearing playing = new Hearing(snapshot, dimension, List.of(airing), id -> false);
            check(helper, playing.at(tower, FM), "the station is on the air on its frequency");
            check(helper, !playing.at(tower, OTHER_FM), "and on no other");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void theSignalMeterShowsHowStrongItIs(GameTestHelper helper) {
        RackBlockEntity rack = rackWith(helper, ModItems.RECEIVER.get());
        ItemStack stack = rack.moduleAt(BAY);
        var meter = panelOf(rack).gauges().getFirst();
        check(helper, meter.fraction(stack, 0) == 0 && meter.fraction(stack, Lamp.WORKING) == 0, "at rest with no signal");
        check(helper, !meter.describe(stack, 0).equals(meter.describe(stack, Lamp.WORKING)), "off is not the same as silence");
        double before = 0;
        for (float quality : new float[] {0.001f, 0.25f, 0.5f, 1f}) {
            int status = Lamp.WORKING | RadioPanel.GOOD | RadioPanel.signalBits(quality);
            double needle = meter.fraction(stack, status);
            check(helper, needle > before && Math.abs(needle - quality) <= 0.05, quality + " puts the needle at " + needle);
            check(helper, status <= 0xFF && Lamp.working(status) && (status & RadioPanel.GOOD) != 0 && (status & RadioPanel.FAULT) == 0,
                    "it fits next to the lamps: " + status);
            before = needle;
        }
        check(helper, before == 1, "a clear signal fills the meter");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theLampsCrossTheNetworkIntact(GameTestHelper helper) {
        RackBlockEntity rack = rackWith(helper, ModItems.TRANSMITTER.get());
        LampPayload sent = new LampPayload(helper.absolutePos(RACK), 0xFE00_0083);
        var buffer = Unpooled.buffer();
        LampPayload.STREAM_CODEC.encode(buffer, sent);
        LampPayload read = LampPayload.STREAM_CODEC.decode(buffer);
        check(helper, sent.equals(read), "the packet survives the trip");
        rack.showLamps(read.lamps());
        check(helper, rack.statusOf(0) == 0x83 && rack.statusOf(1) == 0 && rack.statusOf(3) == 0xFE,
                "every bay gets its own lamps, also the last one");
        helper.succeed();
    }
}

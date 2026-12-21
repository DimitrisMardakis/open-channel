package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaBaseBlockEntity;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.MainframeBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.rack.Cabling;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.SiteCircuits;
import dev.openchannel.rack.modules.AntennaController;
import dev.openchannel.rack.modules.Diplexer;
import dev.openchannel.rack.modules.ModuleRadio;
import dev.openchannel.rack.modules.Receiver;
import dev.openchannel.rack.modules.Transmitter;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.FrequencyBand;
import dev.openchannel.radio.RadioCommands;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.radio.RadioTarget;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.PathLosses;
import dev.openchannel.signal.Relay;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.station.Station;
import dev.openchannel.station.StationBroadcaster;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RebroadcastTests {
    private static final Frequency HEAR = Frequency.ofHundredths(9835);
    private static final Frequency SEND = Frequency.ofHundredths(10110);
    private static final SignalModel MODEL = SignalModel.forRange(256, 12);
    private static final BlockPos NEAR_FOOT = new BlockPos(0, 1, 0);
    private static final BlockPos CABINET = new BlockPos(1, 1, 0);
    private static final BlockPos LOWER = new BlockPos(1, 2, 0);
    private static final BlockPos UPPER = new BlockPos(1, 3, 0);
    private static final BlockPos TOP = new BlockPos(1, 4, 0);
    private static final BlockPos FAR_FOOT = new BlockPos(4, 1, 3);

    private RebroadcastTests() {}

    private static BlockState lattice() {
        return ModBlocks.TEST_LATTICE.get().defaultBlockState().setValue(TestLatticeBlock.CABLE, LatticeCable.HARDLINE);
    }

    private static void tower(GameTestHelper helper, BlockPos foot) {
        helper.setBlock(foot, ModBlocks.ANTENNA_BASE.get());
        for (int i = 1; i <= 4; i++) helper.setBlock(foot.above(i), lattice());
    }

    private static RackBlockEntity rack(GameTestHelper helper, BlockPos at) {
        helper.setBlock(at, ModBlocks.EQUIPMENT_RACK.get());
        return (RackBlockEntity) helper.getBlockEntity(at);
    }

    private static int portIndex(ModuleBehaviour behaviour, String name) {
        for (int i = 0; i < behaviour.ports().size(); i++) {
            if (behaviour.ports().get(i).name().equals(name)) return i;
        }
        throw new IllegalArgumentException(name);
    }

    private static Cabling.ModulePort port(GameTestHelper helper, BlockPos rack, int bay, ModuleBehaviour behaviour,
                                           String name) {
        return new Cabling.ModulePort(new ModuleNode.Id(helper.absolutePos(rack), bay), portIndex(behaviour, name));
    }

    private static void cable(GameTestHelper helper, Cabling.Plug a, Cabling.Plug b, String what) {
        Cabling.Result result = Cabling.connect(helper.getLevel(), a, b);
        check(helper, result == Cabling.Result.DONE, what + ": " + result);
    }

    private static List<SiteCircuits.Translator> translatorsHere(GameTestHelper helper) {
        UUID site = MainframeBlock.siteIdAt(helper.getLevel().dimension(), helper.absolutePos(CABINET));
        return RackModuleStore.of(helper.getLevel()).circuits().translators().stream()
                .filter(translator -> translator.site().equals(site)).toList();
    }

    @GameTest(template = "empty")
    public static void aReceiverIsTunedLikeARadioBlock(GameTestHelper helper) {
        RackBlockEntity rack = rack(helper, LOWER);
        rack.insert(0, new ItemStack(ModItems.RECEIVER.get()));
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.moveTo(Vec3.atCenterOf(helper.absolutePos(LOWER)).add(0, 0, -1.5));
        FrequencyBand band = OpenChannelConfig.band();
        Frequency wanted = band.step(band.minimum(), 3);
        RadioTarget target = new RadioTarget.Module(helper.absolutePos(LOWER), 0);
        check(helper, RadioCommands.setFrequency(player, target, wanted, band) == RadioCommands.Result.OK,
                "the radio commands reach a receiver in a rack");
        check(helper, ModuleRadio.frequencyOf(rack.moduleAt(0)).equals(wanted), "and tune it");
        check(helper, RadioCommands.setFrequency(player, new RadioTarget.Module(helper.absolutePos(LOWER), 2),
                wanted, band) == RadioCommands.Result.RADIO_NOT_FOUND, "an empty bay has nothing to tune");
        var buffer = Unpooled.buffer();
        RadioTarget.STREAM_CODEC.encode(buffer, target);
        check(helper, target.equals(RadioTarget.STREAM_CODEC.decode(buffer)), "the target crosses the network intact");
        helper.succeed();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aReceiverHearsOneTowerAndATransmitterResendsItFromAnother(GameTestHelper helper) {
        tower(helper, NEAR_FOOT);
        tower(helper, FAR_FOOT);
        Checks.mainframe(helper, CABINET);
        BlockPos studioAt = new BlockPos(2, 1, 0);
        helper.setBlock(studioAt, ModBlocks.STATION.get());
        RackBlockEntity lower = rack(helper, LOWER), upper = rack(helper, UPPER);
        lower.insert(0, new ItemStack(ModItems.RECEIVER.get()));
        lower.insert(2, new ItemStack(ModItems.ANTENNA_CONTROLLER.get()));
        upper.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        upper.insert(2, new ItemStack(ModItems.ANTENNA_CONTROLLER.get()));
        helper.runAfterDelay(10, () -> {
            ModuleRadio.stateOf(lower, 0).setFrequency(HEAR);
            ModuleRadio.stateOf(upper, 0).setFrequency(SEND);
            ModuleBehaviour receiver = Receiver.behaviour(), transmitter = Transmitter.behaviour();
            ModuleBehaviour controller = AntennaController.behaviour();
            check(helper, Cabling.connect(helper.getLevel(), port(helper, LOWER, 0, receiver, "Audio"),
                    new Cabling.Base(helper.absolutePos(NEAR_FOOT))) == Cabling.Result.RECEIVER_SIDES,
                    "a receiver doesn't cable to a tower");
            check(helper, Cabling.connect(helper.getLevel(), port(helper, LOWER, 0, receiver, "RF"),
                    port(helper, UPPER, 2, controller, "Antenna")) == Cabling.Result.RECEIVER_SIDES,
                    "and listens to a controller's RF jack, not its antenna jack");
            cable(helper, port(helper, LOWER, 2, controller, "Antenna"), new Cabling.Base(helper.absolutePos(NEAR_FOOT)),
                    "listening controller to the near tower");
            cable(helper, port(helper, LOWER, 2, controller, "RF"), port(helper, LOWER, 0, receiver, "RF"),
                    "listening controller to the receiver");
            cable(helper, port(helper, LOWER, 0, receiver, "Audio"), port(helper, UPPER, 0, transmitter, "Audio"),
                    "receiver into the transmitter");
            cable(helper, port(helper, UPPER, 0, transmitter, "RF"), port(helper, UPPER, 2, controller, "RF"),
                    "transmitter to the sending controller");
            cable(helper, port(helper, UPPER, 2, controller, "Antenna"), new Cabling.Base(helper.absolutePos(FAR_FOOT)),
                    "sending controller to the far tower");
            check(helper, Cabling.connect(helper.getLevel(), new Cabling.Station(helper.absolutePos(studioAt)),
                    port(helper, UPPER, 0, transmitter, "Audio")) == Cabling.Result.PORT_IN_USE,
                    "a station can't share the transmitter's input with the receiver");

            var antennas = dev.openchannel.radio.AntennaStore.of(helper.getLevel());
            List<SiteCircuits.Translator> translators = translatorsHere(helper);
            check(helper, translators.size() == 1, "one rebroadcast chain: " + translators);
            SiteCircuits.Translator found = translators.getFirst();
            check(helper, found.hears().equals(HEAR) && found.sends().equals(SEND),
                    "hearing on the receiver's frequency, sending on the transmitter's");
            check(helper, found.listensOn().equals(antennas.idAt(helper.absolutePos(NEAR_FOOT)))
                    && found.sendsFrom().equals(antennas.idAt(helper.absolutePos(FAR_FOOT))),
                    "listening on the near tower, sending from the far one");
            UUID site = MainframeBlock.siteIdAt(helper.getLevel().dimension(), helper.absolutePos(CABINET));
            check(helper, site.equals(found.site()), "on the mainframe's site");
            Cabling.ModulePort rxAudio = port(helper, LOWER, 0, receiver, "Audio");
            check(helper, Cabling.unplug(helper.getLevel(), rxAudio) == 1, "unplugging the audio cable");
            check(helper, translatorsHere(helper).isEmpty(), "ends the rebroadcast");
            cable(helper, port(helper, UPPER, 0, transmitter, "Audio"), rxAudio, "cabled again, transmitter end first");
            check(helper, translatorsHere(helper).size() == 1,
                    "and the audio jacks work whichever end went in first");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void aVoiceHeardOnOneFrequencyIsResentOnAnother(GameTestHelper helper) {
        UUID siteA = UUID.randomUUID(), siteB = UUID.randomUUID();
        Antenna near = Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, new Vec3(0, 64, 0), 32, Set.of(HEAR, SEND),
                true, Feeder.HARDLINE).cabledTo(siteA, Feeder.HARDLINE, 4);
        Antenna far = Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, new Vec3(6000, 64, 0), 32, Set.of(HEAR, SEND),
                true, Feeder.HARDLINE).cabledTo(siteB, Feeder.HARDLINE, 4);
        Relay bare = new Relay(List.of(near, far), Level.OVERWORLD, MODEL, PathLosses.NONE, Relay.Settings.DEFAULTS);
        SiteCircuits.Translator translator = new SiteCircuits.Translator(siteA,
                new ModuleNode.Id(BlockPos.ZERO, 0), HEAR, near.id(), new ModuleNode.Id(BlockPos.ZERO, 2), SEND,
                far.id());
        Relay translating = bare.withCircuits(new SiteCircuits(Map.of(), Map.of(), List.of(translator)));

        UUID talker = UUID.randomUUID(), listener = UUID.randomUUID();
        List<RadioNetwork.RadioDevice> radios = List.of(
                new RadioNetwork.RadioDevice(UUID.randomUUID(), talker, Level.OVERWORLD, new Vec3(-40, 64, 0), HEAR,
                        true, true),
                new RadioNetwork.RadioDevice(UUID.randomUUID(), listener, Level.OVERWORLD, new Vec3(6040, 64, 0), SEND,
                        true, true));
        boolean withoutHeard = RadioNetwork.Snapshot.of(radios, List.of(), MODEL)
                .withRelays(Map.of(Level.OVERWORLD, bare)).linksOf(talker).stream()
                .anyMatch(link -> listener.equals(link.receiver().holder()));
        check(helper, !withoutHeard, "without the rebroadcast the far listener on another frequency hears nothing");
        RadioNetwork.Link heard = RadioNetwork.Snapshot.of(radios, List.of(), MODEL)
                .withRelays(Map.of(Level.OVERWORLD, translating)).linksOf(talker).stream()
                .filter(link -> listener.equals(link.receiver().holder())).findFirst().orElse(null);
        check(helper, heard != null && heard.quality() > 0f,
                "with it, the voice heard on " + HEAR + " reaches the far listener on " + SEND);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aRebroadcastStationTakesTheTransmittersFrequency(GameTestHelper helper) {
        UUID site = UUID.randomUUID();
        Station original = new Station(UUID.randomUUID(), Level.OVERWORLD, new BlockPos(5, 64, 5), "Jazz", HEAR,
                "jazz.mp3", true, new Antenna.Cabled(UUID.randomUUID(), Feeder.HARDLINE, 3));
        ModuleNode.Id receiver = new ModuleNode.Id(new BlockPos(1, 64, 1), 0);
        ModuleNode.Id transmitter = new ModuleNode.Id(new BlockPos(1, 65, 1), 0);
        SiteCircuits.Translator translator = new SiteCircuits.Translator(site, receiver, HEAR, UUID.randomUUID(),
                transmitter, SEND, UUID.randomUUID());
        Station relayed = StationBroadcaster.relayedAs(original, translator);
        check(helper, relayed.frequency().equals(SEND), "sent on the transmitter's frequency");
        check(helper, relayed.source().equals(original.source()) && relayed.name().equals(original.name()),
                "carrying the station it heard");
        check(helper, transmitter.equals(relayed.transmitter()) && relayed.site() != null
                && site.equals(relayed.site().siteId()), "through the rebroadcasting site's transmitter");
        check(helper, relayed.id().equals(StationBroadcaster.relayedAs(original, translator).id())
                && !relayed.id().equals(original.id()), "as its own steady channel");
        helper.succeed();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aDiplexerTakesItsBandsFromItsTransmitterAndReceiver(GameTestHelper helper) {
        tower(helper, NEAR_FOOT);
        Checks.mainframe(helper, CABINET);
        RackBlockEntity lower = rack(helper, LOWER), upper = rack(helper, UPPER), top = rack(helper, TOP);
        lower.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        lower.insert(2, new ItemStack(ModItems.RECEIVER.get()));
        upper.insert(0, new ItemStack(ModItems.DIPLEXER.get()));
        top.insert(0, new ItemStack(ModItems.ANTENNA_CONTROLLER.get()));
        helper.runAfterDelay(10, () -> {
            ModuleRadio.stateOf(lower, 0).setFrequency(SEND);
            ModuleRadio.stateOf(lower, 2).setFrequency(HEAR);
            ModuleBehaviour diplexer = Diplexer.behaviour(), controller = AntennaController.behaviour();
            ModuleBehaviour transmitter = Transmitter.behaviour(), receiver = Receiver.behaviour();
            Cabling.Base base = new Cabling.Base(helper.absolutePos(NEAR_FOOT));
            check(helper, Cabling.connect(helper.getLevel(), port(helper, UPPER, 0, diplexer, "A"),
                    port(helper, TOP, 0, controller, "RF")) == Cabling.Result.DIPLEXER_SIDES,
                    "a diplexer's branch doesn't go to the controller");
            check(helper, Cabling.connect(helper.getLevel(), port(helper, UPPER, 0, diplexer, "Common"),
                    port(helper, LOWER, 2, receiver, "RF")) == Cabling.Result.RECEIVER_SIDES,
                    "the Common jack doesn't feed a receiver");
            check(helper, Cabling.connect(helper.getLevel(), port(helper, UPPER, 0, diplexer, "Common"), base)
                    == Cabling.Result.DIPLEXER_SIDES, "nor straight to the tower");
            cable(helper, port(helper, LOWER, 0, transmitter, "RF"), port(helper, UPPER, 0, diplexer, "A"),
                    "transmitter into branch A");
            cable(helper, port(helper, UPPER, 0, diplexer, "B"), port(helper, LOWER, 2, receiver, "RF"),
                    "branch B to the receiver");
            cable(helper, port(helper, UPPER, 0, diplexer, "Common"), port(helper, TOP, 0, controller, "RF"),
                    "diplexer to the controller, one cable both ways");
            cable(helper, port(helper, TOP, 0, controller, "Antenna"), base, "controller to the tower");

            RackModuleStore store = RackModuleStore.of(helper.getLevel());
            RackModuleStore.Feed feed = store.feedOf(helper.absolutePos(NEAR_FOOT));
            check(helper, feed != null && feed.diplexed() && feed.bands().equals(List.of(HEAR, SEND)),
                    "the tower is diplexed on the receiver's and transmitter's frequencies: " + feed);
            AntennaBaseBlockEntity antenna = (AntennaBaseBlockEntity) helper.getBlockEntity(NEAR_FOOT);
            check(helper, antenna.diplexed(), "and the base knows it");
            check(helper, dev.openchannel.radio.AntennaStore.of(helper.getLevel())
                    .bandsAt(helper.absolutePos(NEAR_FOOT)).equals(List.of(HEAR, SEND)), "and so does the network");
            ModuleNode.Id tx = new ModuleNode.Id(helper.absolutePos(LOWER), 0);
            Transmitter.Route route = store.routeOf(tx);
            check(helper, route.status() == Transmitter.Status.ON_AIR
                    && helper.absolutePos(NEAR_FOOT).equals(route.base()),
                    "the transmitter reaches the tower through the diplexer");
            UUID site = MainframeBlock.siteIdAt(helper.getLevel().dimension(), helper.absolutePos(CABINET));
            check(helper, helper.absolutePos(NEAR_FOOT).equals(
                    store.listeningBase(site, new ModuleNode.Id(helper.absolutePos(LOWER), 2))),
                    "and the receiver listens to it through the diplexer");
            ModuleRadio.stateOf(lower, 2).setFrequency(Frequency.ofHundredths(9500));
            check(helper, store.feedOf(helper.absolutePos(NEAR_FOOT)).bands()
                    .equals(List.of(Frequency.ofHundredths(9500), SEND)), "retuning the receiver moves its band");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aStationGoesOutOnItsTransmittersFrequencyNotItsOwn(GameTestHelper helper) {
        tower(helper, NEAR_FOOT);
        Checks.mainframe(helper, CABINET);
        BlockPos studioAt = new BlockPos(2, 1, 0);
        helper.setBlock(studioAt, ModBlocks.STATION.get());
        RackBlockEntity lower = rack(helper, LOWER);
        lower.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        helper.runAfterDelay(10, () -> {
            var studio = (dev.openchannel.station.StationBlockEntity) helper.getBlockEntity(studioAt);
            studio.apply("Jazz", HEAR, "jazz.mp3", true);
            check(helper, Transmitter.sendingOn(helper.getLevel(), studio.transmitter()) == null,
                    "with no transmitter the station has no frequency to send on");
            ModuleRadio.stateOf(lower, 0).setFrequency(SEND);
            cable(helper, new Cabling.Station(helper.absolutePos(studioAt)),
                    port(helper, LOWER, 0, Transmitter.behaviour(), "Audio"), "station into the transmitter");
            Station airing = Transmitter.onAir(helper.getLevel(), studio.station());
            check(helper, airing.frequency().equals(SEND),
                    "the station goes out on the transmitter's frequency: " + airing.frequency());
            ModuleRadio.stateOf(lower, 0).setFrequency(Frequency.ofHundredths(9500));
            check(helper, Transmitter.onAir(helper.getLevel(), studio.station()).frequency()
                    .equals(Frequency.ofHundredths(9500)), "and follows the transmitter when it's retuned");
            check(helper, Frequency.ofHundredths(9500).equals(Transmitter.sendingOn(helper.getLevel(),
                    studio.transmitter())), "which is what the station screen shows");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aReceiversSignalCanBeShapedBeforeItIsResent(GameTestHelper helper) {
        tower(helper, NEAR_FOOT);
        tower(helper, FAR_FOOT);
        Checks.mainframe(helper, CABINET);
        RackBlockEntity lower = rack(helper, LOWER), upper = rack(helper, UPPER), top = rack(helper, TOP);
        lower.insert(0, new ItemStack(ModItems.RECEIVER.get()));
        lower.insert(2, new ItemStack(ModItems.ANTENNA_CONTROLLER.get()));
        upper.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        upper.insert(2, new ItemStack(ModItems.ANTENNA_CONTROLLER.get()));
        top.insert(0, new ItemStack(ModItems.ROBOT_VOICE.get()));
        helper.runAfterDelay(10, () -> {
            ModuleRadio.stateOf(lower, 0).setFrequency(HEAR);
            ModuleRadio.stateOf(upper, 0).setFrequency(SEND);
            ModuleBehaviour receiver = Receiver.behaviour(), transmitter = Transmitter.behaviour();
            ModuleBehaviour controller = AntennaController.behaviour();
            ModuleBehaviour robot = dev.openchannel.rack.modules.RobotVoice.behaviour();
            cable(helper, port(helper, LOWER, 2, controller, "Antenna"), new Cabling.Base(helper.absolutePos(NEAR_FOOT)),
                    "listening controller to the near tower");
            cable(helper, port(helper, LOWER, 2, controller, "RF"), port(helper, LOWER, 0, receiver, "RF"),
                    "listening controller to the receiver");
            cable(helper, port(helper, LOWER, 0, receiver, "Audio"), port(helper, TOP, 0, robot, "A"),
                    "receiver into the robot voice");
            cable(helper, port(helper, TOP, 0, robot, "B"), port(helper, UPPER, 0, transmitter, "Audio"),
                    "robot voice into the transmitter");
            cable(helper, port(helper, UPPER, 0, transmitter, "RF"), port(helper, UPPER, 2, controller, "RF"),
                    "transmitter to the sending controller");
            cable(helper, port(helper, UPPER, 2, controller, "Antenna"), new Cabling.Base(helper.absolutePos(FAR_FOOT)),
                    "sending controller to the far tower");
            List<SiteCircuits.Translator> translators = translatorsHere(helper);
            check(helper, translators.size() == 1, "the chain still rebroadcasts: " + translators);
            SiteCircuits.Translator found = translators.getFirst();
            check(helper, found.transmitter().equals(new ModuleNode.Id(helper.absolutePos(UPPER), 0))
                    && found.sends().equals(SEND), "through the transmitter after the robot voice");
            check(helper, found.audio().stream().anyMatch(step -> step.item().equals(OpenChannel.id("robot_voice"))),
                    "and what goes out has been through the robot voice: " + found.audio());
            check(helper, Cabling.unplug(helper.getLevel(), port(helper, TOP, 0, robot, "B")) == 1,
                    "unplugging the robot voice from the transmitter");
            check(helper, translatorsHere(helper).isEmpty(),
                    "breaks the rebroadcast");
            helper.succeed();
        });
    }
}

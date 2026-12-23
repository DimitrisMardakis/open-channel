package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaBaseBlockEntity;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.MainframeBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.rack.Cabling;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.SiteCircuits;
import dev.openchannel.rack.modules.LandlineRack;
import dev.openchannel.rack.modules.Diplexer;
import dev.openchannel.rack.modules.ModuleRadio;
import dev.openchannel.rack.modules.Receiver;
import dev.openchannel.rack.modules.Transmitter;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaRole;
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.PathLosses;
import dev.openchannel.signal.Relay;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.station.Station;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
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
    static final Frequency HEAR = Frequency.ofHundredths(9835);
    static final Frequency SEND = Frequency.ofHundredths(10110);
    static final SignalModel MODEL = SignalModel.forRange(256, 12);
    static final BlockPos NEAR_FOOT = new BlockPos(0, 1, 0);
    static final BlockPos CABINET = new BlockPos(1, 1, 0);
    static final BlockPos LOWER = new BlockPos(1, 2, 0);
    static final BlockPos UPPER = new BlockPos(1, 3, 0);
    static final BlockPos TOP = new BlockPos(1, 4, 0);
    static final BlockPos FAR_FOOT = new BlockPos(4, 1, 3);
    static final BlockPos NEAR_LINE = new BlockPos(0, 1, 1);
    static final BlockPos FAR_LINE = new BlockPos(1, 1, 2);

    private RebroadcastTests() {}

    private static BlockState lattice() {
        return ModBlocks.TEST_LATTICE.get().defaultBlockState().setValue(TestLatticeBlock.CABLE, LatticeCable.HARDLINE);
    }

    static void tower(GameTestHelper helper, BlockPos foot) {
        helper.setBlock(foot, ModBlocks.ANTENNA_BASE.get());
        for (int i = 1; i <= 4; i++) helper.setBlock(foot.above(i), lattice());
        helper.setBlock(foot.above(5), ModBlocks.FM_DIPOLE.get());
    }

    static RackBlockEntity rack(GameTestHelper helper, BlockPos at) {
        helper.setBlock(at, ModBlocks.EQUIPMENT_RACK.get());
        return (RackBlockEntity) helper.getBlockEntity(at);
    }

    private static int portIndex(ModuleBehaviour behaviour, String name) {
        for (int i = 0; i < behaviour.ports().size(); i++) {
            if (behaviour.ports().get(i).name().equals(name)) return i;
        }
        throw new IllegalArgumentException(name);
    }

    static Cabling.ModulePort port(GameTestHelper helper, BlockPos rack, int bay, ModuleBehaviour behaviour,
                                           String name) {
        return new Cabling.ModulePort(new ModuleNode.Id(helper.absolutePos(rack), bay), portIndex(behaviour, name));
    }

    static void nearLine(GameTestHelper helper) {
        helper.setBlock(new BlockPos(1, 1, 1), ModBlocks.EQUIPMENT_RACK.get());
        Checks.landlineRack(helper, NEAR_LINE);
    }

    static void farLine(GameTestHelper helper) {
        for (int x = 2; x <= 4; x++) helper.setBlock(new BlockPos(x, 1, 2), ModBlocks.HARDLINE_LANDLINE.get());
        Checks.landlineRack(helper, FAR_LINE);
    }

    static void cable(GameTestHelper helper, Cabling.Plug a, Cabling.Plug b, String what) {
        Cabling.Result result = Cabling.connect(helper.getLevel(), a, b);
        check(helper, result == Cabling.Result.DONE, what + ": " + result);
    }

    static AntennaRole roleOf(GameTestHelper helper, BlockPos foot) {
        UUID id = dev.openchannel.radio.AntennaStore.of(helper.getLevel()).idAt(helper.absolutePos(foot));
        return dev.openchannel.radio.AntennaStore.of(helper.getLevel()).antennas(helper.getLevel()).stream()
                .filter(antenna -> antenna.id().equals(id)).findFirst().orElseThrow().role();
    }

    static boolean repeats(GameTestHelper helper) {
        UUID site = MainframeBlock.siteIdAt(helper.getLevel().dimension(), helper.absolutePos(CABINET));
        List<Antenna> ours = dev.openchannel.radio.AntennaStore.of(helper.getLevel()).antennas(helper.getLevel()).stream()
                .filter(antenna -> antenna.cabled() != null && antenna.cabled().siteId().equals(site)).toList();
        Relay relay = new Relay(ours, helper.getLevel().dimension(), MODEL, PathLosses.NONE, Relay.Settings.DEFAULTS)
                .withCircuits(RackModuleStore.of(helper.getLevel()).circuits());
        UUID talker = UUID.randomUUID(), listener = UUID.randomUUID();
        Vec3 near = Vec3.atCenterOf(helper.absolutePos(NEAR_FOOT)).add(-10, 0, 0);
        List<RadioNetwork.RadioDevice> radios = List.of(
                new RadioNetwork.RadioDevice(UUID.randomUUID(), talker, helper.getLevel().dimension(), near, HEAR,
                        true, true),
                new RadioNetwork.RadioDevice(UUID.randomUUID(), listener, helper.getLevel().dimension(),
                        near.add(0, 0, 10), SEND, true, true));
        return RadioNetwork.Snapshot.of(radios, List.of(), MODEL)
                .withRelays(Map.of(helper.getLevel().dimension(), relay)).linksOf(talker).stream()
                .anyMatch(link -> listener.equals(link.receiver().holder()));
    }

    static List<SiteCircuits.Translator> translatorsHere(GameTestHelper helper) {
        UUID site = MainframeBlock.siteIdAt(helper.getLevel().dimension(), helper.absolutePos(CABINET));
        return RackModuleStore.of(helper.getLevel()).circuits().translators().stream()
                .filter(translator -> translator.site().equals(site)).toList();
    }

    private static boolean sentToPlayers(GameTestHelper helper, BlockPos at, Runnable change) {
        try {
            BlockPos pos = helper.absolutePos(at);
            var find = net.minecraft.server.level.ChunkMap.class
                    .getDeclaredMethod("getVisibleChunkIfPresent", long.class);
            find.setAccessible(true);
            var holder = (net.minecraft.server.level.ChunkHolder) find.invoke(
                    helper.getLevel().getChunkSource().chunkMap, net.minecraft.world.level.ChunkPos.asLong(pos));
            holder.broadcastChanges(helper.getLevel().getChunkAt(pos));
            var waiting = net.minecraft.server.level.ChunkHolder.class.getDeclaredField("hasChangedSections");
            waiting.setAccessible(true);
            boolean before = waiting.getBoolean(holder);
            change.run();
            return !before && waiting.getBoolean(holder);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aPlayerSeesTheFrequencyTheyJustSet(GameTestHelper helper) {
        RackBlockEntity rack = rack(helper, LOWER);
        rack.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        rack.insert(2, new ItemStack(ModItems.RECEIVER.get()));
        helper.runAfterDelay(5, () -> {
            for (int bay : new int[]{0, 2}) {
                var radio = ModuleRadio.stateOf(rack, bay);
                check(helper, sentToPlayers(helper, LOWER, () -> radio.setFrequency(HEAR)),
                        "a new frequency is sent to players, bay " + bay);
                check(helper, sentToPlayers(helper, LOWER, () -> radio.setPresets(radio.presets().with(0, HEAR))),
                        "and so is a new preset");
                check(helper, sentToPlayers(helper, LOWER, () -> radio.setOn(false)), "and the power switch");
                RackBlockEntity seen = new RackBlockEntity(rack.getBlockPos(), rack.getBlockState());
                seen.loadCustomOnly(rack.getUpdateTag(helper.getLevel().registryAccess()),
                        helper.getLevel().registryAccess());
                var shown = ModuleRadio.stateOf(seen.moduleAt(bay));
                check(helper, shown.storedFrequency().equals(HEAR) && !shown.isOn()
                        && shown.presets().get(0).filter(HEAR::equals).isPresent(), "and it arrives whole");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aReceiverHearsOneTowerAndATransmitterResendsItFromAnother(GameTestHelper helper) {
        tower(helper, NEAR_FOOT);
        tower(helper, FAR_FOOT);
        Checks.mainframe(helper, CABINET);
        nearLine(helper);
        farLine(helper);
        BlockPos studioAt = new BlockPos(2, 1, 0);
        helper.setBlock(studioAt, ModBlocks.STATION.get());
        RackBlockEntity lower = rack(helper, LOWER), upper = rack(helper, UPPER);
        lower.insert(0, new ItemStack(ModItems.RECEIVER.get()));
        upper.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        helper.runAfterDelay(10, () -> {
            ModuleRadio.stateOf(lower, 0).setFrequency(HEAR);
            ModuleRadio.stateOf(upper, 0).setFrequency(SEND);
            ModuleBehaviour receiver = Receiver.behaviour(), transmitter = Transmitter.behaviour();
            ModuleBehaviour landlineRack = LandlineRack.behaviour();
            check(helper, roleOf(helper, NEAR_FOOT) == AntennaRole.NOTHING
                    && roleOf(helper, FAR_FOOT) == AntennaRole.NOTHING, "with nothing cabled the towers do nothing");
            check(helper, Cabling.connect(helper.getLevel(), port(helper, LOWER, 0, receiver, "Audio"),
                    new Cabling.Base(helper.absolutePos(NEAR_FOOT))) == Cabling.Result.COAX_ONLY,
                    "a receiver doesn't cable to a tower");
            check(helper, Cabling.connect(helper.getLevel(), port(helper, LOWER, 0, receiver, "RF"),
                    port(helper, FAR_LINE, 0, landlineRack, "Coax")) == Cabling.Result.COAX_ONLY,
                    "and listens to a landline rack's RF jack, not its antenna jack");
            cable(helper, port(helper, NEAR_LINE, 0, landlineRack, "RF"), port(helper, LOWER, 0, receiver, "RF"),
                    "listening landline rack to the receiver");
            cable(helper, port(helper, LOWER, 0, receiver, "Audio"), port(helper, UPPER, 0, transmitter, "Audio"),
                    "receiver into the transmitter");
            cable(helper, port(helper, UPPER, 0, transmitter, "RF"), port(helper, FAR_LINE, 0, landlineRack, "RF"),
                    "transmitter to the sending landline rack");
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
            check(helper, roleOf(helper, NEAR_FOOT) == AntennaRole.RECEIVES
                    && roleOf(helper, FAR_FOOT) == AntennaRole.TRANSMITS, "so one receives and the other transmits");
            check(helper, repeats(helper), "and a voice on one frequency is repeated on the other");
            UUID site = MainframeBlock.siteIdAt(helper.getLevel().dimension(), helper.absolutePos(CABINET));
            check(helper, site.equals(found.site()), "on the mainframe's site");
            Cabling.ModulePort rxAudio = port(helper, LOWER, 0, receiver, "Audio");
            check(helper, Cabling.unplug(helper.getLevel(), rxAudio) == 1, "unplugging the audio cable");
            check(helper, translatorsHere(helper).isEmpty(), "ends the rebroadcast");
            check(helper, roleOf(helper, NEAR_FOOT) == AntennaRole.RECEIVES && !repeats(helper),
                    "the receiver still listens, but sends nothing on by itself");
            cable(helper, port(helper, UPPER, 0, transmitter, "Audio"), rxAudio, "cabled again, transmitter end first");
            check(helper, translatorsHere(helper).size() == 1,
                    "and the audio jacks work whichever end went in first");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void aVoiceHeardOnOneFrequencyIsResentOnAnother(GameTestHelper helper) {
        UUID siteA = UUID.randomUUID(), siteB = UUID.randomUUID();
        Antenna near = Checks.fmMast(UUID.randomUUID(), Level.OVERWORLD, new Vec3(0, 64, 0), 32, Set.of(HEAR, SEND),
                true, Feeder.HARDLINE).cabledTo(siteA, Feeder.HARDLINE, 4);
        Antenna far = Checks.fmMast(UUID.randomUUID(), Level.OVERWORLD, new Vec3(6000, 64, 0), 32, Set.of(HEAR, SEND),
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

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aDiplexerTakesItsBandsFromItsTransmitterAndReceiver(GameTestHelper helper) {
        tower(helper, NEAR_FOOT);
        Checks.mainframe(helper, CABINET);
        RackBlockEntity lower = rack(helper, LOWER), upper = rack(helper, UPPER), top = rack(helper, TOP);
        lower.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        lower.insert(2, new ItemStack(ModItems.RECEIVER.get()));
        upper.insert(0, new ItemStack(ModItems.DIPLEXER.get()));
        top.insert(0, new ItemStack(ModItems.WIDE_MATCH.get()));
        nearLine(helper);
        helper.runAfterDelay(10, () -> {
            Frequency hear = Frequency.ofHundredths(100);
            ModuleRadio.stateOf(lower, 0).setFrequency(SEND);
            ModuleRadio.stateOf(lower, 2).setFrequency(hear);
            ModuleBehaviour diplexer = Diplexer.behaviour(), landlineRack = LandlineRack.behaviour();
            ModuleBehaviour transmitter = Transmitter.behaviour(), receiver = Receiver.behaviour();
            Cabling.Base base = new Cabling.Base(helper.absolutePos(NEAR_FOOT));
            check(helper, Cabling.connect(helper.getLevel(), port(helper, UPPER, 0, diplexer, "A"),
                    port(helper, NEAR_LINE, 0, landlineRack, "RF")) == Cabling.Result.DIPLEXER_SIDES,
                    "a diplexer's branch doesn't go to the landline rack");
            check(helper, Cabling.connect(helper.getLevel(), port(helper, UPPER, 0, diplexer, "Common"),
                    port(helper, LOWER, 2, receiver, "RF")) == Cabling.Result.RECEIVER_SIDES,
                    "the Common jack doesn't feed a receiver");
            check(helper, Cabling.connect(helper.getLevel(), port(helper, UPPER, 0, diplexer, "Common"), base)
                    == Cabling.Result.COAX_ONLY, "nor straight to the tower");
            cable(helper, port(helper, LOWER, 0, transmitter, "RF"), port(helper, UPPER, 0, diplexer, "A"),
                    "transmitter into branch A");
            cable(helper, port(helper, UPPER, 0, diplexer, "B"), port(helper, LOWER, 2, receiver, "RF"),
                    "branch B to the receiver");
            ModuleBehaviour tuner = dev.openchannel.rack.modules.AntennaTunerModule.behaviour();
            cable(helper, port(helper, TOP, 0, tuner, "Antenna"), port(helper, NEAR_LINE, 0, landlineRack, "RF"),
                    "tuner to the landline rack");
            cable(helper, port(helper, UPPER, 0, diplexer, "Common"), port(helper, TOP, 0, tuner, "Line"),
                    "diplexer to the tuner, one cable both ways");

            RackModuleStore store = RackModuleStore.of(helper.getLevel());
            RackModuleStore.Feed feed = store.feedOf(helper.absolutePos(NEAR_FOOT));
            check(helper, feed != null && feed.diplexed() && feed.bands().equals(List.of(hear, SEND)),
                    "the tower is diplexed on the receiver's and transmitter's frequencies: " + feed);
            AntennaBaseBlockEntity antenna = (AntennaBaseBlockEntity) helper.getBlockEntity(NEAR_FOOT);
            check(helper, antenna.diplexed() && antenna.match() == dev.openchannel.signal.AntennaMatch.WIDE,
                    "and the base knows it, and that it is tuned");
            check(helper, dev.openchannel.radio.AntennaStore.of(helper.getLevel())
                    .bandsAt(helper.absolutePos(NEAR_FOOT)).equals(List.of(hear, SEND)), "and so does the network");
            ModuleNode.Id tx = new ModuleNode.Id(helper.absolutePos(LOWER), 0);
            Transmitter.Route route = store.routeOf(tx);
            check(helper, route.status() == Transmitter.Status.ON_AIR
                    && helper.absolutePos(NEAR_FOOT).equals(route.base()),
                    "the transmitter reaches the tower through the diplexer");
            UUID site = MainframeBlock.siteIdAt(helper.getLevel().dimension(), helper.absolutePos(CABINET));
            check(helper, helper.absolutePos(NEAR_FOOT).equals(
                    store.listeningBase(site, new ModuleNode.Id(helper.absolutePos(LOWER), 2))),
                    "and the receiver listens to it through the diplexer");
            check(helper, roleOf(helper, NEAR_FOOT) == AntennaRole.BOTH, "so one tower does both");
            ModuleRadio.stateOf(lower, 0).setOn(false);
            check(helper, roleOf(helper, NEAR_FOOT) == AntennaRole.RECEIVES, "with the transmitter off it only receives");
            ModuleRadio.stateOf(lower, 2).setOn(false);
            check(helper, roleOf(helper, NEAR_FOOT) == AntennaRole.NOTHING, "and with both off it does nothing");
            ModuleRadio.stateOf(lower, 0).setOn(true);
            check(helper, roleOf(helper, NEAR_FOOT) == AntennaRole.TRANSMITS, "with only the transmitter on it transmits");
            ModuleRadio.stateOf(lower, 2).setOn(true);
            ModuleRadio.stateOf(lower, 2).setFrequency(Frequency.ofHundredths(120));
            check(helper, store.feedOf(helper.absolutePos(NEAR_FOOT)).bands()
                    .equals(List.of(Frequency.ofHundredths(120), SEND)), "retuning the receiver moves its band");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void eachDiplexerBranchTakesItsOwnTuner(GameTestHelper helper) {
        tower(helper, NEAR_FOOT);
        Checks.mainframe(helper, CABINET);
        RackBlockEntity lower = rack(helper, LOWER), upper = rack(helper, UPPER), top = rack(helper, TOP);
        BlockPos spareAt = TOP.above();
        RackBlockEntity spare = rack(helper, spareAt);
        lower.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        lower.insert(2, new ItemStack(ModItems.RECEIVER.get()));
        upper.insert(0, new ItemStack(ModItems.DIPLEXER.get()));
        top.insert(0, new ItemStack(ModItems.HIGH_Q_MATCH.get()));
        top.insert(2, new ItemStack(ModItems.AUTO_TUNE_MOTOR.get()));
        spare.insert(0, new ItemStack(ModItems.DIPLEXER.get()));
        nearLine(helper);
        helper.runAfterDelay(10, () -> {
            Frequency low = Frequency.ofHundredths(60), high = Frequency.ofHundredths(150);
            ModuleRadio.stateOf(lower, 0).setFrequency(low);
            ModuleRadio.stateOf(lower, 2).setFrequency(high);
            ModuleBehaviour diplexer = Diplexer.behaviour();
            ModuleBehaviour tuner = dev.openchannel.rack.modules.AntennaTunerModule.behaviour();
            cable(helper, port(helper, UPPER, 0, diplexer, "Common"),
                    port(helper, NEAR_LINE, 0, LandlineRack.behaviour(), "RF"), "diplexer to the landline rack");
            cable(helper, port(helper, TOP, 0, tuner, "Antenna"), port(helper, UPPER, 0, diplexer, "A"),
                    "a tuner into branch A");
            cable(helper, port(helper, UPPER, 0, diplexer, "B"), port(helper, TOP, 2, tuner, "Antenna"),
                    "and one into branch B");
            check(helper, Cabling.connect(helper.getLevel(), port(helper, TOP, 0, tuner, "Line"),
                    port(helper, spareAt, 0, diplexer, "Common")) == Cabling.Result.TWO_DIPLEXERS,
                    "a second diplexer doesn't go behind a branch tuner");
            cable(helper, port(helper, LOWER, 0, Transmitter.behaviour(), "RF"), port(helper, TOP, 0, tuner, "Line"),
                    "the transmitter into its tuner");
            cable(helper, port(helper, TOP, 2, tuner, "Line"), port(helper, LOWER, 2, Receiver.behaviour(), "RF"),
                    "and the receiver into the other");

            BlockPos foot = helper.absolutePos(NEAR_FOOT);
            RackModuleStore store = RackModuleStore.of(helper.getLevel());
            var antennas = dev.openchannel.radio.AntennaStore.of(helper.getLevel());
            Checks.tune(helper, TOP, 0);
            var expected = List.of(
                    new dev.openchannel.signal.Antenna.Branch(dev.openchannel.signal.AntennaMatch.HIGH_Q, low, 0, Set.of(low)),
                    new dev.openchannel.signal.Antenna.Branch(dev.openchannel.signal.AntennaMatch.AUTO, high));
            check(helper, antennas.branchesAt(foot).equals(expected),
                    "each branch is tuned to its own radio: " + antennas.branchesAt(foot));
            check(helper, antennas.bandsAt(foot).equals(List.of(low, high)), "and the tower carries both");
            check(helper, store.routeOf(new ModuleNode.Id(helper.absolutePos(LOWER), 0)).status()
                    == Transmitter.Status.ON_AIR, "the transmitter is on air through tuner and diplexer");
            check(helper, roleOf(helper, NEAR_FOOT) == AntennaRole.BOTH, "and the receiver listens the same way");
            var registries = helper.getLevel().registryAccess();
            var loaded = dev.openchannel.radio.AntennaStore.load(
                    antennas.save(new net.minecraft.nbt.CompoundTag(), registries), registries);
            check(helper, loaded.branchesAt(foot).equals(expected), "the branches survive a save");
            Frequency moved = Frequency.ofHundredths(70);
            ModuleRadio.stateOf(lower, 0).setFrequency(moved);
            check(helper, low.equals(antennas.branchesAt(foot).getFirst().tuned())
                    && antennas.bandsAt(foot).equals(List.of(moved, high)), "a match stays where it was tuned");
            Checks.tune(helper, TOP, 0);
            check(helper, moved.equals(antennas.branchesAt(foot).getFirst().tuned())
                    && high.equals(antennas.branchesAt(foot).getLast().tuned()), "retuning one leaves the other alone");
            check(helper, Cabling.unplug(helper.getLevel(), port(helper, TOP, 0, tuner, "Antenna")) == 1
                    && Cabling.unplug(helper.getLevel(), port(helper, TOP, 2, tuner, "Antenna")) == 1
                    && antennas.branchesAt(foot).isEmpty(), "unplugging both tuners leaves no match behind");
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
        nearLine(helper);
        helper.runAfterDelay(10, () -> {
            var studio = (dev.openchannel.station.StationBlockEntity) helper.getBlockEntity(studioAt);
            studio.apply("Jazz", HEAR, "jazz.mp3", true);
            check(helper, Transmitter.sendingOn(helper.getLevel(), studio.transmitter()) == null,
                    "with no transmitter the station has no frequency to send on");
            ModuleRadio.stateOf(lower, 0).setFrequency(SEND);
            cable(helper, new Cabling.Station(helper.absolutePos(studioAt)),
                    port(helper, LOWER, 0, Transmitter.behaviour(), "Audio"), "station into the transmitter");
            check(helper, Transmitter.airings(helper.getLevel(), studio.station()).isEmpty(), "off air without a tower");
            cable(helper, port(helper, LOWER, 0, Transmitter.behaviour(), "RF"),
                    port(helper, NEAR_LINE, 0, LandlineRack.behaviour(), "RF"), "and up the tower");
            Station airing = Transmitter.airings(helper.getLevel(), studio.station()).getFirst().station();
            check(helper, airing.frequency().equals(SEND),
                    "the station goes out on the transmitter's frequency: " + airing.frequency());
            ModuleRadio.stateOf(lower, 0).setFrequency(Frequency.ofHundredths(9500));
            check(helper, Transmitter.airings(helper.getLevel(), studio.station()).getFirst().station().frequency()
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
        nearLine(helper);
        farLine(helper);
        RackBlockEntity lower = rack(helper, LOWER), upper = rack(helper, UPPER), top = rack(helper, TOP);
        lower.insert(0, new ItemStack(ModItems.RECEIVER.get()));
        upper.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        top.insert(0, new ItemStack(ModItems.ROBOT_VOICE.get()));
        helper.runAfterDelay(10, () -> {
            ModuleRadio.stateOf(lower, 0).setFrequency(HEAR);
            ModuleRadio.stateOf(upper, 0).setFrequency(SEND);
            ModuleBehaviour receiver = Receiver.behaviour(), transmitter = Transmitter.behaviour();
            ModuleBehaviour landlineRack = LandlineRack.behaviour();
            ModuleBehaviour robot = dev.openchannel.rack.modules.RobotVoice.behaviour();
            cable(helper, port(helper, NEAR_LINE, 0, landlineRack, "RF"), port(helper, LOWER, 0, receiver, "RF"),
                    "listening landline rack to the receiver");
            cable(helper, port(helper, LOWER, 0, receiver, "Audio"), port(helper, TOP, 0, robot, "A"),
                    "receiver into the robot voice");
            cable(helper, port(helper, TOP, 0, robot, "B"), port(helper, UPPER, 0, transmitter, "Audio"),
                    "robot voice into the transmitter");
            cable(helper, port(helper, UPPER, 0, transmitter, "RF"), port(helper, FAR_LINE, 0, landlineRack, "RF"),
                    "transmitter to the sending landline rack");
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

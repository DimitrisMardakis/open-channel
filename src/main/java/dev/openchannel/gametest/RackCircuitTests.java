package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.MainframeBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.ModuleConfig;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.RackSignal;
import dev.openchannel.rack.modules.RobotVoice;
import dev.openchannel.rack.ModuleChain;
import dev.openchannel.rack.circuit.AudioStep;
import dev.openchannel.rack.circuit.BayOrderWiring;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.SiteCircuit;
import dev.openchannel.rack.circuit.SiteCircuits;
import dev.openchannel.rack.circuit.SiteWiring;
import dev.openchannel.rack.circuit.Wire;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.Modulation;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.PathLosses;
import dev.openchannel.signal.Relay;
import dev.openchannel.signal.SignalModel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RackCircuitTests {
    private static final Frequency F = Frequency.ofHundredths(9835);
    private static final SignalModel MODEL = SignalModel.forRange(256, 12);
    private static final RackSignal SIGNAL = RackSignal.of(F, Modulation.FM, 6.0);

    private static ModuleNode node(int bay, ModuleBehaviour behaviour) {
        return new ModuleNode(new ModuleNode.Id(BlockPos.ZERO, bay), OpenChannel.id("test_module"), behaviour,
                new ModuleConfig(behaviour.defaults()));
    }

    private static SiteCircuit bayOrder(UUID site, ModuleNode... nodes) {
        return SiteCircuit.build(BayOrderWiring.INSTANCE, new SiteWiring.Layout(site, List.of(nodes), new CompoundTag()));
    }

    private static ModuleBehaviour oneWayGain(double db) {
        return ModuleBehaviour.builder()
                .input("in", 3f, 1.5f)
                .output("out", 13f, 1.5f)
                .signal((in, config) -> in.plusDb(db))
                .build();
    }

    private static ModuleBehaviour gain(double db) {
        return ModuleBehaviour.builder().signal((in, config) -> in.plusDb(db)).build();
    }

    private static final ModuleBehaviour BLOCK_EVERYTHING = ModuleBehaviour.builder().signal((in, config) -> null).build();

    private static boolean near(double a, double b, double within) {
        return Math.abs(a - b) <= within;
    }

    @GameTest(template = "empty")
    public static void marginAndQualityTurnBackIntoEachOther(GameTestHelper helper) {
        SignalModel physical = SignalModel.physical(-46.5, 12, 40, BandPlan.DEFAULT,
                new SignalModel.Receiver(30, 6, -110));
        Frequency fm = Frequency.ofHundredths(9835), am = Frequency.ofHundredths(12000);
        for (float q = 0.05f; q < 1f; q += 0.1f) {
            for (SignalModel model : List.of(MODEL, physical)) {
                for (Frequency f : List.of(fm, am)) {
                    float back = model.quality(model.marginDbOf(q, f), f);
                    check(helper, near(back, q, 1e-4), "quality " + q + " came back as " + back + " on " + f);
                }
            }
        }
        check(helper, MODEL.marginDbOf(1f, F) == MODEL.clearMarginDb(), "a full signal reads as just clear");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aSiteOfPlainModulesPassesEverythingUntouched(GameTestHelper helper) {
        SiteCircuit plain = bayOrder(UUID.randomUUID(), node(0, ModuleBehaviour.NONE), node(1, ModuleBehaviour.NONE));
        check(helper, !plain.changesSignals(), "plain modules change nothing");
        check(helper, plain.applyTo(0.37f, F, MODEL) == 0.37f, "the relay sees the same quality");
        SiteCircuit.Pass pass = plain.run(SIGNAL);
        check(helper, pass != null && pass.signal().equals(SIGNAL) && pass.path().size() == 2,
                "the signal goes through both modules unchanged");
        check(helper, bayOrder(UUID.randomUUID()).applyTo(0.5f, F, MODEL) == 0.5f, "an empty site passes too");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void bayOrderRunsModulesTopToBottom(GameTestHelper helper) {
        ModuleBehaviour gate = ModuleBehaviour.builder().signal((in, config) -> in.marginDb() > 8 ? in : null).build();
        SiteCircuit ampThenGate = bayOrder(UUID.randomUUID(), node(0, gain(3)), node(1, gate));
        SiteCircuit gateThenAmp = bayOrder(UUID.randomUUID(), node(1, gate), node(2, gain(3)));
        SiteCircuit.Pass through = ampThenGate.run(SIGNAL);
        check(helper, through != null && through.signal().marginDb() == 9.0, "amplified past the gate: " + through);
        check(helper, gateThenAmp.run(SIGNAL) == null, "blocked before the amplifier");
        check(helper, ampThenGate.applyTo(0.5f, F, MODEL) > 0.5f, "the relay sees the gain");
        check(helper, gateThenAmp.applyTo(0.5f, F, MODEL) == 0f, "and the block");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aDifferentWiringCanSplitTheSignalAndKeepTheBestPath(GameTestHelper helper) {
        ModuleBehaviour splitter = ModuleBehaviour.builder().ports(1, 2).routing((port, in, config, out) -> {
            out.emit(0, in);
            out.emit(1, in);
        }).build();
        ModuleNode split = node(0, splitter), weak = node(1, gain(-3)), strong = node(2, gain(5));
        SiteWiring cables = layout -> List.of(
                Wire.of(Wire.End.SITE, Wire.End.of(split.id(), 0)),
                Wire.of(Wire.End.of(split.id(), 0), Wire.End.of(weak.id(), 0)),
                Wire.of(Wire.End.of(split.id(), 1), Wire.End.of(strong.id(), 0)),
                Wire.of(Wire.End.of(weak.id(), 0), Wire.End.SITE),
                Wire.of(Wire.End.of(strong.id(), 0), Wire.End.SITE));
        SiteCircuit circuit = SiteCircuit.build(cables,
                new SiteWiring.Layout(UUID.randomUUID(), List.of(split, weak, strong), new CompoundTag()));
        SiteCircuit.Pass pass = circuit.run(SIGNAL);
        check(helper, pass != null && pass.signal().marginDb() == 11.0, "the stronger branch wins: " + pass);
        check(helper, pass.path().equals(List.of(split, strong)), "and its path skips the weak branch");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aLoopInTheWiringStillFinishes(GameTestHelper helper) {
        ModuleNode amp = node(0, gain(1));
        SiteWiring looped = layout -> List.of(
                Wire.of(Wire.End.SITE, Wire.End.of(amp.id(), 0)),
                Wire.of(Wire.End.of(amp.id(), 0), Wire.End.of(amp.id(), 0)),
                Wire.of(Wire.End.of(amp.id(), 0), Wire.End.SITE));
        SiteCircuit circuit = SiteCircuit.build(looped,
                new SiteWiring.Layout(UUID.randomUUID(), List.of(amp), new CompoundTag()));
        SiteCircuit.Pass pass = circuit.run(SIGNAL);
        check(helper, pass != null && pass.signal().marginDb() > SIGNAL.marginDb(), "comes out, if amplified a few times");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aSiteWithNothingWiredToItsOutputCarriesNothing(GameTestHelper helper) {
        SiteCircuit open = SiteCircuit.build(layout -> List.of(),
                new SiteWiring.Layout(UUID.randomUUID(), List.of(node(0, ModuleBehaviour.NONE)), new CompoundTag()));
        check(helper, open.changesSignals(), "an unwired site is not a straight path");
        check(helper, open.applyTo(0.8f, F, MODEL) == 0f, "nothing gets through it");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aSiteKeepsShapingSignalsWithNoRackBlocksLoaded(GameTestHelper helper) {
        UUID site = UUID.randomUUID();
        Antenna mast = Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, new Vec3(0, 64, 0), 32, Set.of(F), true,
                Feeder.HARDLINE).cabledTo(site, Feeder.HARDLINE, 8);
        Relay bare = new Relay(List.of(mast), Level.OVERWORLD, MODEL, PathLosses.NONE, Relay.Settings.DEFAULTS);
        Vec3 transmitter = null;
        float plain = 0f;
        for (int x = 64; x <= 8192; x *= 2) {
            float q = bare.reachFrom(List.of(new Vec3(x, 64, 0)), F)[0];
            if (q > 0.1f && q < 0.9f) {
                transmitter = new Vec3(x, 64, 0);
                plain = q;
                break;
            }
        }
        check(helper, transmitter != null, "found a distance where the mast hears a part-strength signal");

        Relay amplified = bare.withCircuits(new SiteCircuits(Map.of(site, bayOrder(site, node(0, gain(3))))));
        Relay blocked = bare.withCircuits(new SiteCircuits(Map.of(site, bayOrder(site, node(0, BLOCK_EVERYTHING)))));
        Relay elsewhere = bare.withCircuits(new SiteCircuits(Map.of(UUID.randomUUID(),
                bayOrder(site, node(0, BLOCK_EVERYTHING)))));
        float up = amplified.reachFrom(List.of(transmitter), F)[0];
        check(helper, up > plain, "the site's amplifier lifts " + plain + " to " + up);
        check(helper, blocked.reachFrom(List.of(transmitter), F)[0] == 0f, "the site's block stops it");
        check(helper, elsewhere.reachFrom(List.of(transmitter), F)[0] == plain, "another site's modules do nothing here");

        Relay.Reach reach = amplified.reachWithPath(List.of(transmitter), F, antenna -> 0.0);
        Relay.Arrival arrival = amplified.bestArrival(reach, new Vec3(0, 64, 40), antenna -> 0.0, F);
        check(helper, arrival.sites().equals(List.of(site)), "the route records the site: " + arrival.sites());
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void pitchAndAudioFollowTheSitesARouteTakes(GameTestHelper helper) {
        UUID site = UUID.randomUUID();
        ModuleBehaviour lower = ModuleBehaviour.builder()
                .signal((in, config) -> in.withPitch(in.pitch() * 0.9f))
                .audio((pcm, config, state) -> {})
                .defaults(tag -> tag.putInt("taps", 3))
                .build();
        SiteCircuits circuits = new SiteCircuits(Map.of(site, bayOrder(site, node(0, ModuleBehaviour.NONE), node(1, lower))));
        SiteCircuits.Effect effect = circuits.through(List.of(site), F, MODEL);
        check(helper, near(effect.pitch(), 0.9, 1e-6), "pitch lowered: " + effect.pitch());
        check(helper, effect.audio().size() == 1 && effect.audio().getFirst().config().getInt("taps") == 3,
                "only the module with audio is sent, with its settings: " + effect.audio());
        check(helper, circuits.through(List.of(UUID.randomUUID()), F, MODEL) == SiteCircuits.Effect.NONE,
                "an unknown site adds nothing");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aRackBesideAMainframeSavesItsModulesUnderThatSite(GameTestHelper helper) {
        BlockPos rackAt = new BlockPos(1, 2, 1), mainframeAt = new BlockPos(1, 2, 2);
        helper.setBlock(mainframeAt, ModBlocks.MAINFRAME.get());
        helper.setBlock(rackAt, ModBlocks.EQUIPMENT_RACK.get());
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(rackAt);
        RackModuleStore store = RackModuleStore.of(helper.getLevel());
        long before = store.revision();
        rack.insert(0, new ItemStack(ModItems.QUARTER_MODULE.get()));
        rack.insert(2, new ItemStack(ModItems.HALF_MODULE.get()));

        BlockPos absolute = helper.absolutePos(rackAt);
        UUID site = MainframeBlock.siteIdAt(helper.getLevel().dimension(), helper.absolutePos(mainframeAt));
        check(helper, store.revision() > before, "the store noticed");
        check(helper, site.equals(store.siteOf(absolute)), "the rack is saved under its mainframe's site");
        SiteCircuit circuit = store.circuits().get(site);
        check(helper, circuit != null && circuit.nodes().size() == 2, "the site's circuit has both modules");
        check(helper, circuit.nodes().get(0).id().bay() == 0 && circuit.nodes().get(1).id().bay() == 2,
                "in bay order");

        CompoundTag saved = store.save(new CompoundTag(), helper.getLevel().registryAccess());
        RackModuleStore loaded = RackModuleStore.load(saved, helper.getLevel().registryAccess());
        check(helper, site.equals(loaded.siteOf(absolute)) && loaded.modulesAt(absolute).size() == 2,
                "saving and loading keeps the rack");

        rack.removeAt(0);
        check(helper, store.circuits().get(site).nodes().size() == 1, "removing a module updates the circuit");
        helper.setBlock(rackAt, Blocks.AIR);
        check(helper, store.siteOf(absolute) == null && store.modulesAt(absolute).isEmpty(),
                "breaking the rack forgets it");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aRackWithoutASiteIsSavedButRunsNothing(GameTestHelper helper) {
        BlockPos rackAt = new BlockPos(1, 2, 1);
        helper.setBlock(rackAt, ModBlocks.EQUIPMENT_RACK.get());
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(rackAt);
        rack.insert(0, new ItemStack(ModItems.FULL_MODULE.get()));
        RackModuleStore store = RackModuleStore.of(helper.getLevel());
        BlockPos absolute = helper.absolutePos(rackAt);
        check(helper, store.modulesAt(absolute).size() == 1, "the module is saved");
        check(helper, store.siteOf(absolute) == null, "but belongs to no site");
        List<UUID> sitesWithIt = new ArrayList<>();
        store.circuits().bySite().forEach((site, circuit) -> {
            if (circuit.nodes().stream().anyMatch(node -> node.id().rack().equals(absolute))) sitesWithIt.add(site);
        });
        check(helper, sitesWithIt.isEmpty(), "so no circuit includes it");
        helper.succeed();
    }

    private static short[] steady(int samples, short level) {
        short[] pcm = new short[samples];
        java.util.Arrays.fill(pcm, level);
        return pcm;
    }

    @GameTest(template = "empty")
    public static void theRobotVoiceRingModulatesWithoutClickingBetweenFrames(GameTestHelper helper) {
        ModuleChain robot = ModuleChain.of(List.of(new ItemStack(ModItems.ROBOT_VOICE.get())));
        check(helper, robot.hasAudio(), "the robot voice works on the audio");
        double step = 2 * Math.PI * 60.0 / RobotVoice.SAMPLE_RATE;
        List<CompoundTag> states = new ArrayList<>();
        short[] first = robot.runAudio(steady(960, (short) 10_000), states);
        short[] second = robot.runAudio(steady(960, (short) 10_000), states);
        for (int i = 0; i < 960; i += 97) {
            long expected = Math.round(10_000 * Math.sin(i * step));
            check(helper, Math.abs(first[i] - expected) <= 1, "sample " + i + " is " + first[i] + ", not " + expected);
        }
        long carried = Math.round(10_000 * Math.sin(960 * step));
        check(helper, Math.abs(second[0] - carried) <= 1,
                "the second frame picks up the wave where the first left off: " + second[0] + " vs " + carried);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aRobotVoiceSetToNoMixLeavesTheVoiceAlone(GameTestHelper helper) {
        ItemStack dry = new ItemStack(ModItems.ROBOT_VOICE.get());
        CompoundTag settings = new CompoundTag();
        settings.putDouble(RobotVoice.MIX, 0.0);
        dry.set(DataComponents.CUSTOM_DATA, CustomData.of(settings));
        short[] voice = {1200, -800, 300, 32_000, -32_000};
        short[] out = ModuleChain.of(List.of(dry)).runAudio(voice, new ArrayList<>());
        check(helper, java.util.Arrays.equals(out, voice), "unchanged: " + java.util.Arrays.toString(out));
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aRobotVoiceAtASiteReachesListenersAsAnAudioStep(GameTestHelper helper) {
        BlockPos rackAt = new BlockPos(1, 2, 1), mainframeAt = new BlockPos(1, 2, 2);
        helper.setBlock(mainframeAt, ModBlocks.MAINFRAME.get());
        helper.setBlock(rackAt, ModBlocks.EQUIPMENT_RACK.get());
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(rackAt);
        rack.insert(0, new ItemStack(ModItems.QUARTER_MODULE.get()));
        rack.insert(2, new ItemStack(ModItems.ROBOT_VOICE.get()));
        UUID site = MainframeBlock.siteIdAt(helper.getLevel().dimension(), helper.absolutePos(mainframeAt));

        SiteCircuits circuits = RackModuleStore.of(helper.getLevel()).circuits();
        SiteCircuits.Effect effect = circuits.through(List.of(site), F, MODEL);
        check(helper, effect.audio().size() == 1, "only the robot voice has audio to send: " + effect.audio());
        AudioStep step = effect.audio().getFirst();
        check(helper, step.item().equals(OpenChannel.id("robot_voice")), "sent by its item id: " + step.item());
        check(helper, step.config().getDouble(RobotVoice.HZ) == 60.0, "with its settings");
        check(helper, AudioStep.chainOf(effect.audio()).hasAudio(), "and a client can rebuild it from that");
        check(helper, circuits.get(site).applyTo(0.6f, F, MODEL) == 0.6f, "it leaves the signal's strength alone");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aStationsOwnSiteShapesWhatItBroadcasts(GameTestHelper helper) {
        UUID site = UUID.randomUUID();
        Antenna tower = Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, new Vec3(0, 64, 0), 32, Set.of(F), false,
                Feeder.HARDLINE).cabledTo(site, Feeder.HARDLINE, 4);
        ModuleBehaviour robot = RobotVoice.behaviour();
        ModuleNode robotNode = new ModuleNode(new ModuleNode.Id(BlockPos.ZERO, 0), OpenChannel.id("robot_voice"), robot,
                new ModuleConfig(robot.defaults()));
        Relay relay = new Relay(List.of(tower), Level.OVERWORLD, MODEL, PathLosses.NONE, Relay.Settings.DEFAULTS)
                .withCircuits(new SiteCircuits(Map.of(site, bayOrder(site, robotNode))));

        UUID listener = UUID.randomUUID(), standing = UUID.randomUUID();
        List<dev.openchannel.radio.RadioNetwork.RadioDevice> radios = List.of(
                new dev.openchannel.radio.RadioNetwork.RadioDevice(UUID.randomUUID(), listener, Level.OVERWORLD,
                        new Vec3(200, 64, 0), F, true, true),
                new dev.openchannel.radio.RadioNetwork.RadioDevice(UUID.randomUUID(), null, Level.OVERWORLD,
                        new Vec3(0, 64, 30), F, false, true));
        dev.openchannel.radio.RadioNetwork.Snapshot snapshot = dev.openchannel.radio.RadioNetwork.Snapshot.of(radios,
                List.of(new dev.openchannel.radio.RadioNetwork.Listener(standing, Level.OVERWORLD, new Vec3(2, 64, 30))),
                MODEL).withRelays(Map.of(Level.OVERWORLD, relay));
        dev.openchannel.station.Station station = new dev.openchannel.station.Station(UUID.randomUUID(),
                Level.OVERWORLD, new BlockPos(0, 64, 0), "Jazz", F, "jazz.mp3", true,
                new Antenna.Cabled(site, Feeder.HARDLINE, 6));

        dev.openchannel.voice.AudioRouting.Plan plan =
                dev.openchannel.station.StationRouting.whoHears(snapshot, station,
                        new dev.openchannel.station.StationRouting.Feed(Set.of(tower.id()),
                                dev.openchannel.rack.ModuleChain.EMPTY, List.of()), 24);
        List<AudioStep> inEar = plan.inEarAudio().getOrDefault(listener, List.of());
        check(helper, inEar.size() == 1 && inEar.getFirst().item().equals(OpenChannel.id("robot_voice")),
                "a handheld hears the station through the robot voice: " + inEar);
        check(helper, plan.speakers().size() == 1 && plan.speakers().getFirst().audio().equals(inEar),
                "and so does a placed radio's speaker");
        helper.succeed();
    }

    private static ModuleBehaviour twoJacks(double db) {
        return ModuleBehaviour.builder()
                .jack("A", 3f, 1.5f)
                .jack("B", 13f, 1.5f)
                .routing((port, in, config, out) -> out.emit(port == 0 ? 1 : 0, in.plusDb(db)))
                .build();
    }

    @GameTest(template = "empty")
    public static void aCableBetweenTwoJacksOrAJackAndATowerCarriesSignalsBothWays(GameTestHelper helper) {
        BlockPos x = new BlockPos(0, 64, 0), y = new BlockPos(50, 64, 0);
        ModuleNode first = node(0, twoJacks(3)), second = node(1, twoJacks(3));
        SiteCircuit circuit = new SiteCircuit(UUID.randomUUID(), List.of(first, second), List.of(
                Wire.of(Wire.End.antennaAt(x), Wire.End.of(first.id(), 0)),
                Wire.of(Wire.End.of(first.id(), 1), Wire.End.of(second.id(), 0)),
                Wire.of(Wire.End.of(second.id(), 1), Wire.End.antennaAt(y))));
        SiteCircuit.Pass outward = circuit.run(SIGNAL, x, y), back = circuit.run(SIGNAL, y, x);
        check(helper, outward != null && outward.signal().marginDb() == 12.0, "x to y through both: " + outward);
        check(helper, back != null && back.signal().marginDb() == 12.0, "and y back to x the same way: " + back);
        check(helper, back.path().equals(List.of(second, first)), "visiting them in reverse");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aJackCabledToAPlainPortOnlyCarriesTheWayThatPortGoes(GameTestHelper helper) {
        BlockPos x = new BlockPos(0, 64, 0), y = new BlockPos(50, 64, 0);
        ModuleNode jacks = node(0, twoJacks(3)), plain = node(1, oneWayGain(3));
        SiteCircuit circuit = new SiteCircuit(UUID.randomUUID(), List.of(jacks, plain), List.of(
                Wire.of(Wire.End.antennaAt(x), Wire.End.of(jacks.id(), 0)),
                Wire.of(Wire.End.of(jacks.id(), 1), Wire.End.of(plain.id(), 0)),
                Wire.of(Wire.End.of(plain.id(), 0), Wire.End.antennaAt(y))));
        SiteCircuit.Pass outward = circuit.run(SIGNAL, x, y);
        check(helper, outward != null && outward.signal().marginDb() == 12.0, "x to y works: " + outward);
        check(helper, circuit.run(SIGNAL, y, x) == null, "but a plain input and output can't carry it back");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aSignalNeverComesStraightBackOutOfTheJackItEntered(GameTestHelper helper) {
        BlockPos x = new BlockPos(0, 64, 0);
        ModuleBehaviour single = ModuleBehaviour.builder().jack("J", 8f, 1.5f)
                .signal((in, config) -> in.plusDb(3)).build();
        ModuleNode echo = node(0, single);
        SiteCircuit circuit = new SiteCircuit(UUID.randomUUID(), List.of(echo), List.of(
                Wire.of(Wire.End.of(echo.id(), 0), Wire.End.antennaAt(x))));
        check(helper, circuit.cabled(x), "the jack is cabled to the tower");
        check(helper, circuit.run(SIGNAL, x, x) == null, "but what the tower hears isn't bounced back up it");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aTowerDoesNotHearItselfBackThroughItsOwnDiplexer(GameTestHelper helper) {
        BlockPos tower = new BlockPos(0, 64, 0);
        ModuleNode controller = node(0, dev.openchannel.rack.modules.AntennaController.behaviour());
        ModuleNode diplexer = node(1, dev.openchannel.rack.modules.Diplexer.behaviour());
        ModuleNode transmitter = node(2, dev.openchannel.rack.modules.Transmitter.behaviour());
        ModuleNode receiver = node(3, dev.openchannel.rack.modules.Receiver.behaviour());
        SiteCircuit circuit = new SiteCircuit(UUID.randomUUID(), List.of(controller, diplexer, transmitter, receiver),
                List.of(dev.openchannel.rack.modules.AntennaController.jackWire(controller.id(), tower),
                        Wire.of(Wire.End.of(diplexer.id(), 2), Wire.End.of(controller.id(), 0)),
                        Wire.of(Wire.End.of(transmitter.id(), 0), Wire.End.of(diplexer.id(), 0)),
                        Wire.of(Wire.End.of(diplexer.id(), 1), Wire.End.of(receiver.id(), 0))));
        check(helper, circuit.connects(tower, tower) == false,
                "what the tower hears reaches the diplexer's branches but never comes back up it");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aPlainModulePassesSignalsBothWaysBetweenItsTwoJacks(GameTestHelper helper) {
        BlockPos x = new BlockPos(0, 64, 0), y = new BlockPos(50, 64, 0);
        ModuleNode amp = node(0, gain(3));
        SiteCircuit circuit = new SiteCircuit(UUID.randomUUID(), List.of(amp), List.of(
                Wire.of(Wire.End.antennaAt(x), Wire.End.of(amp.id(), 0)),
                Wire.of(Wire.End.of(amp.id(), 0), Wire.End.antennaAt(y))));
        SiteCircuit.Pass outward = circuit.run(SIGNAL, x, y), back = circuit.run(SIGNAL, y, x);
        check(helper, outward != null && outward.signal().marginDb() == 9.0, "A to B: " + outward);
        check(helper, back != null && back.signal().marginDb() == 9.0, "and B back to A: " + back);
        check(helper, circuit.run(SIGNAL, x, x) == null, "never straight back out the jack it came in");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theSplitterFeedsAllFourOutputsAndAnyOutputFeedsItsInput(GameTestHelper helper) {
        BlockPos in = new BlockPos(0, 64, 0), second = new BlockPos(50, 64, 0), fourth = new BlockPos(90, 64, 0);
        ModuleNode splitter = node(0, dev.openchannel.rack.modules.FullBlockRack.behaviour());
        SiteCircuit circuit = new SiteCircuit(UUID.randomUUID(), List.of(splitter), List.of(
                Wire.of(Wire.End.antennaAt(in), Wire.End.of(splitter.id(), 0)),
                Wire.of(Wire.End.of(splitter.id(), 1), Wire.End.antennaAt(second)),
                Wire.of(Wire.End.of(splitter.id(), 3), Wire.End.antennaAt(fourth))));
        check(helper, circuit.connects(in, second) && circuit.connects(in, fourth), "the input reaches every output");
        check(helper, circuit.connects(second, in) && circuit.connects(fourth, in), "and each output reaches the input");
        check(helper, !circuit.connects(second, fourth), "but not each other");
        helper.succeed();
    }
}

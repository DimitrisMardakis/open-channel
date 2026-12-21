package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.MainframeBlock;
import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.item.PatchCableItem;
import dev.openchannel.rack.modules.AntennaController;
import dev.openchannel.rack.modules.AntennaTunerModule;
import dev.openchannel.signal.AntennaMatch;
import dev.openchannel.rack.Cabling;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.ModuleConfig;
import dev.openchannel.rack.Port;
import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.RackSignal;
import dev.openchannel.rack.modules.Transmitter;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.SiteCircuit;
import dev.openchannel.rack.circuit.SiteCircuits;
import dev.openchannel.rack.circuit.Wire;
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
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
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
public final class PatchCableTests {
    private static final Frequency F = Frequency.ofHundredths(9835);
    private static final SignalModel MODEL = SignalModel.forRange(256, 12);
    private static final RackSignal SIGNAL = RackSignal.of(F, Modulation.FM, 6.0);
    private static final BlockPos FOOT = new BlockPos(0, 1, 0);
    private static final BlockPos CABINET = new BlockPos(1, 1, 0);
    private static final BlockPos RACK = new BlockPos(1, 2, 0);

    private PatchCableTests() {}

    private static ModuleBehaviour gain(double db) {
        return ModuleBehaviour.builder().signal((in, config) -> in.plusDb(db)).build();
    }

    private static ModuleNode node(int bay, ModuleBehaviour behaviour) {
        return new ModuleNode(new ModuleNode.Id(BlockPos.ZERO, bay), OpenChannel.id("test_module"), behaviour,
                new ModuleConfig(behaviour.defaults()));
    }

    private static int portIndex(ModuleBehaviour behaviour, String name) {
        for (int i = 0; i < behaviour.ports().size(); i++) {
            if (behaviour.ports().get(i).name().equals(name)) return i;
        }
        throw new IllegalArgumentException(name);
    }

    private static BlockState lattice() {
        return ModBlocks.TEST_LATTICE.get().defaultBlockState().setValue(TestLatticeBlock.CABLE, LatticeCable.HARDLINE);
    }

    private static void site(GameTestHelper helper) {
        helper.setBlock(FOOT, ModBlocks.ANTENNA_BASE.get());
        for (int i = 1; i <= 4; i++) helper.setBlock(FOOT.above(i), lattice());
        Checks.mainframe(helper, CABINET);
        helper.setBlock(RACK, ModBlocks.EQUIPMENT_RACK.get());
    }

    private static Cabling.ModulePort port(GameTestHelper helper, int bay, ModuleBehaviour behaviour, String name) {
        return new Cabling.ModulePort(new ModuleNode.Id(helper.absolutePos(RACK), bay), portIndex(behaviour, name));
    }

    @GameTest(template = "empty")
    public static void modulesLayOutTheirOwnPortsAndPlainOnesGetADefault(GameTestHelper helper) {
        ModuleBehaviour plain = ModuleBehaviour.NONE;
        check(helper, plain.ports().size() == 2 && plain.inputs() == 1 && plain.outputs() == 1,
                "a plain module has one input and one output: " + plain.ports());
        ModuleBehaviour controller = AntennaController.behaviour();
        Port jack = controller.ports().get(portIndex(controller, "Antenna"));
        check(helper, jack.type() == Port.Type.JACK && jack.in() == AntennaController.JACK_IN
                && jack.out() == AntennaController.JACK_OUT, "the controller's antenna port is a jack: " + jack);
        check(helper, controller.inputs() == 2 && controller.outputs() == 2, "so it has two of each");
        check(helper, controller.portAt(8.3f, 3.2f) == jack, "a click near the jack finds it");
        check(helper, controller.portAt(8f, 6.5f) == null, "and one far from any port finds nothing");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aPortsPlaceOnTheFaceRoundTripsForEveryFacing(GameTestHelper helper) {
        BlockPos at = new BlockPos(10, 64, -3);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            for (Port port : AntennaController.behaviour().ports()) {
                Vec3 point = RackFace.portPoint(at, facing, 2, port, 0);
                double u = RackFace.u(at, facing, point), top = RackFace.fromTop(at, point);
                check(helper, Math.abs(u - port.u()) < 1e-6 && Math.abs(top - (8 + port.v())) < 1e-6,
                        facing + " " + port.name() + " came back as " + u + ", " + top);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void clickingAPortOnTheRackFindsThatPort(GameTestHelper helper) {
        helper.setBlock(RACK, ModBlocks.EQUIPMENT_RACK.get());
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(RACK);
        rack.insert(2, new ItemStack(ModItems.ANTENNA_CONTROLLER.get()));
        BlockPos at = helper.absolutePos(RACK);
        Direction facing = rack.getBlockState().getValue(RackBlock.FACING);
        ModuleBehaviour controller = AntennaController.behaviour();
        Port jack = controller.ports().get(portIndex(controller, "Antenna"));
        Cabling.Plug found = Cabling.plugAt(helper.getLevel(), at, facing, RackFace.portPoint(at, facing, 2, jack, 0));
        check(helper, new Cabling.ModulePort(new ModuleNode.Id(at, 2), portIndex(controller, "Antenna")).equals(found),
                "the jack under the click: " + found);
        check(helper, Cabling.plugAt(helper.getLevel(), at, facing.getOpposite(),
                RackFace.portPoint(at, facing, 2, jack, 0)) == null, "but not from behind the rack");
        helper.succeed();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void cablesJoinAnOutputToAnInputOnePerPort(GameTestHelper helper) {
        site(helper);
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(RACK);
        rack.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        rack.insert(2, new ItemStack(ModItems.ANTENNA_CONTROLLER.get()));
        helper.runAfterDelay(10, () -> {
            ModuleBehaviour transmitter = Transmitter.behaviour(), controller = AntennaController.behaviour();
            Cabling.ModulePort out = port(helper, 0, transmitter, "RF out");
            Cabling.ModulePort rfIn = port(helper, 2, controller, "RF in");
            Cabling.ModulePort rfOut = port(helper, 2, controller, "RF out");
            Cabling.ModulePort txIn = port(helper, 0, transmitter, "Audio in");
            check(helper, Cabling.connect(helper.getLevel(), rfIn, out) == Cabling.Result.DONE,
                    "an output and an input join, whichever end goes first");
            ModuleNode.Id tx = new ModuleNode.Id(helper.absolutePos(RACK), 0);
            ModuleNode.Id ctrl = new ModuleNode.Id(helper.absolutePos(RACK), 2);
            check(helper, ctrl.equals(Transmitter.controllerOf(helper.getLevel(), tx)),
                    "and the transmitter now feeds the controller");
            check(helper, Cabling.connect(helper.getLevel(), rfOut, rfIn) == Cabling.Result.SAME_MODULE,
                    "a module can't be cabled to itself");
            check(helper, Cabling.connect(helper.getLevel(), txIn, rfIn) == Cabling.Result.PORT_IN_USE,
                    "a port takes one cable");
            check(helper, Cabling.connect(helper.getLevel(), rfOut, port(helper, 0, transmitter, "RF out"))
                    == Cabling.Result.PORT_IN_USE, "on either end");
            check(helper, Cabling.unplug(helper.getLevel(), out) == 1, "unplugging takes the cable out");
            check(helper, Transmitter.controllerOf(helper.getLevel(), tx) == null, "and the link with it");
            check(helper, Cabling.connect(helper.getLevel(), txIn, rfIn) == Cabling.Result.WRONG_WAY,
                    "two inputs can't be joined");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void cablingTheControllersJackToABaseIsWhatBindsIt(GameTestHelper helper) {
        site(helper);
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(RACK);
        rack.insert(0, new ItemStack(ModItems.ANTENNA_CONTROLLER.get()));
        rack.insert(2, new ItemStack(ModItems.ANTENNA_CONTROLLER.get()));
        helper.runAfterDelay(10, () -> {
            ModuleBehaviour controller = AntennaController.behaviour();
            BlockPos base = helper.absolutePos(FOOT);
            Cabling.Base atBase = new Cabling.Base(base);
            Cabling.ModulePort jack = port(helper, 0, controller, "Antenna");
            check(helper, Cabling.connect(helper.getLevel(), atBase, jack) == Cabling.Result.DONE,
                    "the jack cables to the base");
            check(helper, base.equals(AntennaController.bound(rack.moduleAt(0))), "which binds the controller");
            UUID site = MainframeBlock.siteIdAt(helper.getLevel().dimension(), helper.absolutePos(CABINET));
            ModuleNode.Id first = new ModuleNode.Id(helper.absolutePos(RACK), 0);
            check(helper, RackModuleStore.of(helper.getLevel()).wiresOf(site)
                    .contains(AntennaController.jackWire(first, base)), "and the cable is the site's wire");
            check(helper, Cabling.connect(helper.getLevel(), port(helper, 2, controller, "Antenna"), atBase)
                    == Cabling.Result.BASE_TAKEN, "a second controller can't take the same base");
            check(helper, Cabling.connect(helper.getLevel(), port(helper, 2, controller, "RF in"), atBase)
                    == Cabling.Result.DONE, "but another module's input can listen to it");
            check(helper, Cabling.unplug(helper.getLevel(), atBase) == 2, "unplugging the base frees both cables");
            check(helper, AntennaController.bound(rack.moduleAt(0)) == null, "and unbinds the controller");
            check(helper, RackModuleStore.of(helper.getLevel()).wiresOf(site).isEmpty(), "leaving no wires");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aPatchCableIsLaidByClickingBothEndsAndComesBackWhenUnplugged(GameTestHelper helper) {
        site(helper);
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(RACK);
        rack.insert(0, new ItemStack(ModItems.ANTENNA_CONTROLLER.get()));
        helper.runAfterDelay(10, () -> {
            Player player = helper.makeMockPlayer(GameType.SURVIVAL);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.PATCH_CABLE.get(), 2));
            BlockPos at = helper.absolutePos(RACK);
            Direction facing = rack.getBlockState().getValue(RackBlock.FACING);
            ModuleBehaviour controller = AntennaController.behaviour();
            Port jack = controller.ports().get(portIndex(controller, "Antenna"));
            Vec3 onJack = RackFace.portPoint(at, facing, 0, jack, 0);
            use(player, new BlockHitResult(onJack, facing, at, false));
            ItemStack held = player.getMainHandItem();
            check(helper, PatchCableItem.pending(held) != null, "the first click plugs one end in");
            BlockPos base = helper.absolutePos(FOOT);
            use(player, new BlockHitResult(Vec3.atCenterOf(base), Direction.UP, base, false));
            check(helper, PatchCableItem.pending(held) == null, "the second click finishes the cable");
            check(helper, held.getCount() == 1, "using up one cable: " + held.getCount());
            check(helper, base.equals(AntennaController.bound(rack.moduleAt(0))), "and binds the controller");
            player.setShiftKeyDown(true);
            use(player, new BlockHitResult(onJack, facing, at, false));
            check(helper, player.getInventory().countItem(ModItems.PATCH_CABLE.get()) == 2,
                    "sneak-clicking the jack hands the cable back");
            check(helper, AntennaController.bound(rack.moduleAt(0)) == null, "and unbinds it");
            helper.succeed();
        });
    }

    private static void use(Player player, BlockHitResult hit) {
        player.getMainHandItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
    }

    @GameTest(template = "empty")
    public static void aSignalOnlyFlowsFromTheAntennaItCameInOnToTheOnesCabledOut(GameTestHelper helper) {
        BlockPos a = new BlockPos(0, 64, 0), b = new BlockPos(100, 64, 0);
        ModuleNode amp = node(1, gain(3));
        ModuleNode controller = node(0, AntennaController.behaviour());
        SiteCircuit circuit = new SiteCircuit(UUID.randomUUID(), List.of(controller, amp), List.of(
                AntennaController.jackWire(controller.id(), a),
                Wire.of(Wire.End.of(controller.id(), AntennaController.RF_OUT), Wire.End.of(amp.id(), 0)),
                Wire.of(Wire.End.of(amp.id(), 0), Wire.End.antennaAt(b))));
        check(helper, circuit.routesAntennas() && circuit.cabled(a) && circuit.cabled(b), "both antennas are cabled");
        SiteCircuit.Pass across = circuit.run(SIGNAL, a, b);
        check(helper, across != null && across.signal().marginDb() == 9.0,
                "in at A through the controller's jack, amplified, out at B: " + across);
        check(helper, across.path().equals(List.of(controller, amp)), "by way of both modules");
        check(helper, circuit.run(SIGNAL, b, a) == null, "nothing is cabled from B back to A");
        check(helper, circuit.run(SIGNAL, a, a) == null, "and A doesn't feed itself");
        check(helper, circuit.transfer(0.5f, F, MODEL, a, b) > 0.5f, "the relay sees the gain on the way");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aRelayHandsASignalOnlyWhereTheSitesCablesSendIt(GameTestHelper helper) {
        UUID site = UUID.randomUUID();
        Antenna a = Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, new Vec3(0, 64, 0), 32, Set.of(F), true,
                Feeder.HARDLINE).cabledTo(site, Feeder.HARDLINE, 8);
        Antenna b = Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, new Vec3(3000, 64, 0), 32, Set.of(F), true,
                Feeder.HARDLINE).cabledTo(site, Feeder.HARDLINE, 8);
        BlockPos baseA = new BlockPos(0, 64, 0), baseB = new BlockPos(3000, 64, 0);
        Relay bare = new Relay(List.of(a, b), Level.OVERWORLD, MODEL, PathLosses.NONE, Relay.Settings.DEFAULTS);
        Vec3 transmitter = null;
        for (int x = -64; x >= -8192; x *= 2) {
            float q = bare.reachFrom(List.of(new Vec3(x, 64, 0)), F)[0];
            if (q > 0.1f && q < 0.9f) {
                transmitter = new Vec3(x, 64, 0);
                break;
            }
        }
        check(helper, transmitter != null, "found a part-strength spot near A");
        float[] plain = bare.reachFrom(List.of(transmitter), F);

        ModuleNode amp = node(0, gain(3));
        SiteCircuit aToB = new SiteCircuit(site, List.of(amp), List.of(
                Wire.of(Wire.End.antennaAt(baseA), Wire.End.of(amp.id(), 0)),
                Wire.of(Wire.End.of(amp.id(), 0), Wire.End.antennaAt(baseB))));
        Map<UUID, BlockPos> bases = Map.of(a.id(), baseA, b.id(), baseB);
        Relay routed = bare.withCircuits(new SiteCircuits(Map.of(site, aToB), bases));
        float[] reach = routed.reachFrom(List.of(transmitter), F);
        check(helper, reach[0] == 0f, "A only listens, it doesn't send what it heard back out: " + reach[0]);
        check(helper, reach[1] > plain[1], "B sends it on, amplified: " + plain[1] + " -> " + reach[1]);

        SiteCircuit bToA = new SiteCircuit(site, List.of(amp), List.of(
                Wire.of(Wire.End.antennaAt(baseB), Wire.End.of(amp.id(), 0)),
                Wire.of(Wire.End.of(amp.id(), 0), Wire.End.antennaAt(baseA))));
        float[] backwards = bare.withCircuits(new SiteCircuits(Map.of(site, bToA), bases))
                .reachFrom(List.of(transmitter), F);
        check(helper, backwards[0] == 0f && backwards[1] == 0f, "cabled the other way, nothing gets through");

        Relay.Reach path = routed.reachWithPath(List.of(transmitter), F, antenna -> 0.0);
        Relay.Arrival arrival = routed.bestArrival(path, new Vec3(3000, 64, 40), antenna -> 0.0, F);
        check(helper, arrival.hops().equals(List.of(new SiteCircuits.Hop(site, baseA, baseB))),
                "the route records going in at A and out at B: " + arrival.hops());
        helper.succeed();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aBaseWithNoLandlineJoinsTheSiteThroughItsControllersCable(GameTestHelper helper) {
        BlockPos lone = new BlockPos(4, 1, 3), otherCabinet = new BlockPos(6, 1, 0), otherFoot = new BlockPos(7, 1, 0);
        Checks.mainframe(helper, CABINET);
        helper.setBlock(RACK, ModBlocks.EQUIPMENT_RACK.get());
        helper.setBlock(lone, ModBlocks.ANTENNA_BASE.get());
        for (int i = 1; i <= 4; i++) helper.setBlock(lone.above(i), lattice());
        Checks.mainframe(helper, otherCabinet);
        helper.setBlock(otherFoot, ModBlocks.ANTENNA_BASE.get());
        for (int i = 1; i <= 4; i++) helper.setBlock(otherFoot.above(i), lattice());
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(RACK);
        rack.insert(0, new ItemStack(ModItems.ANTENNA_CONTROLLER.get()));
        UUID site = MainframeBlock.siteIdAt(helper.getLevel().dimension(), helper.absolutePos(CABINET));
        helper.runAfterDelay(10, () -> {
            var base = (dev.openchannel.block.AntennaBaseBlockEntity) helper.getBlockEntity(lone);
            var antennas = dev.openchannel.radio.AntennaStore.of(helper.getLevel());
            BlockPos at = helper.absolutePos(lone);
            check(helper, base.cabled() == null, "with no landline the base starts on no site");
            Cabling.ModulePort jack = port(helper, 0, AntennaController.behaviour(), "Antenna");
            check(helper, Cabling.connect(helper.getLevel(), jack, new Cabling.Base(helper.absolutePos(otherFoot)))
                    == Cabling.Result.WRONG_SITE, "a base already on another site stays there");
            check(helper, Cabling.connect(helper.getLevel(), jack, new Cabling.Base(at)) == Cabling.Result.DONE,
                    "the controller's cable reaches the lone base");
            check(helper, base.cabled() != null && site.equals(base.cabled().siteId()),
                    "which joins the controller's site: " + base.cabled());
            var snapshot = antennas.snapshotOf(at);
            check(helper, snapshot != null && snapshot.cabled() != null && site.equals(snapshot.cabled().siteId()),
                    "and the antenna store, so it relays for the site");
            check(helper, Cabling.unplug(helper.getLevel(), jack) == 1, "unplugging the controller");
            check(helper, base.cabled() == null, "takes the base back off the site");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aStationsOutputCablesIntoATransmitterAndOnUpTheTower(GameTestHelper helper) {
        BlockPos studioAt = new BlockPos(2, 1, 0);
        site(helper);
        helper.setBlock(studioAt, ModBlocks.STATION.get());
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(RACK);
        rack.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        rack.insert(2, new ItemStack(ModItems.ANTENNA_CONTROLLER.get()));
        helper.runAfterDelay(10, () -> {
            var studio = (dev.openchannel.station.StationBlockEntity) helper.getBlockEntity(studioAt);
            Cabling.Station output = new Cabling.Station(helper.absolutePos(studioAt));
            ModuleBehaviour transmitter = Transmitter.behaviour(), controller = AntennaController.behaviour();
            Cabling.ModulePort audioIn = port(helper, 0, transmitter, "Audio in");
            ModuleNode.Id tx = new ModuleNode.Id(helper.absolutePos(RACK), 0);
            check(helper, Cabling.connect(helper.getLevel(), output, new Cabling.Base(helper.absolutePos(FOOT)))
                    == Cabling.Result.NOT_TRANSMITTER, "a station feeds a module, not a tower");
            check(helper, Cabling.connect(helper.getLevel(), output, port(helper, 0, transmitter, "RF out"))
                    == Cabling.Result.WRONG_WAY, "and only into its input");
            check(helper, Cabling.connect(helper.getLevel(), audioIn, output) == Cabling.Result.DONE,
                    "the station's output cables into the transmitter's Audio in");
            check(helper, tx.equals(studio.transmitter()), "so the station feeds that transmitter");
            check(helper, Cabling.connect(helper.getLevel(), port(helper, 2, controller, "RF out"), audioIn)
                    == Cabling.Result.PORT_IN_USE, "and the Audio in is taken");
            check(helper, Cabling.connect(helper.getLevel(), port(helper, 0, transmitter, "RF out"),
                    port(helper, 2, controller, "RF in")) == Cabling.Result.DONE, "the transmitter feeds the controller");
            check(helper, Cabling.connect(helper.getLevel(), port(helper, 2, controller, "Antenna"),
                    new Cabling.Base(helper.absolutePos(FOOT))) == Cabling.Result.DONE, "and the controller the tower");
            check(helper, RackModuleStore.of(helper.getLevel()).routeOf(tx).status() == Transmitter.Status.ON_AIR,
                    "so the station's output goes on air up the tower");
            check(helper, Cabling.unplug(helper.getLevel(), audioIn) == 1, "unplugging the transmitter's input");
            check(helper, studio.transmitter() == null, "cuts the station off");
            check(helper, Cabling.connect(helper.getLevel(), output, audioIn) == Cabling.Result.DONE, "cabled again");
            check(helper, Cabling.unplug(helper.getLevel(), output) == 1 && studio.transmitter() == null,
                    "and unplugging at the station cuts it too");
            helper.succeed();
        });
    }

    private static Cabling.ModulePort portAt(GameTestHelper helper, BlockPos rack, int bay, ModuleBehaviour behaviour,
                                             String name) {
        return new Cabling.ModulePort(new ModuleNode.Id(helper.absolutePos(rack), bay), portIndex(behaviour, name));
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aTunerModuleCabledBetweenControllerAndBaseTunesTheTower(GameTestHelper helper) {
        site(helper);
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(RACK);
        rack.insert(0, new ItemStack(ModItems.ANTENNA_CONTROLLER.get()));
        rack.insert(2, new ItemStack(ModItems.HIGH_Q_MATCH.get()));
        helper.runAfterDelay(10, () -> {
            ModuleBehaviour controller = AntennaController.behaviour(), tuner = AntennaTunerModule.behaviour();
            Cabling.ModulePort jack = port(helper, 0, controller, "Antenna");
            Cabling.ModulePort line = port(helper, 2, tuner, "Line");
            Cabling.ModulePort aerial = port(helper, 2, tuner, "Antenna");
            Cabling.Base atBase = new Cabling.Base(helper.absolutePos(FOOT));
            var base = (dev.openchannel.block.AntennaBaseBlockEntity) helper.getBlockEntity(FOOT);
            check(helper, Cabling.connect(helper.getLevel(), line, atBase) == Cabling.Result.TUNER_SIDES,
                    "a tuner's Line doesn't go to the base");
            check(helper, Cabling.connect(helper.getLevel(), jack, aerial) == Cabling.Result.TUNER_SIDES,
                    "and its Antenna side doesn't go to the controller");
            check(helper, Cabling.connect(helper.getLevel(), jack, line) == Cabling.Result.DONE,
                    "the controller's jack cables to the tuner's Line");
            check(helper, Cabling.connect(helper.getLevel(), aerial, atBase) == Cabling.Result.DONE,
                    "and the tuner's Antenna to the base");
            check(helper, base.match() == AntennaMatch.HIGH_Q, "which tunes the tower: " + base.match());
            check(helper, helper.absolutePos(FOOT).equals(AntennaController.bound(rack.moduleAt(0))),
                    "and binds the controller through the tuner");
            check(helper, Cabling.connect(helper.getLevel(), jack, atBase) == Cabling.Result.PORT_IN_USE,
                    "the controller's jack is already in use");
            check(helper, Cabling.unplug(helper.getLevel(), jack) == 1, "unplugging the controller");
            check(helper, AntennaController.bound(rack.moduleAt(0)) == null, "unbinds it");
            check(helper, base.match() == AntennaMatch.HIGH_Q, "while the tuner still matches the tower");
            check(helper, Cabling.connect(helper.getLevel(), jack, atBase) == Cabling.Result.BASE_TAKEN,
                    "and still holds the base");
            check(helper, Cabling.unplug(helper.getLevel(), aerial) == 1, "unplugging the tuner from the base");
            check(helper, base.match() == AntennaMatch.NONE, "leaves the tower unmatched");
            check(helper, Cabling.connect(helper.getLevel(), jack, atBase) == Cabling.Result.DONE,
                    "and free for a direct cable again");
            check(helper, base.match() == AntennaMatch.NONE, "which doesn't tune it");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aLoneTowerJoinsTheSiteAndGoesOnAirThroughATuner(GameTestHelper helper) {
        BlockPos lone = new BlockPos(4, 1, 3), upper = RACK.above();
        Checks.mainframe(helper, CABINET);
        helper.setBlock(RACK, ModBlocks.EQUIPMENT_RACK.get());
        helper.setBlock(upper, ModBlocks.EQUIPMENT_RACK.get());
        helper.setBlock(lone, ModBlocks.ANTENNA_BASE.get());
        for (int i = 1; i <= 4; i++) helper.setBlock(lone.above(i), lattice());
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(RACK);
        rack.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        rack.insert(2, new ItemStack(ModItems.ANTENNA_CONTROLLER.get()));
        ((RackBlockEntity) helper.getBlockEntity(upper)).insert(0, new ItemStack(ModItems.AUTO_TUNE_MOTOR.get()));
        UUID site = MainframeBlock.siteIdAt(helper.getLevel().dimension(), helper.absolutePos(CABINET));
        helper.runAfterDelay(10, () -> {
            ModuleBehaviour transmitter = Transmitter.behaviour(), controller = AntennaController.behaviour();
            ModuleBehaviour tuner = AntennaTunerModule.behaviour();
            var base = (dev.openchannel.block.AntennaBaseBlockEntity) helper.getBlockEntity(lone);
            check(helper, base.cabled() == null, "the lone tower starts off any site");
            check(helper, Cabling.connect(helper.getLevel(), port(helper, 0, transmitter, "RF out"),
                    port(helper, 2, controller, "RF in")) == Cabling.Result.DONE, "transmitter to controller");
            check(helper, Cabling.connect(helper.getLevel(), port(helper, 2, controller, "Antenna"),
                    portAt(helper, upper, 0, tuner, "Line")) == Cabling.Result.DONE, "controller to tuner");
            check(helper, Cabling.connect(helper.getLevel(), portAt(helper, upper, 0, tuner, "Antenna"),
                    new Cabling.Base(helper.absolutePos(lone))) == Cabling.Result.DONE, "tuner to the lone tower");
            check(helper, base.cabled() != null && site.equals(base.cabled().siteId()),
                    "the tower joins the site through the tuner: " + base.cabled());
            check(helper, base.match() == AntennaMatch.AUTO, "and is auto-tuned");
            ModuleNode.Id tx = new ModuleNode.Id(helper.absolutePos(RACK), 0);
            Transmitter.Route route = RackModuleStore.of(helper.getLevel()).routeOf(tx);
            check(helper, route.status() == Transmitter.Status.ON_AIR
                    && helper.absolutePos(lone).equals(route.base()), "the transmitter goes on air from that tower");
            check(helper, Cabling.unplug(helper.getLevel(), portAt(helper, upper, 0, tuner, "Line")) == 1,
                    "pulling the controller's cable out of the tuner");
            check(helper, base.cabled() == null, "takes the tower back off the site");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void signalsPassBothWaysThroughATunerSittingBetweenJacks(GameTestHelper helper) {
        BlockPos a = new BlockPos(0, 64, 0), b = new BlockPos(100, 64, 0);
        ModuleNode tuner = node(0, AntennaTunerModule.behaviour());
        ModuleNode controller = node(2, AntennaController.behaviour());
        ModuleNode amp = node(3, gain(3));
        SiteCircuit circuit = new SiteCircuit(UUID.randomUUID(), List.of(tuner, controller, amp), List.of(
                Wire.of(Wire.End.of(tuner.id(), AntennaTunerModule.ANTENNA), Wire.End.antennaAt(a)),
                Wire.of(Wire.End.of(controller.id(), AntennaController.JACK_OUT),
                        Wire.End.of(tuner.id(), AntennaTunerModule.LINE)),
                Wire.of(Wire.End.of(controller.id(), AntennaController.RF_OUT), Wire.End.of(amp.id(), 0)),
                Wire.of(Wire.End.of(amp.id(), 0), Wire.End.antennaAt(b))));
        SiteCircuit.Pass heard = circuit.run(SIGNAL, a, b);
        check(helper, heard != null && heard.signal().marginDb() == 9.0,
                "in at the tower, back through the tuner to the controller, amplified, out at B: " + heard);
        check(helper, heard.path().equals(List.of(tuner, controller, amp)), "by way of all three modules");
        helper.succeed();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aStationCanRunThroughOtherModulesBeforeItsTransmitter(GameTestHelper helper) {
        BlockPos studioAt = new BlockPos(2, 1, 0), upper = RACK.above();
        site(helper);
        helper.setBlock(studioAt, ModBlocks.STATION.get());
        helper.setBlock(upper, ModBlocks.EQUIPMENT_RACK.get());
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(RACK);
        rack.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        rack.insert(2, new ItemStack(ModItems.ANTENNA_CONTROLLER.get()));
        ((RackBlockEntity) helper.getBlockEntity(upper)).insert(0, new ItemStack(ModItems.ROBOT_VOICE.get()));
        helper.runAfterDelay(10, () -> {
            var studio = (dev.openchannel.station.StationBlockEntity) helper.getBlockEntity(studioAt);
            studio.apply("Jazz", F, "jazz.mp3", true);
            ModuleBehaviour transmitter = Transmitter.behaviour(), controller = AntennaController.behaviour();
            ModuleBehaviour robot = dev.openchannel.rack.modules.RobotVoice.behaviour();
            Cabling.Station output = new Cabling.Station(helper.absolutePos(studioAt));
            ModuleNode.Id tx = new ModuleNode.Id(helper.absolutePos(RACK), 0);
            check(helper, Cabling.connect(helper.getLevel(), output, portAt(helper, upper, 0, robot, "in 1"))
                    == Cabling.Result.DONE, "the station plugs into the robot voice's input");
            check(helper, studio.transmitter() == null, "which isn't a transmitter yet");
            check(helper, Cabling.connect(helper.getLevel(), portAt(helper, upper, 0, robot, "out 1"),
                    port(helper, 0, transmitter, "Audio in")) == Cabling.Result.DONE, "robot voice into the transmitter");
            check(helper, tx.equals(studio.transmitter()), "so the station now feeds that transmitter");
            check(helper, Cabling.connect(helper.getLevel(), port(helper, 0, transmitter, "RF out"),
                    port(helper, 2, controller, "RF in")) == Cabling.Result.DONE, "transmitter to controller");
            check(helper, Cabling.connect(helper.getLevel(), port(helper, 2, controller, "Antenna"),
                    new Cabling.Base(helper.absolutePos(FOOT))) == Cabling.Result.DONE, "controller to the tower");
            var feed = Transmitter.feedOf(helper.getLevel(), studio.station());
            check(helper, !feed.antennas().isEmpty(), "the station goes on air");
            check(helper, feed.audio().stream().anyMatch(step -> step.item().equals(OpenChannel.id("robot_voice"))),
                    "through the robot voice: " + feed.audio());
            check(helper, Cabling.unplug(helper.getLevel(), portAt(helper, upper, 0, robot, "out 1")) == 1,
                    "unplugging the robot voice from the transmitter");
            check(helper, studio.transmitter() == null, "takes the station back off it");
            helper.succeed();
        });
    }
}

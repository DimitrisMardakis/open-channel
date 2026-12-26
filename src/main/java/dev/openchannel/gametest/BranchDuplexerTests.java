package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.draft.DraftPayloads;
import dev.openchannel.draft.DraftTower;
import dev.openchannel.rack.Cabling;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.modules.AntennaTunerModule;
import dev.openchannel.rack.modules.Diplexer;
import dev.openchannel.rack.modules.Duplexer;
import dev.openchannel.rack.modules.LandlineRack;
import dev.openchannel.rack.modules.ModuleRadio;
import dev.openchannel.rack.modules.Receiver;
import dev.openchannel.rack.modules.Transmitter;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaMatch;
import dev.openchannel.signal.AntennaRole;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.signal.TowerClash;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;
import static dev.openchannel.gametest.RebroadcastTests.CABINET;
import static dev.openchannel.gametest.RebroadcastTests.HEAR;
import static dev.openchannel.gametest.RebroadcastTests.LOWER;
import static dev.openchannel.gametest.RebroadcastTests.NEAR_FOOT;
import static dev.openchannel.gametest.RebroadcastTests.NEAR_LINE;
import static dev.openchannel.gametest.RebroadcastTests.SEND;
import static dev.openchannel.gametest.RebroadcastTests.TOP;
import static dev.openchannel.gametest.RebroadcastTests.UPPER;
import static dev.openchannel.gametest.RebroadcastTests.cable;
import static dev.openchannel.gametest.RebroadcastTests.port;
import static dev.openchannel.gametest.RebroadcastTests.rack;
import static dev.openchannel.gametest.RebroadcastTests.repeats;
import static dev.openchannel.gametest.RebroadcastTests.roleOf;
import static dev.openchannel.gametest.RebroadcastTests.translatorsHere;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BranchDuplexerTests {
    private static final BlockPos FILTERS = TOP.above(), SECOND = FILTERS.above();
    private static final Frequency AM = Frequency.ofHundredths(100), AM_NEAR = Frequency.ofHundredths(106);
    private static final SignalModel RADIO = SignalModel.physical(SignalModel.pathLossDb(256), 12.0, 40.0,
            BandPlan.DEFAULT, new SignalModel.Receiver(SignalModel.DEFAULT_TRANSMIT_POWER_DBM,
                    SignalModel.DEFAULT_NOISE_FIGURE_DB, SignalModel.DEFAULT_SENSITIVITY_DBM));

    private BranchDuplexerTests() {}

    private static void put(GameTestHelper helper, BlockPos at, ItemLike... modules) {
        RackBlockEntity rack = rack(helper, at);
        for (int i = 0; i < modules.length; i++) rack.insert(2 * i, new ItemStack(modules[i]));
    }

    private static void site(GameTestHelper helper) {
        RebroadcastTests.tower(helper, NEAR_FOOT);
        Checks.mainframe(helper, CABINET);
        put(helper, LOWER, ModItems.TRANSMITTER.get(), ModItems.RECEIVER.get());
        put(helper, UPPER, ModItems.DUPLEXER.get());
        put(helper, TOP, ModItems.TRANSMITTER.get(), ModItems.RECEIVER.get());
        put(helper, FILTERS, ModItems.DIPLEXER.get(), ModItems.WIDE_MATCH.get());
        put(helper, SECOND, ModItems.DUPLEXER.get());
        RebroadcastTests.nearLine(helper);
    }

    private static Cabling.ModulePort of(GameTestHelper helper, BlockPos at, int bay, ModuleBehaviour behaviour, String jack) {
        return port(helper, at, bay, behaviour, jack);
    }

    private static Cabling.ModulePort diplexer(GameTestHelper helper, String jack) {
        return of(helper, FILTERS, 0, Diplexer.behaviour(), jack);
    }

    private static Cabling.ModulePort match(GameTestHelper helper, String jack) {
        return of(helper, FILTERS, 2, AntennaTunerModule.behaviour(), jack);
    }

    private static Cabling.ModulePort landlineRack(GameTestHelper helper) {
        return of(helper, NEAR_LINE, 0, LandlineRack.behaviour(), "RF");
    }

    private static Cabling.ModulePort antennaJack(GameTestHelper helper, BlockPos duplexer) {
        return of(helper, duplexer, 0, Duplexer.behaviour(), "Antenna");
    }

    private static void tuned(GameTestHelper helper, BlockPos radios, Frequency send, Frequency hear) {
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(radios);
        ModuleRadio.stateOf(rack, 0).setFrequency(send);
        ModuleRadio.stateOf(rack, 2).setFrequency(hear);
    }

    private static void relay(GameTestHelper helper, BlockPos radios, BlockPos duplexer, Frequency send, Frequency hear) {
        tuned(helper, radios, send, hear);
        cable(helper, of(helper, radios, 0, Transmitter.behaviour(), "RF"),
                of(helper, duplexer, 0, Duplexer.behaviour(), "TX"), "transmitter into TX");
        cable(helper, of(helper, radios, 2, Receiver.behaviour(), "RF"),
                of(helper, duplexer, 0, Duplexer.behaviour(), "RX"), "receiver into RX");
        cable(helper, of(helper, radios, 2, Receiver.behaviour(), "Audio"),
                of(helper, radios, 0, Transmitter.behaviour(), "Audio"), "receiver into the transmitter");
    }

    private static void amStation(GameTestHelper helper, String branch) {
        tuned(helper, TOP, AM, AM_NEAR);
        cable(helper, of(helper, TOP, 0, Transmitter.behaviour(), "RF"), diplexer(helper, branch), "the AM station on " + branch);
    }

    private static Antenna antenna(GameTestHelper helper, AntennaStore store) {
        UUID id = store.idAt(helper.absolutePos(NEAR_FOOT));
        return store.antennas(helper.getLevel()).stream().filter(one -> one.id().equals(id)).findFirst().orElseThrow();
    }

    private static Antenna antenna(GameTestHelper helper) {
        return antenna(helper, AntennaStore.of(helper.getLevel()));
    }

    private static double gain(GameTestHelper helper, Frequency frequency) {
        Antenna tower = antenna(helper);
        return tower.gainDb(tower.tip().add(1000, 0, 0), RADIO, frequency);
    }

    private static Transmitter.Status status(GameTestHelper helper, BlockPos radios) {
        return RackModuleStore.of(helper.getLevel()).routeOf(new ModuleNode.Id(helper.absolutePos(radios), 0)).status();
    }

    private static TowerClash clash(GameTestHelper helper) {
        return Checks.reading(helper, NEAR_LINE).clash();
    }

    private static String said(GameTestHelper helper) {
        return Checks.reading(helper, NEAR_LINE).lines(1).get(1).getString();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void anFmRelayAndAnAmStationShareATower(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            for (String branch : List.of("A", "B")) {
                String other = branch.equals("A") ? "B" : "A";
                double fmSends = gain(helper, SEND), fmHears = gain(helper, HEAR), am = gain(helper, AM);
                relay(helper, LOWER, UPPER, SEND, HEAR);
                amStation(helper, other);
                cable(helper, antennaJack(helper, UPPER), diplexer(helper, branch), "the duplexer on " + branch);
                check(helper, !repeats(helper), "without the tower nothing is repeated");
                cable(helper, diplexer(helper, "Common"), landlineRack(helper), "diplexer to the landline rack");

                check(helper, status(helper, LOWER) == Transmitter.Status.ON_AIR
                        && status(helper, TOP) == Transmitter.Status.ON_AIR && clash(helper) == TowerClash.NONE,
                        "both are on air: " + status(helper, LOWER) + ", " + status(helper, TOP) + ", " + clash(helper));
                check(helper, roleOf(helper, NEAR_FOOT) == AntennaRole.BOTH && translatorsHere(helper).size() == 1
                        && repeats(helper), "and the relay repeats on the same tower");
                Antenna tower = antenna(helper);
                check(helper, tower.diplexed() && !tower.duplexed() && tower.frequencies().equals(Set.of(SEND, HEAR, AM)),
                        "the tower knows all three: " + tower.frequencies());
                check(helper, Math.abs(fmSends - gain(helper, SEND) - 1.5) < 1e-9
                        && Math.abs(fmHears - gain(helper, HEAR) - 1.5) < 1e-9, "the relay pays 1.5 dB each way");
                check(helper, Math.abs(am - gain(helper, AM)) < 1e-9, "the AM station pays nothing for it");
                check(helper, said(helper).endsWith("duplexer on " + branch + ", 1.5 dB lost"), "the rack says so: " + said(helper));

                tuned(helper, LOWER, SEND, SEND);
                check(helper, clash(helper) == TowerClash.TOO_CLOSE && !repeats(helper)
                        && status(helper, LOWER) == Transmitter.Status.ON_AIR && status(helper, TOP) == Transmitter.Status.ON_AIR,
                        "on one frequency only the receiver is deaf: " + clash(helper));
                tuned(helper, LOWER, SEND, HEAR);
                check(helper, repeats(helper), "and it hears again");

                for (Cabling.Plug plug : List.of(diplexer(helper, "Common"), diplexer(helper, "A"), diplexer(helper, "B"),
                        of(helper, UPPER, 0, Duplexer.behaviour(), "TX"), of(helper, UPPER, 0, Duplexer.behaviour(), "RX"),
                        of(helper, LOWER, 0, Transmitter.behaviour(), "Audio"))) {
                    check(helper, Cabling.unplug(helper.getLevel(), plug) == 1, "unplugged");
                }
                check(helper, AntennaStore.of(helper.getLevel()).branchesAt(helper.absolutePos(NEAR_FOOT)).isEmpty()
                        && Math.abs(fmSends - gain(helper, SEND)) < 1e-9, "the tower is as it was");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void twoRelaysShareATower(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            double fm = gain(helper, SEND), am = gain(helper, AM);
            relay(helper, LOWER, UPPER, SEND, HEAR);
            relay(helper, TOP, SECOND, AM, AM_NEAR);
            cable(helper, antennaJack(helper, UPPER), diplexer(helper, "A"), "FM on A");
            cable(helper, antennaJack(helper, SECOND), diplexer(helper, "B"), "AM on B");
            cable(helper, diplexer(helper, "Common"), landlineRack(helper), "diplexer to the landline rack");
            check(helper, translatorsHere(helper).size() == 2 && repeats(helper) && clash(helper) == TowerClash.NONE,
                    "an AM and an FM relay on one tower: " + translatorsHere(helper));
            check(helper, Math.abs(fm - gain(helper, SEND) - 1.5) < 1e-9 && Math.abs(am - gain(helper, AM) - 1.5) < 1e-9,
                    "each pays for its own duplexer only");
            check(helper, said(helper).endsWith("duplexers on A and B, 1.5 dB lost each"), "the rack says so: " + said(helper));
            tuned(helper, TOP, AM, Frequency.ofHundredths(101));
            check(helper, translatorsHere(helper).size() == 1 && repeats(helper) && clash(helper) == TowerClash.TOO_CLOSE,
                    "a deaf AM receiver leaves the FM relay alone");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aMatchOnABranchFollowsTheDuplexersTransmitter(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            relay(helper, TOP, SECOND, AM, AM_NEAR);
            cable(helper, antennaJack(helper, SECOND), match(helper, "Line"), "duplexer into the match");
            cable(helper, match(helper, "Antenna"), diplexer(helper, "B"), "match on B");
            cable(helper, diplexer(helper, "Common"), landlineRack(helper), "diplexer to the landline rack");
            Checks.tune(helper, FILTERS, 2);
            Antenna.Branch branch = antenna(helper).branches().getLast();
            check(helper, branch.equals(new Antenna.Branch(AntennaMatch.WIDE, AM, 0, Set.of(AM, AM_NEAR), true)),
                    "TUNE takes the transmitter's frequency: " + branch);
            check(helper, antenna(helper).passes(AM) && antenna(helper).passes(AM_NEAR)
                    && translatorsHere(helper).size() == 1, "and both get through it");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aDuplexerOnABranchSurvivesASaveAndThePacket(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            relay(helper, LOWER, UPPER, SEND, HEAR);
            amStation(helper, "B");
            cable(helper, antennaJack(helper, UPPER), diplexer(helper, "A"), "the duplexer on A");
            cable(helper, diplexer(helper, "Common"), landlineRack(helper), "diplexer to the landline rack");
            BlockPos foot = helper.absolutePos(NEAR_FOOT);
            var registries = helper.getLevel().registryAccess();
            List<Antenna.Branch> expected = List.of(new Antenna.Branch(AntennaMatch.NONE, SEND, 0, Set.of(SEND, HEAR), true),
                    new Antenna.Branch(AntennaMatch.NONE, AM));
            RackModuleStore racks = RackModuleStore.of(helper.getLevel());
            RackModuleStore back = RackModuleStore.load(racks.save(new CompoundTag(), registries), registries);
            check(helper, back.feedOf(foot).equals(racks.feedOf(foot)) && back.feedOf(foot).branches().equals(expected),
                    "the cables come back: " + back.feedOf(foot));
            AntennaStore loaded = AntennaStore.load(AntennaStore.of(helper.getLevel())
                    .save(new CompoundTag(), registries), registries);
            check(helper, loaded.branchesAt(foot).equals(expected) && antenna(helper, loaded).branches().equals(expected),
                    "and so do the branches: " + loaded.branchesAt(foot));

            var buffer = Unpooled.buffer();
            DraftTower tower = new DraftTower(antenna(helper), List.of(SEND, AM), List.of(HEAR));
            DraftPayloads.Towers.STREAM_CODEC.encode(buffer, new DraftPayloads.Towers(foot, List.of(tower)));
            DraftTower shown = DraftPayloads.Towers.STREAM_CODEC.decode(buffer).towers().getFirst();
            check(helper, shown.antenna().branches().equals(expected) && !buffer.isReadable(),
                    "the drafting table hears of it: " + shown.antenna().branches());
            helper.succeed();
        });
    }
}

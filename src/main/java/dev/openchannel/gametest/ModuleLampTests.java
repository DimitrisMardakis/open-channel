package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.Cabling;
import dev.openchannel.rack.JackState;
import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.RackModuleItem;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.modules.ModuleRadio;
import dev.openchannel.radio.Frequency;
import dev.openchannel.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.ItemLike;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.openchannel.gametest.Checks.check;
import static dev.openchannel.gametest.Checks.port;
import static dev.openchannel.gametest.RebroadcastTests.CABINET;
import static dev.openchannel.gametest.RebroadcastTests.LOWER;
import static dev.openchannel.gametest.RebroadcastTests.NEAR_FOOT;
import static dev.openchannel.gametest.RebroadcastTests.NEAR_LINE;
import static dev.openchannel.gametest.RebroadcastTests.TOP;
import static dev.openchannel.gametest.RebroadcastTests.UPPER;
import static dev.openchannel.gametest.RebroadcastTests.cable;
import static dev.openchannel.gametest.RebroadcastTests.rack;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ModuleLampTests {
    private static final BlockPos SPARE = TOP.above();
    private static final int FM = 9830, FM_NEXT = 9890, FM_THIRD = 9950, FM_FOURTH = 10010, AM = 100;

    private ModuleLampTests() {}

    private static void station(GameTestHelper helper, ItemLike shared, ItemLike... radios) {
        RebroadcastTests.tower(helper, NEAR_FOOT);
        Checks.mainframe(helper, CABINET);
        rack(helper, UPPER).insert(0, new ItemStack(shared));
        for (int i = 0; i < radios.length; i++) {
            BlockPos at = i < 2 ? LOWER : TOP;
            RackBlockEntity rack = i % 2 == 0 ? rack(helper, at) : (RackBlockEntity) helper.getBlockEntity(at);
            rack.insert(i % 2 * 2, new ItemStack(radios[i]));
        }
        RebroadcastTests.nearLine(helper);
    }

    private static void set(GameTestHelper helper, int radio, int hundredths, boolean on) {
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(radio < 2 ? LOWER : TOP);
        ModuleRadio.stateOf(rack, radio % 2 * 2).setFrequency(Frequency.ofHundredths(hundredths));
        ModuleRadio.stateOf(rack, radio % 2 * 2).setOn(on);
    }

    private static Cabling.ModulePort rf(GameTestHelper helper, int radio) {
        return port(helper, radio < 2 ? LOWER : TOP, radio % 2 * 2, "RF");
    }

    private static void shows(GameTestHelper helper, BlockPos at, String wanted, String when) {
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(at);
        rack.refreshPanels();
        StringBuilder lit = new StringBuilder();
        for (Lamp lamp : ((RackModuleItem) rack.moduleAt(0).getItem()).behaviour().lamps()) {
            Lamp.Color color = lamp.glow().of(rack.moduleAt(0), rack.statusOf(0));
            if (color == null) continue;
            if (!lit.isEmpty()) lit.append(", ");
            lit.append(lamp.name()).append(' ').append(color);
        }
        check(helper, wanted.contentEquals(lit), when + ": [" + wanted + "], not [" + lit + "]");
    }

    private static void costs(GameTestHelper helper, int db, int used) {
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(UPPER);
        rack.refreshPanels();
        var gauge = ((RackModuleItem) rack.moduleAt(0).getItem()).behaviour().gauges().getFirst();
        double needle = gauge.fraction(rack.moduleAt(0), rack.statusOf(0));
        String says = gauge.describe(rack.moduleAt(0), rack.statusOf(0)).getString();
        check(helper, needle == db / 6.0 && says.equals("Loss: " + db + " dB, " + used + " of 4 inputs in use"),
                db + " dB with " + used + " inputs, not " + needle + " and '" + says + "'");
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aCombinerShowsItsInputsAndWhatTheyCost(GameTestHelper helper) {
        ItemLike radio = ModItems.TRANSMITTER.get();
        station(helper, ModItems.COMBINER.get(), radio, radio, radio, radio);
        helper.runAfterDelay(10, () -> {
            int[] apart = {FM, FM_NEXT, FM_THIRD, FM_FOURTH};
            for (int i = 0; i < 4; i++) set(helper, i, apart[i], true);
            shows(helper, UPPER, "", "nothing plugged in");
            costs(helper, 0, 0);
            cable(helper, rf(helper, 0), port(helper, UPPER, 0, "In 1"), "the first");
            shows(helper, UPPER, "In 1 GREEN", "one input is free");
            costs(helper, 0, 1);
            cable(helper, rf(helper, 1), port(helper, UPPER, 0, "In 2"), "the second");
            shows(helper, UPPER, "In 1 GREEN, In 2 GREEN", "two inputs");
            costs(helper, 3, 2);
            cable(helper, rf(helper, 2), port(helper, UPPER, 0, "In 3"), "the third");
            shows(helper, UPPER, "In 1 GREEN, In 2 GREEN, In 3 GREEN", "three inputs");
            costs(helper, 6, 3);
            cable(helper, rf(helper, 3), port(helper, UPPER, 0, "In 4"), "the fourth");
            shows(helper, UPPER, "In 1 GREEN, In 2 GREEN, In 3 GREEN, In 4 GREEN", "four inputs");
            costs(helper, 6, 4);
            set(helper, 3, FM, true);
            shows(helper, UPPER, "In 1 GREEN, In 2 GREEN, In 3 GREEN, In 4 RED", "the last on the first's channel");
            costs(helper, 6, 4);
            set(helper, 0, FM, false);
            shows(helper, UPPER, "In 2 GREEN, In 3 GREEN, In 4 GREEN", "one that is off is dark but still costs");
            costs(helper, 6, 4);
            for (int i = 1; i < 4; i++) {
                check(helper, Cabling.unplug(helper.getLevel(), port(helper, UPPER, 0, "In " + (i + 1))) == 1, "unplugged");
            }
            shows(helper, UPPER, "", "only the one that is off is left");
            costs(helper, 0, 1);
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aDiplexerLightsTheSideThatLoses(GameTestHelper helper) {
        station(helper, ModItems.DIPLEXER.get(), ModItems.TRANSMITTER.get(), ModItems.RECEIVER.get(), ModItems.TRANSMITTER.get());
        helper.runAfterDelay(10, () -> {
            set(helper, 0, FM, true);
            set(helper, 1, AM, true);
            set(helper, 2, FM_NEXT, true);
            Cabling.ModulePort a = port(helper, UPPER, 0, "A"), b = port(helper, UPPER, 0, "B");
            shows(helper, UPPER, "", "nothing plugged in");
            cable(helper, rf(helper, 0), a, "a transmitter on A");
            cable(helper, rf(helper, 1), b, "a receiver on B");
            shows(helper, UPPER, "", "AM and FM fit, also with no tower on it");
            set(helper, 1, FM_NEXT, true);
            shows(helper, UPPER, "B RED", "the receiver on B is deaf");
            set(helper, 1, FM_NEXT, false);
            shows(helper, UPPER, "", "not when it is off");
            set(helper, 1, FM_NEXT, true);
            Cabling.unplug(helper.getLevel(), a);
            Cabling.unplug(helper.getLevel(), b);
            cable(helper, rf(helper, 0), b, "the transmitter on B");
            cable(helper, rf(helper, 1), a, "the receiver on A");
            shows(helper, UPPER, "A RED", "the receiver on A is deaf");
            Cabling.unplug(helper.getLevel(), a);
            cable(helper, rf(helper, 2), a, "another transmitter on A");
            shows(helper, UPPER, "B RED", "of two transmitters B goes off air");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aDuplexerSaysWhenItsReceiverIsDeaf(GameTestHelper helper) {
        station(helper, ModItems.DUPLEXER.get(), ModItems.TRANSMITTER.get(), ModItems.RECEIVER.get());
        helper.runAfterDelay(10, () -> {
            set(helper, 0, FM, true);
            set(helper, 1, FM, true);
            cable(helper, rf(helper, 0), port(helper, UPPER, 0, "TX"), "a transmitter");
            shows(helper, UPPER, "", "one radio can't clash");
            cable(helper, rf(helper, 1), port(helper, UPPER, 0, "RX"), "a receiver");
            shows(helper, UPPER, "Fault RED", "on the same frequency");
            set(helper, 1, FM_NEXT, true);
            shows(helper, UPPER, "", "three channels apart");
            set(helper, 1, AM, true);
            shows(helper, UPPER, "Fault RED", "too far apart for a duplexer");
            set(helper, 0, FM, false);
            shows(helper, UPPER, "", "with the transmitter off nothing is in the way");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aFaultShowsOnTheModuleThatCausesIt(GameTestHelper helper) {
        ItemLike radio = ModItems.TRANSMITTER.get();
        station(helper, ModItems.COMBINER.get(), radio, radio, radio);
        rack(helper, SPARE).insert(0, new ItemStack(ModItems.DIPLEXER.get()));
        helper.runAfterDelay(10, () -> {
            set(helper, 0, FM, true);
            set(helper, 1, FM, true);
            set(helper, 2, AM, true);
            cable(helper, rf(helper, 0), port(helper, UPPER, 0, "In 1"), "one");
            cable(helper, rf(helper, 1), port(helper, UPPER, 0, "In 2"), "two");
            cable(helper, port(helper, UPPER, 0, "Antenna"), port(helper, SPARE, 0, "B"), "the combiner on B");
            cable(helper, rf(helper, 2), port(helper, SPARE, 0, "A"), "an AM transmitter on A");
            shows(helper, UPPER, "In 1 GREEN, In 2 RED", "the same channel is the combiner's fault");
            costs(helper, 3, 2);
            shows(helper, SPARE, "", "and not the diplexer's");
            set(helper, 1, FM_THIRD, true);
            set(helper, 2, FM_FOURTH, true);
            shows(helper, UPPER, "In 1 GREEN, In 2 GREEN", "two channels are fine for the combiner");
            costs(helper, 3, 2);
            shows(helper, SPARE, "B RED", "FM on both sides is the diplexer's");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aDuplexerOnABranchKeepsItsFaultToItself(GameTestHelper helper) {
        station(helper, ModItems.DUPLEXER.get(), ModItems.TRANSMITTER.get(), ModItems.RECEIVER.get(), ModItems.TRANSMITTER.get());
        rack(helper, SPARE).insert(0, new ItemStack(ModItems.DIPLEXER.get()));
        helper.runAfterDelay(10, () -> {
            set(helper, 0, FM, true);
            set(helper, 1, FM, true);
            set(helper, 2, AM, true);
            cable(helper, rf(helper, 0), port(helper, UPPER, 0, "TX"), "the relay's transmitter");
            cable(helper, rf(helper, 1), port(helper, UPPER, 0, "RX"), "and its receiver");
            cable(helper, port(helper, UPPER, 0, "Antenna"), port(helper, SPARE, 0, "B"), "the duplexer on B");
            cable(helper, rf(helper, 2), port(helper, SPARE, 0, "A"), "an AM transmitter on A");
            shows(helper, UPPER, "Fault RED", "one frequency for both is the duplexer's fault");
            shows(helper, SPARE, "", "and not the diplexer's");
            set(helper, 1, FM_NEXT, true);
            shows(helper, UPPER, "", "three channels apart is fine");
            shows(helper, SPARE, "", "for both");
            set(helper, 2, FM_FOURTH, true);
            shows(helper, UPPER, "", "FM on both branches is no fault of the duplexer");
            shows(helper, SPARE, "B RED", "but of the diplexer");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aRackWithoutAMainframeKeepsItsLamps(GameTestHelper helper) {
        ItemLike radio = ModItems.TRANSMITTER.get();
        station(helper, ModItems.COMBINER.get(), radio, radio);
        helper.runAfterDelay(10, () -> {
            set(helper, 0, FM, true);
            cable(helper, rf(helper, 0), port(helper, UPPER, 0, "In 1"), "one");
            shows(helper, UPPER, "In 1 GREEN", "with a mainframe");
            costs(helper, 0, 1);
            helper.setBlock(CABINET, Blocks.AIR);
            helper.runAfterDelay(5, () -> {
                shows(helper, UPPER, "In 1 GREEN", "without one");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void jackStatesFitInOneByteAndAreReadOncePerChange(GameTestHelper helper) {
        List<JackState> all = List.of(JackState.values());
        for (int packed = 0; packed < 256; packed++) {
            int of = packed;
            List<JackState> jacks = java.util.stream.IntStream.range(0, 4).mapToObj(jack -> JackState.at(of, jack)).toList();
            check(helper, JackState.pack(jacks) == packed && all.containsAll(jacks), packed + " comes back: " + jacks);
        }
        ItemLike radio = ModItems.TRANSMITTER.get();
        station(helper, ModItems.COMBINER.get(), radio, radio);
        helper.runAfterDelay(10, () -> {
            RackModuleStore store = RackModuleStore.of(helper.getLevel());
            ModuleNode.Id combiner = new ModuleNode.Id(helper.absolutePos(UPPER), 0);
            List<JackState> first = store.jacksOf(combiner);
            check(helper, first.size() == 4 && first == store.jacksOf(combiner), "nothing changed, so nothing is worked out again");
            cable(helper, rf(helper, 0), port(helper, UPPER, 0, "In 1"), "one");
            check(helper, store.jacksOf(combiner).getFirst() == JackState.ON, "a cable changes it");
            check(helper, store.jacksOf(new ModuleNode.Id(helper.absolutePos(LOWER), 0)).isEmpty()
                    && store.jacksOf(new ModuleNode.Id(helper.absolutePos(NEAR_LINE), 0)).isEmpty()
                    && store.jacksOf(new ModuleNode.Id(helper.absolutePos(SPARE), 0)).isEmpty(), "other modules have none");
            helper.succeed();
        });
    }
}

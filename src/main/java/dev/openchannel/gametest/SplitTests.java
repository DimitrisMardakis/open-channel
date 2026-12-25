package dev.openchannel.gametest;

import com.mojang.serialization.JsonOps;
import dev.openchannel.OpenChannel;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.item.HandheldRadioItem;
import dev.openchannel.item.RadioStatus;
import dev.openchannel.network.RadioPayloads;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.SiteCircuits;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.CarriedRadio;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.HandheldFront;
import dev.openchannel.radio.RadioCommands;
import dev.openchannel.radio.RadioCommands.Result;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.radio.RadioNetwork.RadioDevice;
import dev.openchannel.radio.RadioPresets;
import dev.openchannel.radio.RadioTarget;
import dev.openchannel.radio.Split;
import dev.openchannel.registry.ModDataComponents;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.PathLosses;
import dev.openchannel.signal.Relay;
import dev.openchannel.signal.SignalModel;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SplitTests {
    private static final Frequency LISTEN = Frequency.ofHundredths(10110);
    private static final Frequency SEND = Frequency.ofHundredths(9835);
    private static final SignalModel MODEL = SignalModel.forRange(256, 12);

    private record Carried(Player player, ItemStack radio, RadioTarget id) {
        Result use(String control, int steps) {
            for (int i = 0; i < HandheldFront.CONTROLS.size(); i++) {
                if (HandheldFront.CONTROLS.get(i).name().equals(control)) return RadioCommands.useControl(player, id, i, steps);
            }
            throw new IllegalArgumentException(control);
        }

        int listens() {
            return HandheldRadioItem.frequency(radio).hundredths();
        }

        int sends() {
            return HandheldRadioItem.sendFrequency(radio).hundredths();
        }

        Split.Side side() {
            return HandheldRadioItem.split(radio).side();
        }

        List<RadioDevice> devices() {
            return RadioNetwork.devicesOf(player, OpenChannelConfig.bandOrDefault());
        }
    }

    private static Carried carried(GameTestHelper helper, double x) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(x, 64, 0);
        ItemStack radio = new ItemStack(ModItems.HANDHELD_RADIO.get());
        UUID id = UUID.randomUUID();
        radio.set(ModDataComponents.FREQUENCY.get(), LISTEN);
        radio.set(ModDataComponents.RADIO_ID.get(), id);
        radio.set(ModDataComponents.RADIO_ON.get(), true);
        player.getInventory().setItem(3, radio);
        return new Carried(player, radio, new RadioTarget.Carried(id));
    }

    private static Carried split(GameTestHelper helper, double x) {
        Carried c = carried(helper, x);
        c.use("Split", 1);
        RadioCommands.setFrequency(c.player(), c.id(), true, SEND, OpenChannelConfig.bandOrDefault());
        return c;
    }

    private static boolean hears(Carried talker, Carried listener, Map<net.minecraft.resources.ResourceKey<Level>, Relay> relays) {
        List<RadioDevice> all = new ArrayList<>(talker.devices());
        if (listener != talker) all.addAll(listener.devices());
        return RadioNetwork.Snapshot.of(all, List.of(), MODEL).withRelays(relays).linksOf(talker.player().getUUID()).stream()
                .anyMatch(link -> listener.player().getUUID().equals(link.receiver().holder()));
    }

    @GameTest(template = "empty")
    public static void theSwitchChoosesWhatTheKnobsTune(GameTestHelper helper) {
        Carried c = carried(helper, 0);
        check(helper, c.side() == Split.Side.BOTH && c.sends() == LISTEN.hundredths(), "a radio starts on one frequency");
        check(helper, c.use("Split", 1) == Result.OK && c.side() == Split.Side.SEND, "one to the right is TX");
        check(helper, c.use("Split", 1) == Result.INVALID && c.side() == Split.Side.SEND, "and there it ends");
        check(helper, c.sends() == LISTEN.hundredths(), "it starts where the radio was");
        c.use("Tune", -2);
        check(helper, c.sends() == 9910 && c.listens() == 10110, "on TX the knobs tune the talk frequency: " + c.sends());
        c.use("Split", -2);
        c.use("Fine", 5);
        check(helper, c.side() == Split.Side.LISTEN && c.sends() == 9910 && c.listens() == 10115, "on RX the other one: " + c.listens());
        BandPlan.Band was = BandPlan.DEFAULT.band(HandheldRadioItem.sendFrequency(c.radio()));
        c.use("Split", 2);
        c.use("Band", 1);
        check(helper, BandPlan.DEFAULT.band(HandheldRadioItem.sendFrequency(c.radio())) != was && c.listens() == 10115, "BAND too");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void bothKeepsTheTalkFrequency(GameTestHelper helper) {
        Carried c = split(helper, 0);
        c.use("Split", -1);
        check(helper, c.side() == Split.Side.BOTH && c.sends() == LISTEN.hundredths(), "on BOTH it talks where it listens");
        c.use("Fine", 1);
        c.use("Split", 1);
        check(helper, c.sends() == SEND.hundredths() && c.listens() == LISTEN.hundredths() + 1, "and TX brings the talk frequency back");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aSplitRadioIsTwoHalvesOnTheNetwork(GameTestHelper helper) {
        Carried plain = carried(helper, 0), c = split(helper, 10);
        List<RadioDevice> one = plain.devices(), two = c.devices();
        check(helper, one.size() == 1 && one.getFirst().transmits() && one.getFirst().receives(), "without Split nothing changes");
        check(helper, two.size() == 2 && !two.get(0).id().equals(two.get(1).id()), "with it there are two, with their own ids");
        check(helper, two.get(0).receives() && !two.get(0).transmits() && two.get(0).frequency().equals(LISTEN), "one only listens");
        check(helper, two.get(1).transmits() && !two.get(1).receives() && two.get(1).frequency().equals(SEND), "one only sends");
        check(helper, c.devices().get(1).id().equals(two.get(1).id()), "and the ids stay the same");
        RadioCommands.setFrequency(c.player(), c.id(), true, LISTEN, OpenChannelConfig.bandOrDefault());
        check(helper, c.devices().size() == 1, "twice the same frequency is one radio");
        c.use("Power", 1);
        check(helper, c.devices().isEmpty(), "switched off it is gone");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void splitRadiosHearWhatTheyListenTo(GameTestHelper helper) {
        Carried a = split(helper, 0), b = split(helper, 10), onListen = carried(helper, 20), onSend = carried(helper, 30);
        onSend.radio().set(ModDataComponents.FREQUENCY.get(), SEND);
        check(helper, hears(a, onSend, Map.of()) && !hears(a, onListen, Map.of()), "it is heard on its talk frequency only");
        check(helper, hears(onListen, a, Map.of()) && !hears(onSend, a, Map.of()), "and hears its listen frequency only");
        check(helper, !hears(a, b, Map.of()) && !hears(a, a, Map.of()), "two of them need a repeater, and nobody hears themselves");
        a.use("Split", -1);
        check(helper, hears(a, b, Map.of()), "on BOTH it reaches the other one without");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void twoSplitRadiosTalkThroughOneRepeater(GameTestHelper helper) {
        UUID site = UUID.randomUUID();
        Antenna in = Checks.fmMast(UUID.randomUUID(), Level.OVERWORLD, new Vec3(0, 64, 0), 32, Set.of(LISTEN, SEND), true,
                Feeder.HARDLINE).cabledTo(site, Feeder.HARDLINE, 4);
        Antenna out = Checks.fmMast(UUID.randomUUID(), Level.OVERWORLD, new Vec3(60, 64, 0), 32, Set.of(LISTEN, SEND), true,
                Feeder.HARDLINE).cabledTo(site, Feeder.HARDLINE, 4);
        SiteCircuits.Translator repeater = new SiteCircuits.Translator(site, new ModuleNode.Id(BlockPos.ZERO, 0), SEND, in.id(),
                new ModuleNode.Id(BlockPos.ZERO, 2), LISTEN, out.id());
        Map<net.minecraft.resources.ResourceKey<Level>, Relay> relays = Map.of(Level.OVERWORLD,
                new Relay(List.of(in, out), Level.OVERWORLD, MODEL, PathLosses.NONE, Relay.Settings.DEFAULTS)
                        .withCircuits(new SiteCircuits(Map.of(), Map.of(), List.of(repeater))));
        Carried a = split(helper, -40), b = split(helper, 80);
        check(helper, hears(a, b, relays) && hears(b, a, relays), "both ways, with one radio each");
        check(helper, !hears(a, a, relays), "without hearing yourself come back");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aPresetKeepsBothFrequencies(GameTestHelper helper) {
        Carried c = split(helper, 0);
        c.use("Preset 2", 1);
        check(helper, c.listens() == LISTEN.hundredths() && c.sends() == SEND.hundredths(), "an empty one starts where the radio is");
        c.use("Split", -1);
        c.use("Tune", -3);
        c.use("Preset 1", 1);
        check(helper, c.side() == Split.Side.SEND && c.listens() == LISTEN.hundredths() && c.sends() == SEND.hundredths(),
                "preset 1 brings back both and the switch");
        c.use("Preset 2", 1);
        check(helper, c.side() == Split.Side.BOTH && c.listens() == 9810 && c.sends() == 9810, "and preset 2 its one: " + c.listens());
        RadioCommands.nextPreset(c.player(), c.id(), OpenChannelConfig.bandOrDefault());
        check(helper, CarriedRadio.activePreset(c.radio()) == 0 && c.sends() == SEND.hundredths()
                && c.listens() == LISTEN.hundredths(), "the key does the same");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void presetsFromBeforeStayOnOneFrequency(GameTestHelper helper) {
        Carried c = carried(helper, 0);
        c.radio().set(ModDataComponents.PRESETS.get(), RadioPresets.EMPTY.with(0, LISTEN).with(1, SEND));
        c.use("Split", 1);
        c.use("Tune", 1);
        c.use("Preset 2", 1);
        check(helper, c.side() == Split.Side.BOTH && c.listens() == SEND.hundredths() && c.sends() == SEND.hundredths(),
                "an old preset is one frequency");
        c.use("Preset 1", 1);
        check(helper, c.side() == Split.Side.SEND && c.sends() == 10210, "the one that was split still is: " + c.sends());
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theWindowAndTheKeysKnowBoth(GameTestHelper helper) {
        var band = OpenChannelConfig.bandOrDefault();
        Carried c = carried(helper, 0);
        check(helper, RadioCommands.setFrequency(c.player(), c.id(), true, SEND, band) == Result.INVALID
                && c.sends() == LISTEN.hundredths(), "without Split there is no talk frequency to set");
        c.use("Split", 1);
        check(helper, RadioCommands.setFrequency(c.player(), c.id(), true, Frequency.ofHundredths(0), band) == Result.OUT_OF_BAND,
                "the band counts for it too");
        RadioCommands.setFrequency(c.player(), c.id(), true, SEND, band);
        RadioCommands.setFrequency(c.player(), c.id(), false, Frequency.ofHundredths(10120), band);
        check(helper, c.sends() == SEND.hundredths() && c.listens() == 10120, "each field sets its own");
        RadioCommands.step(c.player(), c.id(), 1, band);
        check(helper, c.sends() == SEND.hundredths() + 1 && c.listens() == 10120, "the keys follow the switch");
        Optional<Frequency> listen = Optional.of(LISTEN), send = Optional.of(Frequency.ofHundredths(9000));
        check(helper, RadioCommands.setPreset(c.player(), c.id(), 3, listen, Optional.of(Frequency.ofHundredths(0)), band)
                == Result.OUT_OF_BAND, "a preset is checked as well");
        RadioCommands.setPreset(c.player(), c.id(), 3, listen, send, band);
        check(helper, c.sends() == SEND.hundredths() + 1, "saving a preset doesn't tune");
        c.use("Preset 4", 1);
        check(helper, c.sends() == 9000 && c.listens() == LISTEN.hundredths(), "but it holds both");
        RadioCommands.setPreset(c.player(), c.id(), 3, Optional.empty(), band);
        check(helper, HandheldRadioItem.splitPresets(c.radio()).get(3).equals(Split.OFF), "clearing clears both");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void splitIsShownAndSaved(GameTestHelper helper) {
        Carried c = split(helper, 0);
        check(helper, HandheldRadioItem.shown(c.radio()).equals("RX FM 101.10 MHz, TX FM 98.35 MHz"), HandheldRadioItem.shown(c.radio()));
        var lines = RadioStatus.lines(c.radio(), true, false, 1f);
        check(helper, lines.size() == 3 && lines.get(0).getString().equals("RX FM 101.10 MHz  P1")
                && lines.get(1).getString().equals("TX FM 98.35 MHz") && lines.get(2).getString().equals("ON  TX"), "three lines: " + lines);

        var registries = helper.getLevel().registryAccess();
        ItemStack loaded = ItemStack.parse(registries, c.radio().save(registries)).orElseThrow();
        check(helper, ItemStack.matches(loaded, c.radio()), "it survives saving");
        var json = Split.CODEC.encodeStart(JsonOps.INSTANCE, new Split(Split.Side.SEND, Optional.empty())).getOrThrow();
        json.getAsJsonObject().addProperty("side", 99);
        check(helper, Split.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow().side() == Split.Side.SEND, "a wrong position is no crash");

        var buffer = Unpooled.buffer();
        RadioPayloads.SetFrequency tuned = new RadioPayloads.SetFrequency(c.id(), true, SEND);
        RadioPayloads.SetFrequency.STREAM_CODEC.encode(buffer, tuned);
        check(helper, RadioPayloads.SetFrequency.STREAM_CODEC.decode(buffer).equals(tuned), "the packet survives the way");
        RadioPayloads.SetPreset preset = new RadioPayloads.SetPreset(c.id(), 2, Optional.of(LISTEN), Optional.of(SEND));
        RadioPayloads.SetPreset.STREAM_CODEC.encode(buffer, preset);
        check(helper, RadioPayloads.SetPreset.STREAM_CODEC.decode(buffer).equals(preset), "so does the preset");
        Split.Presets.STREAM_CODEC.encode(buffer, HandheldRadioItem.splitPresets(c.radio()));
        check(helper, Split.Presets.STREAM_CODEC.decode(buffer).equals(HandheldRadioItem.splitPresets(c.radio())), "and all four");
        helper.succeed();
    }
}

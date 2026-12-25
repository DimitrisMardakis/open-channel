package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.item.HandheldRadioItem;
import dev.openchannel.network.RadioPayloads;
import dev.openchannel.rack.Control;
import dev.openchannel.rack.Controls;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.CarriedRadio;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.HandheldFront;
import dev.openchannel.radio.RadioCommands;
import dev.openchannel.radio.RadioCommands.Result;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.radio.RadioNetwork.Link;
import dev.openchannel.radio.RadioNetwork.RadioDevice;
import dev.openchannel.radio.RadioPresets;
import dev.openchannel.radio.RadioTarget;
import dev.openchannel.registry.ModDataComponents;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.SignalReports;
import dev.openchannel.voice.AudioRouting;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HandheldFrontTests {
    private static final Frequency F = Frequency.ofHundredths(9835);

    private record Carried(Player player, ItemStack radio, RadioTarget id) {
        Result use(String control, int steps) {
            return RadioCommands.useControl(player, id, index(control), steps);
        }

        int tuned() {
            return HandheldRadioItem.storedFrequency(radio).hundredths();
        }
    }

    private static int index(String name) {
        for (int i = 0; i < HandheldFront.CONTROLS.size(); i++) {
            if (HandheldFront.CONTROLS.get(i).name().equals(name)) return i;
        }
        throw new IllegalArgumentException(name);
    }

    private static Carried carried(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack radio = new ItemStack(ModItems.HANDHELD_RADIO.get());
        UUID id = UUID.randomUUID();
        radio.set(ModDataComponents.FREQUENCY.get(), F);
        radio.set(ModDataComponents.RADIO_ID.get(), id);
        player.getInventory().setItem(3, radio);
        return new Carried(player, radio, new RadioTarget.Carried(id));
    }

    @GameTest(template = "empty")
    public static void handheldControlsWork(GameTestHelper helper) {
        Carried c = carried(helper);
        check(helper, c.use("Power", 1) == Result.OK && HandheldRadioItem.isOn(c.radio()), "the switch turns it on");
        c.use("Power", 1);
        check(helper, !HandheldRadioItem.isOn(c.radio()), "and off again");
        c.use("Tune", 2);
        check(helper, c.tuned() == 10035, "two notches on TUNE are 2.00: " + c.tuned());
        c.use("Fine", -3);
        check(helper, c.tuned() == 10032, "three notches back on FINE are 0.03: " + c.tuned());
        BandPlan.Band was = BandPlan.DEFAULT.band(HandheldRadioItem.frequency(c.radio()));
        check(helper, c.use("Band", 1) == Result.OK && BandPlan.DEFAULT.band(HandheldRadioItem.frequency(c.radio())) != was,
                "BAND goes to another band");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void handheldControlsRefuseNonsense(GameTestHelper helper) {
        Carried c = carried(helper);
        check(helper, RadioCommands.useControl(c.player(), c.id(), -1, 1) == Result.INVALID, "no control before the first");
        check(helper, RadioCommands.useControl(c.player(), c.id(), HandheldFront.CONTROLS.size(), 1) == Result.INVALID,
                "nor after the last");
        check(helper, c.use("Tune", 0) == Result.INVALID, "zero steps do nothing");
        check(helper, c.use("Tune", Integer.MIN_VALUE) == Result.INVALID, "absurd steps are refused");
        check(helper, RadioCommands.useControl(c.player(), new RadioTarget.Carried(UUID.randomUUID()), 0, 1) == Result.RADIO_NOT_FOUND,
                "only a radio the player carries can be used");
        check(helper, c.tuned() == F.hundredths(), "and nothing changed");
        RadioPayloads.UseControl sent = new RadioPayloads.UseControl(c.id(), 4, -7);
        var buffer = Unpooled.buffer();
        RadioPayloads.UseControl.STREAM_CODEC.encode(buffer, sent);
        check(helper, RadioPayloads.UseControl.STREAM_CODEC.decode(buffer).equals(sent), "the packet survives the way");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void handheldPresetsSaveThemselves(GameTestHelper helper) {
        Carried c = carried(helper);
        c.use("Fine", 1);
        check(helper, CarriedRadio.activePreset(c.radio()) == 0
                && HandheldRadioItem.presets(c.radio()).get(0).equals(Optional.of(Frequency.ofHundredths(9836))), "tuning saves in preset 1");
        c.use("Preset 3", 1);
        check(helper, c.tuned() == 9836 && CarriedRadio.activePreset(c.radio()) == 2, "an empty preset starts where the radio is");
        c.use("Tune", 1);
        c.use("Preset 1", 1);
        check(helper, c.tuned() == 9836, "preset 1 is still there: " + c.tuned());
        c.use("Preset 3", 1);
        check(helper, c.tuned() == 9936, "and so is preset 3: " + c.tuned());
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void nextPresetPassesTwins(GameTestHelper helper) {
        Carried c = carried(helper);
        c.use("Fine", 1);
        c.use("Preset 2", 1);
        c.use("Preset 3", 1);
        c.use("Tune", 1);
        c.use("Preset 1", 1);
        for (int expected : new int[]{1, 2, 0}) {
            RadioCommands.nextPreset(c.player(), c.id(), OpenChannelConfig.bandOrDefault());
            check(helper, CarriedRadio.activePreset(c.radio()) == expected, "two presets on one frequency don't trap the key, at "
                    + CarriedRadio.activePreset(c.radio()) + " instead of " + expected);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void oldHandheldPresetsAreKept(GameTestHelper helper) {
        Carried c = carried(helper);
        RadioPresets old = RadioPresets.EMPTY.with(0, Frequency.ofHundredths(9000)).with(1, Frequency.ofHundredths(9100));
        c.radio().set(ModDataComponents.PRESETS.get(), old);
        c.use("Fine", 1);
        RadioPresets now = HandheldRadioItem.presets(c.radio());
        check(helper, now.get(0).equals(old.get(0)) && now.get(1).equals(old.get(1)), "a radio from before keeps its presets");
        check(helper, now.get(2).equals(Optional.of(Frequency.ofHundredths(9836))), "the free one takes the frequency");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void handheldVolumeStopsAtBothEnds(GameTestHelper helper) {
        Carried c = carried(helper);
        Control knob = HandheldFront.CONTROLS.get(index("Volume"));
        check(helper, CarriedRadio.volume(c.radio()) == 1f && c.use("Volume", 1) == Result.INVALID, "it starts full and can't go over");
        check(helper, c.use("Volume", -5) == Result.OK && CarriedRadio.volume(c.radio()) == 0.75f, "five notches down are 75%");
        check(helper, !knob.endless() && knob.fraction(Controls.valueOf(c.radio(), knob)) == 0.75, "the knob shows it");
        c.use("Volume", -100);
        check(helper, CarriedRadio.volume(c.radio()) == 0f, "zero is the lowest");
        check(helper, HandheldFront.CONTROLS.get(index("Tune")).endless(), "TUNE has no end");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void handheldVolumeReachesTheListener(GameTestHelper helper) {
        Carried c = carried(helper);
        c.use("Power", 1);
        c.use("Volume", -10);
        List<RadioDevice> mine = RadioNetwork.devicesOf(c.player(), OpenChannelConfig.bandOrDefault());
        check(helper, mine.size() == 1 && mine.getFirst().volume() == 0.5f, "the network knows the volume");
        check(helper, mine.getFirst().at(Vec3.ZERO).withCode(mine.getFirst().code()).volume() == 0.5f, "and copies keep it");

        UUID speaker = UUID.randomUUID(), listener = c.player().getUUID();
        RadioDevice from = new RadioDevice(UUID.randomUUID(), speaker, Level.OVERWORLD, Vec3.ZERO, F, true, true);
        RadioDevice half = new RadioDevice(UUID.randomUUID(), listener, Level.OVERWORLD, new Vec3(10, 0, 0), F, true, true, 0, Vec3.ZERO,
                from.code(), 0.5f);
        RadioDevice silent = new RadioDevice(UUID.randomUUID(), listener, Level.OVERWORLD, new Vec3(10, 0, 0), F, true, true, 0,
                Vec3.ZERO, from.code(), 0f);
        for (List<RadioDevice> order : List.of(List.of(from, half, silent), List.of(from, silent, half))) {
            AudioRouting.Plan plan = AudioRouting.plan(RadioNetwork.Snapshot.of(order, 100), speaker, 48);
            check(helper, plan.inEarVolume().get(listener) == 0.5f, "a silent radio doesn't mute the other one");
        }
        check(helper, Link.better(new Link(silent, 1f), new Link(half, 0.2f)).receiver() == half, "also when it hears better");

        SignalReports reports = new SignalReports();
        reports.report(listener, speaker, 1f, 0f, 0.5f, 0);
        check(helper, reports.collectUpdates(0).get(listener).getFirst().volume() == 50, "the client is told");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void everyHandheldControlCanBePointedAt(GameTestHelper helper) {
        Vec3 out = new Vec3(0, Math.sin(Math.toRadians(HandheldFront.TILT)), -Math.cos(Math.toRadians(HandheldFront.TILT))).scale(40);
        for (int i = 0; i < HandheldFront.CONTROLS.size(); i++) {
            Control control = HandheldFront.CONTROLS.get(i);
            List<Vec3> spots = !HandheldFront.onTop(i) ? List.of(Vec3.ZERO)
                    : List.of(new Vec3(0, control.size(), 0), new Vec3(0, control.size(), 0.9 * control.size()),
                    new Vec3(0, control.size() / 2, -0.9 * control.size()), new Vec3(0, 0, -1.2 * control.size()));
            for (Vec3 spot : spots) {
                Vec3 at = HandheldFront.where(i).add(spot);
                check(helper, HandheldFront.at(at.add(out), at.subtract(out)) == i, "pointing at " + control.name() + " " + spot);
            }
        }
        Vec3 speaker = HandheldFront.inFront(4, 11);
        for (int dial : new int[]{HandheldFront.LISTEN_DIAL, HandheldFront.SEND_DIAL}) {
            Vec3 at = HandheldFront.inFront(HandheldFront.DIAL_U,
                    dial == HandheldFront.SEND_DIAL ? HandheldFront.SEND_V : HandheldFront.LISTEN_V);
            check(helper, HandheldFront.dialAt(at.add(out), at.subtract(out)) == dial
                    && HandheldFront.at(at.add(out), at.subtract(out)) == HandheldFront.NOTHING, "the dials are no controls");
        }
        int split = index("Split");
        for (int position = 0; position < 3; position++) {
            Vec3 at = HandheldFront.where(split).add(-(position - 1) * Control.SELECTOR_TRAVEL, 0, 0);
            check(helper, HandheldFront.at(at.add(out), at.subtract(out)) == split
                    && HandheldFront.positionAt(split, at.add(out), at.subtract(out)) == position, "a click goes to position " + position);
        }
        check(helper, HandheldFront.at(speaker.add(out), speaker.subtract(out)) == HandheldFront.NOTHING
                && HandheldFront.dialAt(speaker.add(out), speaker.subtract(out)) == HandheldFront.NOTHING, "nor is the speaker");
        helper.succeed();
    }
}

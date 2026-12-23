package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.BlockRadioRegistry;
import dev.openchannel.block.RadioBlock;
import dev.openchannel.block.RadioBlockEntity;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.rack.Control;
import dev.openchannel.rack.Controls;
import dev.openchannel.rack.RackFace;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.FrequencyBand;
import dev.openchannel.radio.PlacedHearing;
import dev.openchannel.radio.RadioFront;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.radio.RadioNetwork.RadioDevice;
import dev.openchannel.radio.ScrambleCode;
import dev.openchannel.radio.ScrambleSeal;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.signal.SignalReports;
import dev.openchannel.signal.SignalStrength;
import dev.openchannel.voice.RadioAudio;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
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
public final class RadioFrontTests {
    private static final BlockPos RADIO = new BlockPos(1, 1, 1);
    private static final Frequency FM = Frequency.ofHundredths(9835);
    private static final Frequency OTHER_FM = Frequency.ofHundredths(8910);

    private RadioFrontTests() {}

    private static RadioBlockEntity place(GameTestHelper helper, Direction facing) {
        helper.setBlock(RADIO, ModBlocks.RADIO.get().defaultBlockState().setValue(RadioBlock.FACING, facing));
        return (RadioBlockEntity) helper.getBlockEntity(RADIO);
    }

    private static int indexOf(String name) {
        for (int i = 0; i < RadioFront.CONTROLS.size(); i++) {
            if (RadioFront.CONTROLS.get(i).name().equals(name)) return i;
        }
        throw new IllegalArgumentException(name);
    }

    private static boolean use(GameTestHelper helper, String name, int steps) {
        return Controls.use(helper.getLevel(), new Controls.Place(helper.absolutePos(RADIO), 0, indexOf(name)), steps, null);
    }

    private static String shown(GameTestHelper helper, String name) {
        return Controls.describe(Controls.find(helper.getLevel(),
                new Controls.Place(helper.absolutePos(RADIO), 0, indexOf(name))), 0).getString();
    }

    @GameTest(template = "empty")
    public static void everyControlIsWhereItIsDrawnInAllFourDirections(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(RADIO);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            RadioBlockEntity radio = place(helper, facing);
            var box = helper.getBlockState(RADIO).getShape(helper.getLevel(), pos).bounds().move(pos).inflate(1e-6);
            for (int i = 0; i < RadioFront.CONTROLS.size(); i++) {
                Control control = RadioFront.CONTROLS.get(i);
                Direction side = RadioFront.sideOf(radio, i);
                Vec3 point = RackFace.point(pos, side, control.u(), control.v(), RadioFront.OUT);
                check(helper, box.contains(point), control.name() + " sits on the case facing " + facing);
                check(helper, new Controls.Place(pos, 0, i).equals(Controls.at(helper.getLevel(), pos, side, point)),
                        control.name() + " is found where it is, facing " + facing);
                check(helper, control.u() - control.half() >= 2 && control.u() + control.half() <= 14
                        && control.v() - control.half() - control.rise() >= 9
                        && control.v() + control.half() + control.rise() <= 16, control.name() + " doesn't stick out of the case");
            }
            check(helper, Controls.at(helper.getLevel(), pos, facing.getClockWise(), pos.getCenter()) == null,
                    "nothing on the side");
            for (Direction face : Direction.Plane.VERTICAL) {
                Vec3 middle = pos.getCenter().relative(face, 0.5);
                check(helper, Controls.at(helper.getLevel(), pos, face, middle) == null, "nothing on the " + face + " side");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void noTwoControlsOverlap(GameTestHelper helper) {
        List<Control> all = RadioFront.CONTROLS;
        RadioBlockEntity radio = place(helper, Direction.NORTH);
        for (int i = 0; i < all.size(); i++) for (int j = i + 1; j < all.size(); j++) {
            if (RadioFront.sideOf(radio, i) != RadioFront.sideOf(radio, j)) continue;
            Control one = all.get(i), two = all.get(j);
            double wide = Math.abs(one.u() - two.u()) - one.half() - two.half();
            double tall = Math.abs(one.v() - two.v()) - one.half() - two.half()
                    - one.rise() - two.rise();
            check(helper, Math.max(wide, tall) >= 0, one.name() + " and " + two.name() + " overlap");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theFrontTunesAndSwitches(GameTestHelper helper) {
        RadioBlockEntity radio = place(helper, Direction.NORTH);
        FrequencyBand band = OpenChannelConfig.band();
        check(helper, band.contains(radio.frequency()), "a new radio starts inside the band: " + radio.frequency());
        radio.setFrequency(FM);
        check(helper, use(helper, "Fine", 3) && radio.frequency().equals(band.step(FM, 3)), "FINE goes channel by channel");
        check(helper, use(helper, "Fine", -3) && radio.frequency().equals(FM), "and back");
        check(helper, use(helper, "Tune", 1) && radio.frequency().equals(band.step(FM, 100)), "TUNE goes faster");
        use(helper, "Tune", Integer.MAX_VALUE);
        use(helper, "Fine", Integer.MIN_VALUE);
        check(helper, band.contains(radio.frequency()), "a made-up turn stays in the band");
        BandPlan.Band was = BandPlan.DEFAULT.band(FM);
        radio.setFrequency(FM);
        check(helper, use(helper, "Band", 1) && BandPlan.DEFAULT.band(radio.frequency()) != was, "BAND goes to another band");
        check(helper, use(helper, "Power", 1) && radio.isOn() && shown(helper, "Power").endsWith(
                net.minecraft.network.chat.Component.translatable("message.openchannel.control_on").getString()), "POWER on");
        check(helper, use(helper, "Power", 1) && !radio.isOn(), "and off");
        check(helper, !Controls.use(helper.getLevel(), new Controls.Place(helper.absolutePos(RADIO), 0, 99), 1, null)
                && !Controls.use(helper.getLevel(), new Controls.Place(helper.absolutePos(RADIO), 1, 0), 1, null)
                && !Controls.use(helper.getLevel(), new Controls.Place(helper.absolutePos(RADIO), 0, -1), 1, null),
                "a control that doesn't exist does nothing");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void whatYouTuneToIsSavedInTheActivePreset(GameTestHelper helper) {
        RadioBlockEntity radio = place(helper, Direction.NORTH);
        radio.setFrequency(FM);
        check(helper, radio.activePreset() == 0, "a new radio is on preset 1");
        check(helper, use(helper, "Preset 3", 1) && radio.frequency().equals(FM), "an empty preset starts where you were");
        radio.setFrequency(OTHER_FM);
        check(helper, use(helper, "Preset 1", 1) && radio.frequency().equals(FM), "preset 1 kept its own");
        check(helper, use(helper, "Preset 3", 1) && radio.frequency().equals(OTHER_FM), "and so did preset 3");
        check(helper, radio.presets().get(1).isEmpty() && radio.presets().get(3).isEmpty(), "the others are untouched");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theVolumeSliderStopsAtBothEnds(GameTestHelper helper) {
        RadioBlockEntity radio = place(helper, Direction.NORTH);
        Control slider = RadioFront.CONTROLS.get(indexOf("Volume"));
        check(helper, shown(helper, "Volume").endsWith("100%"), "a new radio is at full volume, like before");
        check(helper, !use(helper, "Volume", 1), "it doesn't go louder than that");
        check(helper, use(helper, "Volume", -8) && shown(helper, "Volume").endsWith("60%"), shown(helper, "Volume"));
        check(helper, use(helper, "Volume", Integer.MIN_VALUE) && radio.volumeSteps() == 0, "all the way down is 0");
        check(helper, slider.slidTo(slider.v() - 5) == RadioFront.VOLUME_STEPS && slider.slidTo(slider.v() + 5) == 0
                && slider.slidTo(slider.v()) == RadioFront.VOLUME_STEPS / 2.0, "up is loud, down is quiet");
        CompoundTag old = new CompoundTag();
        radio.loadCustomOnly(old, helper.getLevel().registryAccess());
        check(helper, radio.volumeSteps() == RadioFront.VOLUME_STEPS, "a radio from an older world is at full volume");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theVolumeReachesTheSound(GameTestHelper helper) {
        RadioBlockEntity radio = place(helper, Direction.NORTH);
        helper.runAfterDelay(1, () -> {
            use(helper, "Volume", -10);
            check(helper, BlockRadioRegistry.volumeOf(radio.radioId()) == 0.5f, "the voice thread sees the new volume");
            UUID listener = UUID.randomUUID(), channel = UUID.randomUUID();
            SignalReports reports = new SignalReports();
            reports.reportSpeaker(listener, channel, 1f, 0.5f, 0);
            check(helper, reports.collectUpdates(1).get(listener).getFirst().volume() == 50, "it goes to the listener");
            reports.reportSpeaker(listener, channel, 1f, 0.5f, 2);
            check(helper, reports.collectUpdates(3).isEmpty(), "but only when it changes");
            reports.reportSpeaker(listener, channel, 1f, 0.45f, 4);
            check(helper, reports.collectUpdates(5).get(listener).getFirst().volume() == 45, "one step is enough");

            check(helper, SignalStrength.nextVolume(channel).end() == 0f, "silent until the volume is known, never too loud");
            SignalStrength.set(channel, 1f);
            SignalStrength.setVolume(channel, 0.5f);
            SignalStrength.Frame frame = SignalStrength.nextVolume(channel);
            short[] out = RadioAudio.atVolume(new short[]{10000, -10000}, frame.start(), frame.end());
            check(helper, out[0] == 5000 && out[1] == -5000, "half the volume is half as loud: " + out[0]);
            SignalStrength.setVolume(channel, 0f);
            frame = SignalStrength.nextVolume(channel);
            check(helper, frame.end() > 0f && frame.end() < 0.5f, "it fades instead of clicking");
            helper.setBlock(RADIO, net.minecraft.world.level.block.Blocks.AIR);
            check(helper, BlockRadioRegistry.volumeOf(radio.radioId()) == 1f, "a broken radio is forgotten");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void theCodeWheelsAreOnlyReadFromBehind(GameTestHelper helper) {
        RadioBlockEntity radio = place(helper, Direction.NORTH);
        use(helper, "Code 1", 4);
        use(helper, "Code 4", -1);
        ScrambleCode code = ScrambleSeal.of(helper.getLevel().getServer()).open(radio.sealedCode());
        check(helper, code.digits().equals("4009"), "the wheels set the code: " + code.digits());

        var registries = helper.getLevel().registryAccess();
        RadioBlockEntity seen = new RadioBlockEntity(radio.getBlockPos(), radio.getBlockState());
        seen.loadCustomOnly(radio.getUpdateTag(registries), registries);
        check(helper, seen.shownCode().isNone() && new ScrambleSeal().open(seen.sealedCode()).isNone(),
                "the code itself never goes out with the block");

        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos pos = radio.getBlockPos();
        Vec3 front = RackFace.point(pos, Direction.NORTH, 8, 11, 0.6), behind = RackFace.point(pos, Direction.SOUTH, 8, 11, 0.6);
        check(helper, radio.showsCodeTo(helper.getLevel(), behind, player), "from behind it can be read");
        check(helper, !radio.showsCodeTo(helper.getLevel(), front, player), "from the front it can't");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theLampIsGreenWhenHeardAndRedWithTheWrongCode(GameTestHelper helper) {
        UUID speaker = UUID.randomUUID(), open = UUID.randomUUID(), wrong = UUID.randomUUID(), elsewhere = UUID.randomUUID();
        ScrambleCode ours = new ScrambleCode(1234);
        var snapshot = RadioNetwork.Snapshot.of(List.of(
                new RadioDevice(UUID.randomUUID(), speaker, Level.OVERWORLD, Vec3.ZERO, FM, true, true, 0, Vec3.ZERO, ours),
                new RadioDevice(open, null, Level.OVERWORLD, new Vec3(10, 0, 0), FM, false, true, 0, Vec3.ZERO, ours),
                new RadioDevice(wrong, null, Level.OVERWORLD, new Vec3(12, 0, 0), FM, false, true),
                new RadioDevice(elsewhere, null, Level.OVERWORLD, new Vec3(12, 0, 0), OTHER_FM, false, true)), List.of(), 1000);
        Map<UUID, Integer> heard = PlacedHearing.heard(snapshot, Map.of(), speaker::equals);
        check(helper, heard.equals(Map.of(open, PlacedHearing.CLEAR, wrong, PlacedHearing.SCRAMBLED)), "" + heard);
        check(helper, PlacedHearing.heard(snapshot, Map.of(), holder -> false).isEmpty(), "nobody talks, no lamp");
        check(helper, PlacedHearing.heard(snapshot, Map.of(wrong, PlacedHearing.CLEAR), speaker::equals).get(wrong)
                == PlacedHearing.CLEAR, "a station it understands goes first");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void clickingBarePanelDoesNothing(GameTestHelper helper) {
        place(helper, Direction.NORTH);
        BlockPos pos = helper.absolutePos(RADIO);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        Vec3 corner = RackFace.point(pos, Direction.NORTH, 2.2, 9.2, RadioFront.OUT);
        check(helper, helper.getBlockState(RADIO).useWithoutItem(helper.getLevel(), player,
                new BlockHitResult(corner, Direction.NORTH, pos, false)) == InteractionResult.PASS, "nothing there to press");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theNeedleStaysOnTheDial(GameTestHelper helper) {
        FrequencyBand band = OpenChannelConfig.band();
        for (BandPlan.Band one : BandPlan.DEFAULT.bands()) {
            Frequency low = band.clamp(one.minimum()), high = band.clamp(one.maximum());
            if (!one.contains(low) || !one.contains(high) || low.equals(high)) continue;
            check(helper, RadioFront.inBand(low) == 0 && RadioFront.inBand(high) == 1, one.name() + " fills the dial");
        }
        double outside = RadioFront.inBand(Frequency.ofHundredths(5000));
        check(helper, outside >= 0 && outside <= 1, "outside the bands too");
        helper.succeed();
    }
}

package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.Modulation;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.signal.LinkLosses;
import dev.openchannel.signal.SignalModel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BandPlanTests {
    private static boolean near(double actual, double expected, double tolerance) {
        return Math.abs(actual - expected) <= tolerance;
    }

    private static SignalModel model() {
        return SignalModel.physical(SignalModel.pathLossDb(256), 12.0, 40.0, BandPlan.DEFAULT,
                new SignalModel.Receiver(SignalModel.DEFAULT_TRANSMIT_POWER_DBM,
                        SignalModel.DEFAULT_NOISE_FIGURE_DB, SignalModel.DEFAULT_SENSITIVITY_DBM));
    }

    @GameTest(template = "empty")
    public static void bandsHaveModesUnitsAndBandwidths(GameTestHelper helper) {
        Frequency am = Frequency.ofHundredths(59);
        Frequency fm = Frequency.ofHundredths(9835);
        Frequency aviation = Frequency.ofHundredths(12150);
        Frequency marine = Frequency.ofHundredths(15680);
        Frequency general = Frequency.ofHundredths(5555);

        check(helper, BandPlan.DEFAULT.band(am).modulation() == Modulation.AM, "AM band uses AM");
        check(helper, BandPlan.DEFAULT.band(fm).modulation() == Modulation.FM, "FM band uses FM");
        check(helper, BandPlan.DEFAULT.band(aviation).modulation() == Modulation.AM, "aviation uses AM");
        check(helper, BandPlan.DEFAULT.band(marine).modulation() == Modulation.FM, "marine uses FM");
        check(helper, BandPlan.DEFAULT.display(am).equals("AM 590 kHz"), "AM shows kHz: " + BandPlan.DEFAULT.display(am));
        check(helper, BandPlan.DEFAULT.display(Frequency.ofHundredths(125)).equals("AM 1250 kHz"),
                "1.25 MHz shows as 1250 kHz");
        check(helper, BandPlan.DEFAULT.display(Frequency.ofHundredths(52)).equals("AM 520 kHz"),
                "520 kHz is in the AM band: " + BandPlan.DEFAULT.display(Frequency.ofHundredths(52)));
        check(helper, BandPlan.DEFAULT.display(Frequency.ofHundredths(1)).equals("AM 10 kHz"),
                "10 kHz shows as AM: " + BandPlan.DEFAULT.display(Frequency.ofHundredths(1)));
        check(helper, BandPlan.DEFAULT.display(Frequency.ofHundredths(0)).equals("AM 0 kHz"),
                "the AM band starts at 0 kHz: " + BandPlan.DEFAULT.display(Frequency.ofHundredths(0)));
        check(helper, BandPlan.DEFAULT.display(Frequency.ofHundredths(170)).equals("AM 1700 kHz"),
                "the AM band ends at 1700 kHz: " + BandPlan.DEFAULT.display(Frequency.ofHundredths(170)));
        check(helper, BandPlan.DEFAULT.band(Frequency.ofHundredths(171)) != BandPlan.AM_BROADCAST,
                "1710 kHz is outside the AM band");
        check(helper, BandPlan.DEFAULT.display(fm).equals("FM 98.35 MHz"), "FM shows MHz: " + BandPlan.DEFAULT.display(fm));
        check(helper, BandPlan.DEFAULT.display(aviation).equals("AM 121.500 MHz"),
                "aviation is VHF AM: " + BandPlan.DEFAULT.display(aviation));
        check(helper, BandPlan.DEFAULT.display(marine).equals("FM 156.800 MHz"),
                "marine is VHF FM: " + BandPlan.DEFAULT.display(marine));
        check(helper, BandPlan.DEFAULT.display(general).equals("FM 55.55 MHz"),
                "fallback is FM: " + BandPlan.DEFAULT.display(general));
        check(helper, near(BandPlan.DEFAULT.band(fm).receiverBandwidthHz(), 200_000.0, 1.0),
                "FM receiver bandwidth");
        check(helper, near(BandPlan.DEFAULT.band(am).receiverBandwidthHz(), 9_000.0, 1.0),
                "AM receiver bandwidth");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void receiverBudgetUsesWavelengthAndNoise(GameTestHelper helper) {
        SignalModel model = model();
        Frequency fm = Frequency.ofHundredths(10000);
        Frequency am = Frequency.ofHundredths(59);
        check(helper, near(model.freeSpaceLossDb(256, fm), 60.61, 0.02), "100 MHz free-space loss");
        check(helper, model.freeSpaceLossDb(256, am) < model.freeSpaceLossDb(256, fm),
                "lower frequency has less spreading loss");
        check(helper, near(model.noiseFloorDbm(fm), -114.96, 0.02), "FM noise floor: " + model.noiseFloorDbm(fm));
        check(helper, near(model.noiseFloorDbm(am), -128.43 + SignalModel.MEDIUM_WAVE_NOISE_DB, 0.02),
                "AM noise floor, thermal plus the band's background noise: " + model.noiseFloorDbm(am));

        Vec3 from = Vec3.ZERO, to = new Vec3(256, 0, 0);
        float fmQuality = model.quality(from, to, 0.0, 0.0, fm);
        float amQuality = model.quality(from, to, 0.0, 0.0, am);
        check(helper, fmQuality < amQuality, "AM reaches further at the same power: " + fmQuality + " vs " + amQuality);
        check(helper, fmQuality < 0.1f, "FM is at the edge of the reference range: " + fmQuality);
        float amStation = model.quality(from, to, 0.0, SignalModel.STATION_POWER_DB, am);
        check(helper, amStation > 0.9f, "an AM station is still clear at the reference range: " + amStation);

        double desired = -100.0;
        float clean = model.qualityWithInterference(desired, Double.NEGATIVE_INFINITY, fm);
        float jammed = model.qualityWithInterference(desired, desired, fm);
        check(helper, jammed < clean, "co-channel interference lowers quality: " + clean + " -> " + jammed);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void fmCaptureSuppressesTheWeakerSignal(GameTestHelper helper) {
        SignalModel model = model();
        Frequency fm = Frequency.ofHundredths(9835);
        Frequency am = Frequency.ofHundredths(59);
        UUID speakerA = UUID.randomUUID(), speakerB = UUID.randomUUID(), listener = UUID.randomUUID();
        long now = System.currentTimeMillis();
        RadioNetwork.SPEAKERS.mark(speakerA, now);
        RadioNetwork.SPEAKERS.mark(speakerB, now);
        Vec3 receiver = new Vec3(100, 64, 0);
        List<RadioNetwork.RadioDevice> devices = List.of(
                new RadioNetwork.RadioDevice(UUID.randomUUID(), speakerA, Level.OVERWORLD, Vec3.ZERO, fm, true, true),
                new RadioNetwork.RadioDevice(UUID.randomUUID(), speakerB, Level.OVERWORLD, new Vec3(95, 64, 0), fm, true, false),
                new RadioNetwork.RadioDevice(UUID.randomUUID(), listener, Level.OVERWORLD, receiver, fm, false, true));
        RadioNetwork.Snapshot snapshot = RadioNetwork.Snapshot.of(devices, List.of(), model, LinkLosses.NONE);
        check(helper, snapshot.linksOf(speakerA).isEmpty(), "stronger FM transmitter captures the receiver");
        check(helper, !snapshot.linksOf(speakerB).isEmpty(), "the stronger transmitter is heard");

        UUID amListener = UUID.randomUUID();
        double amTower = dev.openchannel.signal.AntennaSize.radioLossDb(am) + SignalModel.STATION_POWER_DB;
        Vec3 amReceiver = new Vec3(1000, 64, 0);
        List<RadioNetwork.RadioDevice> amDevices = List.of(
                new RadioNetwork.RadioDevice(UUID.randomUUID(), speakerA, Level.OVERWORLD, Vec3.ZERO, am, true, true, amTower),
                new RadioNetwork.RadioDevice(UUID.randomUUID(), speakerB, Level.OVERWORLD, new Vec3(2800, 64, 0), am, true, false, amTower),
                new RadioNetwork.RadioDevice(UUID.randomUUID(), amListener, Level.OVERWORLD, amReceiver, am, false, true));
        RadioNetwork.Snapshot amSnapshot = RadioNetwork.Snapshot.of(amDevices, List.of(), model, LinkLosses.NONE);
        check(helper, !amSnapshot.linksOf(speakerA).isEmpty(), "AM does not capture");
        List<RadioNetwork.RadioDevice> amClean = List.of(
                new RadioNetwork.RadioDevice(UUID.randomUUID(), speakerA, Level.OVERWORLD, Vec3.ZERO, am, true, true, amTower),
                new RadioNetwork.RadioDevice(UUID.randomUUID(), amListener, Level.OVERWORLD, amReceiver, am, false, true));
        float clean = RadioNetwork.Snapshot.of(amClean, List.of(), model, LinkLosses.NONE)
                .linksOf(speakerA).getFirst().quality();
        float interfered = amSnapshot.linksOf(speakerA).getFirst().quality();
        check(helper, interfered < clean, "AM interference lowers quality: " + clean + " -> " + interfered);
        RadioNetwork.SPEAKERS.forget(speakerA);
        RadioNetwork.SPEAKERS.forget(speakerB);
        helper.succeed();
    }
}

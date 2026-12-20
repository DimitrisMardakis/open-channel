package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaMatch;
import dev.openchannel.signal.AutoTune;
import dev.openchannel.signal.SignalModel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AntennaMatchingTests {
    private AntennaMatchingTests() {}

    private static boolean near(double actual, double expected, double slack) {
        return Math.abs(actual - expected) <= slack;
    }

    private static Antenna mast(int height, AntennaMatch match) {
        return Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, Vec3.ZERO, height, Set.of(), true)
                .withMatch(match);
    }

    @GameTest(template = "empty")
    public static void wideMatchCoversFurtherWithLossAndHighQIsNarrowAndCleaner(GameTestHelper helper) {
        Frequency center = Frequency.ofHundredths(100);
        Frequency wideEdge = Frequency.ofHundredths(109);
        Frequency highQEdge = Frequency.ofHundredths(105);
        Antenna wide = mast(50, AntennaMatch.WIDE);
        Antenna highQ = mast(50, AntennaMatch.HIGH_Q);
        check(helper, wide.passes(wideEdge), "a wide match reaches nine percent off resonance");
        check(helper, !highQ.passes(highQEdge), "a high-Q match does not reach five percent off resonance");
        check(helper, near(wide.matchLossDb(center), 2.0, 0.001),
                "a wide match loses signal even at its centre: " + wide.matchLossDb(center));
        check(helper, near(highQ.matchLossDb(center), 0.5, 0.001),
                "a high-Q match has the lowest centre loss: " + highQ.matchLossDb(center));
        check(helper, wide.matchLossDb(wideEdge) > highQ.matchLossDb(center),
                "the wide match is lossy away from its centre");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void automaticTuningCalibratesForAWhileAfterEachChange(GameTestHelper helper) {
        AtomicLong now = new AtomicLong(1_000L);
        AutoTune.setClock(now::get);
        UUID id = UUID.randomUUID();
        Frequency first = Frequency.ofHundredths(100);
        Frequency second = Frequency.ofHundredths(90);
        try {
            check(helper, near(AutoTune.lossDb(id, first), 10.0, 0.001),
                    "a freshly changed frequency is weak while the motor calibrates");
            now.addAndGet(AutoTune.CALIBRATION_MILLIS);
            check(helper, near(AutoTune.lossDb(id, first), 0.5, 0.001),
                    "after calibration the motor is on frequency");
            check(helper, AutoTune.calibrated(id, first), "the tuner reports being calibrated");
            AutoTune.lossDb(id, second);
            check(helper, near(AutoTune.lossDb(id, second), 10.0, 0.001),
                    "a new frequency starts a new calibration");
            now.addAndGet(AutoTune.CALIBRATION_MILLIS);
            check(helper, near(AutoTune.lossDb(id, second), 0.5, 0.001),
                    "the second frequency settles too");
        } finally {
            AutoTune.forget(id);
            AutoTune.setClock(null);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void matchingLossReachesTheSignalModel(GameTestHelper helper) {
        SignalModel signal = SignalModel.physical(SignalModel.pathLossDb(256), 12.0, 40.0, BandPlan.DEFAULT,
                new SignalModel.Receiver(SignalModel.DEFAULT_TRANSMIT_POWER_DBM,
                        SignalModel.DEFAULT_NOISE_FIGURE_DB, SignalModel.DEFAULT_SENSITIVITY_DBM));
        Frequency center = Frequency.ofHundredths(100);
        Antenna wide = mast(50, AntennaMatch.WIDE);
        check(helper, near(signal.mastSizeLossDb(wide, center), 2.0, 0.001),
                "the wide match loss is applied to the physical loss model");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aDiplexerGivesTwoAmBandsWithExtraLoss(GameTestHelper helper) {
        Frequency low = Frequency.ofHundredths(100);
        Frequency high = Frequency.ofHundredths(150);
        Antenna single = Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, Vec3.ZERO, 50,
                Set.of(low, high), true).withMatch(AntennaMatch.HIGH_Q);
        Antenna diplexed = single.withDiplexer();
        check(helper, !single.passes(high), "one matching network does not cover both bands");
        check(helper, diplexed.passes(low) && diplexed.passes(high),
                "a diplexer matches both listed AM bands");
        check(helper, near(diplexed.matchLossDb(low), 2.0, 0.001),
                "a diplexed band loses the high-Q loss plus the diplexer loss: " + diplexed.matchLossDb(low));
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void anFmDipoleCoversTheFmBroadcastBandAndAddsGain(GameTestHelper helper) {
        Frequency fm = Frequency.ofHundredths(9_835);
        Antenna bare = Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, Vec3.ZERO, 50, Set.of(), false);
        Antenna withDipole = bare.withFmDipole();
        check(helper, !bare.passes(fm), "a bare list does not pass an unlisted FM frequency");
        check(helper, withDipole.passes(fm), "the FM dipole passes the FM broadcast band");
        check(helper, near(withDipole.matchLossDb(fm), -Antenna.FM_DIPOLE_GAIN_DB, 0.001),
                "the FM dipole adds gain on the FM broadcast band: " + withDipole.matchLossDb(fm));
        check(helper, near(bare.matchLossDb(fm), 0.0, 0.001), "without a dipole there is no FM gain");
        helper.succeed();
    }
}

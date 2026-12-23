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
        Antenna wide = mast(50, AntennaMatch.WIDE).tunedTo(center);
        Antenna highQ = mast(50, AntennaMatch.HIGH_Q).tunedTo(center);
        check(helper, wide.passes(wideEdge), "a wide match reaches nine percent off resonance");
        check(helper, !highQ.passes(highQEdge), "a high-Q match does not reach five percent off resonance");
        check(helper, near(wide.matchLossDb(center), 3.0, 0.001),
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
        Antenna wide = mast(50, AntennaMatch.WIDE).tunedTo(center);
        check(helper, near(signal.mastSizeLossDb(wide, center), 3.0, 0.001),
                "the wide match loss is applied to the physical loss model");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aDiplexerGivesTwoAmBandsWithExtraLoss(GameTestHelper helper) {
        Frequency low = Frequency.ofHundredths(100);
        Frequency high = Frequency.ofHundredths(150);
        Antenna single = Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, Vec3.ZERO, 50,
                Set.of(low, high), true).withMatch(AntennaMatch.HIGH_Q).tunedTo(low);
        Antenna diplexed = single.withDiplexer().tunedTo(low, high);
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
        Antenna bare = Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, Vec3.ZERO, 50, Set.of(), true);
        Antenna withDipole = bare.withFmDipole();
        check(helper, !bare.passes(fm), "a tower without a dipole carries no FM");
        check(helper, !bare.passes(Frequency.ofHundredths(8_800)) && !bare.passes(Frequency.ofHundredths(10_800)),
                "from one end of the band to the other");
        for (int other : new int[]{100, 8_799, 10_801, 12_150, 15_680}) {
            check(helper, bare.passes(Frequency.ofHundredths(other)), "but the other bands need none: " + other);
        }
        Antenna listed = Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, Vec3.ZERO, 50, Set.of(fm), false)
                .withFmDipole();
        check(helper, listed.passes(fm) && !listed.passes(Frequency.ofHundredths(10_110)),
                "a dipole does not get past the tower's frequency list");
        check(helper, withDipole.passes(fm), "the FM dipole passes the FM broadcast band");
        check(helper, near(withDipole.topElementDb(new Vec3(1000, 50, 0), fm), Antenna.FM_DIPOLE_GAIN_DB, 0.001),
                "the FM dipole adds gain on the FM broadcast band: " + withDipole.topElementDb(new Vec3(1000, 50, 0), fm));
        check(helper, near(bare.topElementDb(new Vec3(1000, 50, 0), fm), 0.0, 0.001), "without a dipole there is no FM gain");
        helper.succeed();
    }

    private static SignalModel model() {
        return SignalModel.physical(SignalModel.pathLossDb(256), 12.0, 40.0, BandPlan.DEFAULT,
                new SignalModel.Receiver(SignalModel.DEFAULT_TRANSMIT_POWER_DBM,
                        SignalModel.DEFAULT_NOISE_FIGURE_DB, SignalModel.DEFAULT_SENSITIVITY_DBM));
    }

    @GameTest(template = "empty")
    public static void aMatchWinsBackHalfOfWhatAShortTowerLoses(GameTestHelper helper) {
        SignalModel signal = model();
        Frequency low = Frequency.ofHundredths(53);
        double bare = signal.mastSizeLossDb(mast(40, AntennaMatch.NONE), low);
        double right = signal.mastSizeLossDb(mast(95, AntennaMatch.NONE), low);
        check(helper, bare > 6, "a 40 block tower is much too short for 530 kHz: " + bare);
        for (AntennaMatch match : new AntennaMatch[]{AntennaMatch.WIDE, AntennaMatch.HIGH_Q}) {
            Antenna tuned = mast(40, match).tunedTo(low);
            double loss = signal.mastSizeLossDb(tuned, low);
            check(helper, tuned.passes(low), match + " passes the frequency it is tuned to");
            check(helper, near(loss, bare / 2 + tuned.matchLossDb(low), 0.001),
                    match + " leaves half the height loss and its own: " + loss);
            check(helper, loss < bare && loss > right, match + " beats no tuner but not the right height: " + loss);
            check(helper, !tuned.passes(Frequency.ofHundredths(125)),
                    match + " tuned to 530 kHz no longer passes the tower's own 1250 kHz");
            check(helper, near(tuned.matchRecoveryDb(Frequency.ofHundredths(125)), 0.0, 0.001),
                    match + " wins nothing back off its frequency");
        }
        Antenna tall = mast(120, AntennaMatch.HIGH_Q).tunedTo(low);
        double over = signal.mastSizeLossDb(mast(120, AntennaMatch.NONE), low);
        check(helper, over > 6 && near(signal.mastSizeLossDb(tall, low), over / 2 + 0.5, 0.001),
                "a tower that is too tall wins half of its loss back too: " + over);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void eachDiplexerBranchHasItsOwnMatch(GameTestHelper helper) {
        SignalModel signal = model();
        Frequency low = Frequency.ofHundredths(60), high = Frequency.ofHundredths(150);
        Frequency between = Frequency.ofHundredths(100), fm = Frequency.ofHundredths(9_835);
        Antenna.Branch lowQ = new Antenna.Branch(AntennaMatch.HIGH_Q, low);
        Antenna both = mast(40, AntennaMatch.NONE)
                .withDiplexer(lowQ, new Antenna.Branch(AntennaMatch.WIDE, high));
        check(helper, both.passes(low) && both.passes(high) && !both.passes(between),
                "each branch passes its own frequency and nothing in between");
        check(helper, near(both.matchLossDb(low), 0.5 + Antenna.DIPLEXER_DB, 0.001),
                "the first branch pays for its own match only: " + both.matchLossDb(low));
        check(helper, near(both.matchLossDb(high), 3.0 + Antenna.DIPLEXER_DB, 0.001),
                "and so does the second: " + both.matchLossDb(high));
        double bare = signal.mastSizeLossDb(mast(40, AntennaMatch.NONE), low);
        check(helper, near(signal.mastSizeLossDb(both, low), bare / 2 + 0.5 + Antenna.DIPLEXER_DB, 0.001),
                "a branch match wins half of the height loss back");

        Antenna oneSided = mast(40, AntennaMatch.NONE).withDiplexer(lowQ, new Antenna.Branch(AntennaMatch.NONE, high));
        check(helper, oneSided.passes(high) && near(oneSided.matchLossDb(high), Antenna.DIPLEXER_DB, 0.001)
                && oneSided.matchRecoveryDb(high) == 0.0, "a branch without a tuner gets nothing from the other one");
        Antenna mixed = mast(40, AntennaMatch.NONE).withDiplexer(lowQ, new Antenna.Branch(AntennaMatch.HIGH_Q, fm)).withFmDipole();
        check(helper, mixed.passes(low) && mixed.passes(fm) && near(mixed.matchLossDb(fm), 0.0, 0.001),
                "AM and FM share the tower, and a tuner does nothing to FM");
        check(helper, !mixed.passes(high), "the FM branch does not let other AM through");

        Antenna chained = mast(40, AntennaMatch.HIGH_Q);
        chained = new Antenna(chained.id(), chained.dimension(), chained.name(), chained.role(), chained.controller(),
                chained.tip(), chained.mastBlocks(), Set.of(low, high), Set.of(), true, chained.feeder(), null, false,
                java.util.List.of(), AntennaMatch.HIGH_Q, true, false)
                .withDiplexer(lowQ, new Antenna.Branch(AntennaMatch.NONE, high)).tunedTo(low, high);
        check(helper, near(signal.mastSizeLossDb(chained, low), bare / 2 + 1.0 + Antenna.DIPLEXER_DB, 0.001),
                "a second match in series only adds its loss: " + signal.mastSizeLossDb(chained, low));
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void twoMotorsBehindADiplexerSettleTogether(GameTestHelper helper) {
        AtomicLong now = new AtomicLong(1_000L);
        AutoTune.setClock(now::get);
        Frequency low = Frequency.ofHundredths(60), high = Frequency.ofHundredths(150);
        Antenna both = mast(20, AntennaMatch.NONE).withDiplexer(new Antenna.Branch(AntennaMatch.AUTO, low),
                new Antenna.Branch(AntennaMatch.AUTO, high));
        try {
            both.matchLossDb(low);
            both.matchLossDb(high);
            now.addAndGet(AutoTune.CALIBRATION_MILLIS);
            for (int i = 0; i < 3; i++) {
                for (Frequency each : new Frequency[]{low, high}) {
                    double loss = both.matchLossDb(each);
                    check(helper, near(loss, 0.5 + Antenna.DIPLEXER_DB, 0.001) && both.matchRecoveryDb(each) > 0.0,
                            "each motor stays on its own frequency: " + each + " loses " + loss);
                }
            }
        } finally {
            AutoTune.forget(both.id());
            AutoTune.setClock(null);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theMotorStaysOnItsRadioWhileOtherStationsPlay(GameTestHelper helper) {
        SignalModel signal = model();
        AtomicLong now = new AtomicLong(1_000L);
        AutoTune.setClock(now::get);
        Frequency low = Frequency.ofHundredths(53), other = Frequency.ofHundredths(150);
        Antenna motor = mast(50, AntennaMatch.AUTO).tunedTo(low);
        double bare = signal.mastSizeLossDb(mast(50, AntennaMatch.NONE), low);
        try {
            check(helper, near(signal.mastSizeLossDb(motor, low), bare + 10.0, 0.001),
                    "nothing is won back while the motor calibrates");
            now.addAndGet(AutoTune.CALIBRATION_MILLIS);
            for (int i = 0; i < 3; i++) {
                double loss = signal.mastSizeLossDb(motor, low);
                check(helper, near(loss, bare / 2 + 0.5, 0.001), "then it wins back half: " + loss);
                check(helper, near(motor.matchLossDb(other), 10.0, 0.001), "another station does not move the motor");
            }
        } finally {
            AutoTune.forget(motor.id());
            AutoTune.setClock(null);
        }
        helper.succeed();
    }
}

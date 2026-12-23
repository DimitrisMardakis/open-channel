package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaMast;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaMatch;
import dev.openchannel.signal.AntennaSize;
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.GroundWave;
import dev.openchannel.signal.SignalModel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Set;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GroundWaveTests {
    private static SignalModel model() {
        return SignalModel.physical(SignalModel.pathLossDb(256), 12.0, 40.0, BandPlan.DEFAULT,
                new SignalModel.Receiver(SignalModel.DEFAULT_TRANSMIT_POWER_DBM,
                        SignalModel.DEFAULT_NOISE_FIGURE_DB, SignalModel.DEFAULT_SENSITIVITY_DBM));
    }

    private static double bestEndDb(Frequency frequency, boolean sends) {
        double best = Double.NEGATIVE_INFINITY;
        for (Feeder feeder : Feeder.values()) {
            for (int mast = 0; mast <= AntennaMast.MOST_BLOCKS; mast++) {
                if (feeder == Feeder.NONE && mast > 0) continue;
                Antenna antenna = Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, Vec3.ZERO, mast,
                        Set.of(frequency), true, feeder);
                best = Math.max(best, antenna.gainDb() - (sends ? AntennaSize.mastLossDb(mast, frequency) : 0.0));
                Antenna tuned = antenna.withMatch(AntennaMatch.HIGH_Q).tunedTo(frequency);
                best = Math.max(best, antenna.gainDb() - (sends ? model().mastSizeLossDb(tuned, frequency)
                        : tuned.matchLossDb(frequency)));
            }
        }
        return best;
    }

    @GameTest(template = "empty")
    public static void onlyTheMediumWaveFollowsTheGround(GameTestHelper helper) {
        Frequency am = Frequency.ofHundredths(100);
        check(helper, GroundWave.lossDb(0, am) == 0.0, "nothing is lost where the wave starts");
        check(helper, GroundWave.lossDb(2000, am) > GroundWave.lossDb(500, am), "the ground takes more further out");
        check(helper, GroundWave.lossDb(1000, Frequency.ofHundredths(170)) > GroundWave.lossDb(1000, Frequency.ofHundredths(53)),
                "the top of the AM band fades sooner than the bottom");
        for (int hundredths : new int[]{300, 9_835, 12_150, 15_680}) {
            check(helper, GroundWave.lossDb(10_000, Frequency.ofHundredths(hundredths)) == 0.0,
                    "nothing extra above the medium wave: " + hundredths);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void noAmTowerAnyoneCanBuildIsClearAcrossTheWorld(GameTestHelper helper) {
        SignalModel signal = model();
        Vec3 across = new Vec3(SignalModel.MOST_A_HOP_MAY_REACH, 0, 0);
        double worst = Double.NEGATIVE_INFINITY;
        Frequency worstAt = null;
        for (int hundredths = OpenChannelConfig.DEFAULT_BAND.minimum().hundredths();
             hundredths <= BandPlan.AM_BROADCAST.maximum().hundredths(); hundredths++) {
            Frequency frequency = Frequency.ofHundredths(hundredths);
            double spare = signal.marginDb(Vec3.ZERO, across, 0.0,
                    bestEndDb(frequency, true) + bestEndDb(frequency, false) + signal.stationPowerDb(frequency),
                    frequency)
                    - signal.clearMarginDb();
            if (spare > worst) {
                worst = spare;
                worstAt = frequency;
            }
        }
        check(helper, worst < 0, "the best protected AM towers on " + worstAt + " MHz would be clear across the "
                + "world, " + Math.round(worst * 10) / 10.0 + " dB to spare");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aTallTowerStillCoversItsSurroundings(GameTestHelper helper) {
        SignalModel signal = model();
        Frequency am = Frequency.ofHundredths(100);
        Antenna tower = Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, Vec3.ZERO, 50, Set.of(am), true,
                Feeder.HARDLINE);
        double towerEnd = tower.gainDb() - AntennaSize.mastLossDb(50, am);
        double power = signal.stationPowerDb(am);
        float nearby = signal.quality(Vec3.ZERO, new Vec3(2000, 0, 0), 0.0, towerEnd + power, am);
        check(helper, nearby > 0f, "a radio 2000 blocks from a 50 block tower on 1000 kHz hears it: " + nearby);
        float towers = signal.quality(Vec3.ZERO, new Vec3(5000, 0, 0), 0.0, 2 * towerEnd + power, am);
        check(helper, towers > 0f, "two such towers 5000 blocks apart hear each other: " + towers);
        helper.succeed();
    }
}

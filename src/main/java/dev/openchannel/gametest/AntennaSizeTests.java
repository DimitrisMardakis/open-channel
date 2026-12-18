package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.signal.AntennaSize;
import dev.openchannel.signal.SignalModel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AntennaSizeTests {
    private static SignalModel model() {
        return SignalModel.physical(SignalModel.pathLossDb(256), 12.0, 40.0, BandPlan.DEFAULT,
                new SignalModel.Receiver(SignalModel.DEFAULT_TRANSMIT_POWER_DBM,
                        SignalModel.DEFAULT_NOISE_FIGURE_DB, SignalModel.DEFAULT_SENSITIVITY_DBM));
    }

    private static float radios(SignalModel signal, Frequency frequency, double apart) {
        return signal.quality(Vec3.ZERO, new Vec3(apart, 0, 0), 0.0, -signal.radioSizeLossDb(frequency), frequency);
    }

    @GameTest(template = "empty")
    public static void aQuarterWaveTowerIsFiftyBlocksAtAThousandKilohertz(GameTestHelper helper) {
        Frequency middle = Frequency.ofHundredths(100);
        check(helper, Math.abs(AntennaSize.quarterWaveBlocks(middle) - 50.0) < 1e-9, "50 blocks at 1000 kHz");
        check(helper, AntennaSize.mastLossDb(50, middle) == 0.0, "a full height tower wastes nothing");
        check(helper, Math.abs(AntennaSize.mastLossDb(25, middle) - 6.02) < 0.01, "half the height costs 6 dB");
        check(helper, Math.abs(AntennaSize.quarterWaveBlocks(Frequency.ofHundredths(53)) - 94.3) < 0.1,
                "the bottom of the AM band needs a taller tower");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void noBandLetsTwoRadiosTalkAcrossTheWorld(GameTestHelper helper) {
        SignalModel signal = model();
        for (BandPlan.Band band : BandPlan.DEFAULT.bands()) {
            for (Frequency edge : new Frequency[]{band.minimum(), band.maximum()}) {
                check(helper, radios(signal, edge, SignalModel.MOST_A_HOP_MAY_REACH) == 0f,
                        "two radios on " + band.display(edge) + " cannot reach across the world");
            }
        }
        helper.succeed();
    }

    private static double reach(SignalModel signal, Frequency frequency, double gainDb) {
        double near = 1, far = SignalModel.MOST_A_HOP_MAY_REACH * 4;
        for (int step = 0; step < 60; step++) {
            double middle = Math.sqrt(near * far);
            if (signal.quality(Vec3.ZERO, new Vec3(middle, 0, 0), 0.0, gainDb, frequency) > 0f) near = middle;
            else far = middle;
        }
        return near;
    }

    @GameTest(template = "empty")
    public static void aHandheldHearsAmButBarelySendsIt(GameTestHelper helper) {
        SignalModel signal = model();
        double fm = reach(signal, Frequency.ofHundredths(9_835), -signal.radioSizeLossDb(Frequency.ofHundredths(9_835)));
        for (int hundredths : new int[]{53, 100, 170}) {
            Frequency am = Frequency.ofHundredths(hundredths);
            double sent = reach(signal, am, -signal.radioSizeLossDb(am));
            double heard = reach(signal, am, 0.0);
            check(helper, sent < fm / 2, "a handheld sends AM on " + am + " MHz less than half as far as FM: "
                    + Math.round(sent) + " vs " + Math.round(fm));
            check(helper, heard > sent * 4, "the same handheld hears a full size AM antenna far further: "
                    + Math.round(heard) + " vs " + Math.round(sent));
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void radiosAboveTheAmBandBarelyNoticeTheirSize(GameTestHelper helper) {
        SignalModel signal = model();
        for (int hundredths : new int[]{8_800, 9_835, 11_800, 15_680}) {
            Frequency high = Frequency.ofHundredths(hundredths);
            check(helper, signal.radioSizeLossDb(high) < 1.5,
                    "a handheld on " + high + " MHz loses under 1.5 dB: " + signal.radioSizeLossDb(high));
        }
        check(helper, new SignalModel(SignalModel.pathLossDb(256), 12.0).radioSizeLossDb(Frequency.ofHundredths(100)) == 0.0,
                "without the band plan nothing changes");
        helper.succeed();
    }
}

package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaMast;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.rack.modules.ModuleRadio;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.FrequencyBand;
import dev.openchannel.registry.ModDataComponents;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaSize;
import dev.openchannel.signal.SignalModel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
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
        check(helper, AntennaSize.mastLossDb(25, middle) > 12, "half the height is a heavy penalty");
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
            double heard = reach(signal, am, signal.stationPowerDb(am));
            check(helper, sent < 16, "a handheld cannot send AM on " + am + " MHz: " + Math.round(sent) + " blocks");
            check(helper, heard > fm, "but hears a full size AM station further than an FM handheld reaches: "
                    + Math.round(heard) + " vs " + Math.round(fm));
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

    private static double sent(int height, Frequency frequency) {
        return Antenna.gainOf(height) - AntennaSize.mastLossDb(height, frequency);
    }

    @GameTest(template = "empty")
    public static void theHeightDecidesTheBestAmFrequency(GameTestHelper helper) {
        check(helper, AntennaSize.bestKilohertz(50) == 1000 && AntennaSize.bestKilohertz(94) == 530,
                "50 blocks are best on 1000 kHz and 94 on 530");
        for (int hundredths = 53; hundredths <= BandPlan.AM_BROADCAST.maximum().hundredths(); hundredths++) {
            Frequency am = Frequency.ofHundredths(hundredths);
            double quarter = AntennaSize.quarterWaveBlocks(am);
            int best = 0;
            for (int height = 1; height <= AntennaMast.MOST_BLOCKS; height++) {
                if (best == 0 || sent(height, am) > sent(best, am)) best = height;
            }
            check(helper, Math.abs(best - quarter) <= 1, "the best tower on " + am + " is a quarter wave: " + best);
        }
        Frequency middle = Frequency.ofHundredths(100);
        check(helper, Math.abs(AntennaSize.mastLossDb(100, middle) - AntennaSize.mastLossDb(25, middle)) < 0.01,
                "twice too tall loses as much as twice too short");
        for (int height = 30; height <= 94; height++) {
            double best = AntennaSize.resonantHertz(height) / 10_000.0;
            for (int near : new int[]{(int) Math.ceil(best * 0.9), (int) Math.floor(best * 1.1)}) {
                check(helper, AntennaSize.mastLossDb(height, Frequency.ofHundredths(near)) < 3,
                        height + " blocks still do well within 10% of their best frequency, on " + near + "0 kHz");
            }
        }
        check(helper, sent(50, middle) - sent(100, middle) > 12, "and that is a heavy penalty");
        for (int hundredths : new int[]{8_800, 9_835, 12_150, 15_680}) {
            check(helper, AntennaSize.mastLossDb(AntennaMast.MOST_BLOCKS, Frequency.ofHundredths(hundredths)) == 0.0,
                    "above AM no tower is too tall: " + hundredths);
        }
        helper.succeed();
    }

    private static double heardFrom(SignalModel signal, int height, Frequency frequency, double away) {
        return signal.marginDb(Vec3.ZERO, new Vec3(away, 0, 0), 0.0,
                signal.stationPowerDb(frequency) - AntennaSize.mastLossDb(height, frequency), frequency);
    }

    @GameTest(template = "empty")
    public static void aTowerIsBestOnItsBestFrequency(GameTestHelper helper) {
        SignalModel signal = model();
        for (int height : new int[]{35, 49, 70}) {
            Frequency best = Frequency.ofHundredths((int) AntennaSize.bestKilohertz(height) / 10);
            for (int hundredths = OpenChannelConfig.DEFAULT_BAND.minimum().hundredths();
                 hundredths <= BandPlan.AM_BROADCAST.maximum().hundredths(); hundredths++) {
                Frequency other = Frequency.ofHundredths(hundredths);
                for (double away : new double[]{10, 48, 100}) {
                    double ahead = heardFrom(signal, height, other, away) - heardFrom(signal, height, best, away);
                    check(helper, ahead < 0.5, height + " blocks near the tower are best on " + best + ", not on "
                            + other + ": " + ahead);
                }
                for (double away : new double[]{500, 1000, 2000, 5000}) {
                    double ahead = heardFrom(signal, height, other, away) - heardFrom(signal, height, best, away);
                    check(helper, ahead < 3, height + " blocks on " + other + " are not much better than on " + best
                            + " at " + away + ": " + ahead);
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void nothingTunesBelowTheAmBand(GameTestHelper helper) {
        Frequency bottom = Frequency.ofHundredths(53);
        FrequencyBand band = OpenChannelConfig.band();
        check(helper, band.minimum().compareTo(bottom) >= 0, "the config starts at 530 kHz: " + band);
        check(helper, OpenChannelConfig.DEFAULT_BAND.minimum().equals(bottom), "and so does the default");
        check(helper, band.step(band.minimum(), -1).equals(band.maximum()), "stepping down from it wraps to the top");
        for (var item : new Item[]{ModItems.TRANSMITTER.get(), ModItems.RECEIVER.get()}) {
            ItemStack module = new ItemStack(item);
            check(helper, ModuleRadio.frequencyOf(module).equals(band.minimum()), "a new " + item + " starts there");
            module.set(ModDataComponents.FREQUENCY.get(), Frequency.ofHundredths(1));
            check(helper, ModuleRadio.frequencyOf(module).equals(band.minimum()),
                    "a " + item + " left on 10 kHz moves up like a handheld does");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void noTowerFitsTheWholeAmBand(GameTestHelper helper) {
        Frequency bottom = Frequency.ofHundredths(53), top = BandPlan.AM_BROADCAST.maximum();
        for (int height = 1; height <= AntennaMast.MOST_BLOCKS; height++) {
            double worst = Math.max(sent(94, bottom) - sent(height, bottom), sent(29, top) - sent(height, top));
            check(helper, worst > 9, height + " blocks are bad at one end of the band: " + worst);
        }
        helper.succeed();
    }
}

package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.FrequencyBand;
import dev.openchannel.radio.FrequencyInput;
import dev.openchannel.voice.OpenChannelVoicePlugin;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FrequencyTests {
    @GameTest(template = "empty")
    public static void parsesAndFormats(GameTestHelper helper) {
        check(helper, Frequency.parse("98.35").map(Frequency::hundredths).equals(Optional.of(9835)), "98.35 -> 9835");
        check(helper, Frequency.parse("98.3").map(Frequency::hundredths).equals(Optional.of(9830)), "98.3 -> 9830");
        check(helper, Frequency.parse("100").map(Frequency::toString).equals(Optional.of("100.00")), "100 -> 100.00");
        check(helper, Frequency.parse(" 99.99 ").isPresent(), "surrounding spaces are allowed");
        check(helper, Frequency.ofHundredths(5).toString().equals("0.05"), "5 hundredths -> 0.05");
        check(helper, Frequency.ofHundredths(983).format(2).equals("09.83"), "format(2) zero-pads to 09.83");

        for (String bad : new String[] {"", "abc", "1.234", "-1", "12345", "1.", ".5", null}) {
            check(helper, Frequency.parse(bad).isEmpty(), "\"" + bad + "\" must be rejected");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void typingShiftsDigitsInFromTheRight(GameTestHelper helper) {
        FrequencyInput input = new FrequencyInput(2);
        check(helper, input.display().equals("00.00"), "starts at 00.00");

        String[] expected = {"00.09", "00.98", "09.83", "98.35"};
        int[] digits = {9, 8, 3, 5};
        for (int i = 0; i < digits.length; i++) {
            input.typeDigit(digits[i]);
            check(helper, input.display().equals(expected[i]),
                    "after typing " + digits[i] + ": " + expected[i] + ", was " + input.display());
        }
        check(helper, input.frequency().hundredths() == 9835, "result is 98.35");

        input.typeDigit(1);
        check(helper, input.display().equals("83.51"), "a fifth digit drops the oldest: 83.51, was " + input.display());
        input.backspace();
        check(helper, input.display().equals("08.35"), "backspace shifts right: 08.35, was " + input.display());
        input.clear();
        check(helper, input.display().equals("00.00"), "clear resets to 00.00");

        check(helper, new FrequencyInput(3).display().equals("000.00"), "3 whole digits start at 000.00");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void bandStepsWrapAround(GameTestHelper helper) {
        FrequencyBand band = new FrequencyBand(Frequency.ofHundredths(10000), Frequency.ofHundredths(10010));

        check(helper, band.channelCount() == 11, "100.00-100.10 has 11 channels");
        check(helper, band.step(Frequency.ofHundredths(10000), 1).hundredths() == 10001, "100.00 +1 -> 100.01");
        check(helper, band.step(Frequency.ofHundredths(10010), 1).hundredths() == 10000, "100.10 +1 wraps to 100.00");
        check(helper, band.step(Frequency.ofHundredths(10000), -1).hundredths() == 10010, "100.00 -1 wraps to 100.10");
        check(helper, band.step(Frequency.ofHundredths(10005), 22).hundredths() == 10005, "two full turns end where they started");
        check(helper, band.step(Frequency.ofHundredths(50000), 0).hundredths() == 10010, "out-of-band values are clamped first");
        check(helper, band.wholeDigits() == 3, "a band up to 100.10 needs 3 whole digits");
        check(helper, OpenChannelConfig.DEFAULT_BAND.wholeDigits() == 3, "the default band (to 162.02) needs 3");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void configuredBandIsUsable(GameTestHelper helper) {
        FrequencyBand band = OpenChannelConfig.band();
        check(helper, band.channelCount() > 1, "the configured band has more than one channel: " + band);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void voiceChatPluginIsConnected(GameTestHelper helper) {
        helper.succeedWhen(() -> helper.assertTrue(OpenChannelVoicePlugin.serverApi() != null,
                "Simple Voice Chat server API was never handed to the plugin"));
    }
}

package dev.openchannel.gametest;

import com.mojang.serialization.JsonOps;
import dev.openchannel.OpenChannel;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.item.HandheldRadioItem;
import dev.openchannel.item.RadioStatus;
import dev.openchannel.radio.CommandRateLimiter;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.FrequencyBand;
import dev.openchannel.radio.RadioCommands;
import dev.openchannel.radio.RadioCommands.Result;
import dev.openchannel.radio.RadioPresets;
import dev.openchannel.radio.RadioTarget;
import dev.openchannel.registry.ModDataComponents;
import dev.openchannel.registry.ModItems;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SwitchingTests {
    private static final FrequencyBand BAND = new FrequencyBand(Frequency.ofHundredths(0),
            Frequency.ofHundredths(9999));

    private static Frequency f(int hundredths) {
        return Frequency.ofHundredths(hundredths);
    }

    private record Carried(Player player, ItemStack radio, RadioTarget id) {}

    private static Carried playerWithRadio(GameTestHelper helper, int hundredths) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack radio = new ItemStack(ModItems.HANDHELD_RADIO.get());
        radio.set(ModDataComponents.FREQUENCY.get(), f(hundredths));
        UUID id = UUID.randomUUID();
        radio.set(ModDataComponents.RADIO_ID.get(), id);
        player.getInventory().setItem(12, radio);
        return new Carried(player, radio, new RadioTarget.Carried(id));
    }

    @GameTest(template = "empty")
    public static void stepsMoveByHundredthsAndWrap(GameTestHelper helper) {
        Carried c = playerWithRadio(helper, 9835);

        check(helper, RadioCommands.step(c.player(), c.id(), 1, BAND) == Result.OK, "a step up is accepted");
        check(helper, HandheldRadioItem.storedFrequency(c.radio()).hundredths() == 9836, "98.35 +0.01 = 98.36");
        RadioCommands.step(c.player(), c.id(), 100, BAND);
        check(helper, HandheldRadioItem.storedFrequency(c.radio()).hundredths() == 9936, "98.36 +1.00 = 99.36");
        RadioCommands.step(c.player(), c.id(), 100, BAND);
        check(helper, HandheldRadioItem.storedFrequency(c.radio()).hundredths() == 36, "99.36 +1.00 wraps past 99.99 to 0.36");
        RadioCommands.step(c.player(), c.id(), -100, BAND);
        check(helper, HandheldRadioItem.storedFrequency(c.radio()).hundredths() == 9936, "and -1.00 wraps back to 99.36");

        check(helper, RadioCommands.step(c.player(), c.id(), 0, BAND) == Result.INVALID, "a zero step is refused");
        check(helper, RadioCommands.step(c.player(), c.id(), RadioCommands.MAX_STEPS + 1, BAND) == Result.INVALID,
                "an absurd step is refused");
        check(helper, RadioCommands.step(c.player(), new RadioTarget.Carried(UUID.randomUUID()), 1, BAND) == Result.RADIO_NOT_FOUND,
                "a radio the player does not carry cannot be stepped");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void presetsSaveClearAndValidate(GameTestHelper helper) {
        Carried c = playerWithRadio(helper, 9835);

        check(helper, RadioCommands.setPreset(c.player(), c.id(), 1, Optional.of(f(4200)), BAND) == Result.OK, "save 42.00 in slot 2");
        check(helper, HandheldRadioItem.presets(c.radio()).get(1).equals(Optional.of(f(4200))), "slot 2 holds 42.00");
        check(helper, RadioCommands.setPreset(c.player(), c.id(), 1, Optional.empty(), BAND) == Result.OK, "clear slot 2");
        check(helper, HandheldRadioItem.presets(c.radio()).isEmpty(), "every slot is empty again");

        check(helper, RadioCommands.setPreset(c.player(), c.id(), 4, Optional.of(f(1)), BAND) == Result.INVALID, "slot 5 does not exist");
        check(helper, RadioCommands.setPreset(c.player(), c.id(), -1, Optional.of(f(1)), BAND) == Result.INVALID, "slot 0 does not exist");
        FrequencyBand narrow = new FrequencyBand(f(1000), f(2000));
        check(helper, RadioCommands.setPreset(c.player(), c.id(), 0, Optional.of(f(9835)), narrow) == Result.OUT_OF_BAND,
                "a preset outside the band is refused");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void nextPresetCyclesFilledSlots(GameTestHelper helper) {
        Carried c = playerWithRadio(helper, 5000);
        check(helper, RadioCommands.nextPreset(c.player(), c.id(), BAND) == Result.NO_PRESETS, "nothing saved: nothing to cycle");

        RadioCommands.setPreset(c.player(), c.id(), 0, Optional.of(f(1000)), BAND);
        RadioCommands.setPreset(c.player(), c.id(), 2, Optional.of(f(3000)), BAND);

        RadioCommands.nextPreset(c.player(), c.id(), BAND);
        check(helper, HandheldRadioItem.storedFrequency(c.radio()).hundredths() == 1000, "not on a preset: go to the first one");
        RadioCommands.nextPreset(c.player(), c.id(), BAND);
        check(helper, HandheldRadioItem.storedFrequency(c.radio()).hundredths() == 3000, "the empty slot is skipped");
        RadioCommands.nextPreset(c.player(), c.id(), BAND);
        check(helper, HandheldRadioItem.storedFrequency(c.radio()).hundredths() == 1000, "after the last one it wraps around");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void presetsSurviveSavingAndSyncing(GameTestHelper helper) {
        RadioPresets presets = RadioPresets.EMPTY.with(0, f(9835)).with(3, f(1));

        var json = RadioPresets.CODEC.encodeStart(JsonOps.INSTANCE, presets).getOrThrow();
        check(helper, RadioPresets.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow().equals(presets), "save / load round trip");

        var buffer = Unpooled.buffer();
        RadioPresets.STREAM_CODEC.encode(buffer, presets);
        check(helper, RadioPresets.STREAM_CODEC.decode(buffer).equals(presets), "network round trip");

        check(helper, new RadioPresets(List.of(Optional.of(f(5)))).slots().size() == RadioPresets.SLOTS,
                "short saved data is padded to 4 slots");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void rateLimiterAllowsBurstsThenRefills(GameTestHelper helper) {
        CommandRateLimiter limiter = new CommandRateLimiter(20, 1.0);
        UUID player = UUID.randomUUID();

        for (int i = 0; i < 20; i++) check(helper, limiter.tryAcquire(player, 0), "command " + (i + 1) + " of the burst passes");
        check(helper, !limiter.tryAcquire(player, 0), "the 21st command in the same tick is dropped");
        check(helper, limiter.tryAcquire(player, 1), "one tick later there is one token again");
        check(helper, !limiter.tryAcquire(player, 1), "but only one");
        check(helper, limiter.tryAcquire(UUID.randomUUID(), 1), "other players have their own bucket");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void hudShowsFrequencyPresetAndActivity(GameTestHelper helper) {
        Carried c = playerWithRadio(helper, 9835);
        c.radio().set(ModDataComponents.PRESETS.get(), RadioPresets.EMPTY.with(1, f(9835)));

        List<Component> off = RadioStatus.lines(c.radio(), true, true, 1f);
        check(helper, off.get(0).getString().equals("FM 98.35 MHz  P2"),
                "line 1 shows frequency and preset: " + off.get(0).getString());
        check(helper, off.get(1).getString().equals("OFF"), "switched off: no TX/RX even while audio flows: " + off.get(1).getString());

        c.radio().set(ModDataComponents.RADIO_ON.get(), true);
        check(helper, RadioStatus.lines(c.radio(), true, false, 1f).get(1).getString().equals("ON  TX"), "talking shows TX");
        check(helper, RadioStatus.lines(c.radio(), false, true, 1f).get(1).getString().equals("ON  RX ||||"),
                "incoming audio shows RX with full bars on a clear signal");
        check(helper, RadioStatus.lines(c.radio(), false, true, 0.3f).get(1).getString().equals("ON  RX ||||"),
                "a weak signal still draws all four bars (two lit, two dark)");
        check(helper, RadioStatus.litBars(1f) == 4 && RadioStatus.litBars(0.3f) == 2 && RadioStatus.litBars(0.01f) == 1,
                "bars follow the signal, and anything received lights one");
        check(helper, RadioStatus.lines(c.radio(), false, false, 1f).get(1).getString().equals("ON"), "quiet shows just ON");
        String number = RadioStatus.lines(c.radio(), false, true, RadioStatus.signalDb(23.46f)).get(1).getString();
        check(helper, number.equals("ON  RX 23.5 dB"), "the signal can be a number instead of bars: " + number);
        check(helper, RadioStatus.signalDb(Float.NaN).getString().isEmpty(), "and nothing until it is known");

        c.radio().set(ModDataComponents.FREQUENCY.get(), f(1234));
        check(helper, RadioStatus.lines(c.radio(), false, false, 1f).get(0).getString().equals("FM 12.34 MHz"),
                "off-preset shows no P");
        helper.succeed();
    }
}

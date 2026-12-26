package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.item.HandheldRadioItem;
import dev.openchannel.radio.RadioCommands;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.FrequencyBand;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.registry.ModDataComponents;
import dev.openchannel.registry.ModItems;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RadioTests {
    private static final FrequencyBand BAND = OpenChannelConfig.DEFAULT_BAND;
    private static final int RANGE = 100;

    private static ItemStack radio(int hundredths, boolean on) {
        ItemStack stack = new ItemStack(ModItems.HANDHELD_RADIO.get());
        stack.set(ModDataComponents.FREQUENCY.get(), Frequency.ofHundredths(hundredths));
        stack.set(ModDataComponents.RADIO_ON.get(), on);
        stack.set(ModDataComponents.RADIO_ID.get(), java.util.UUID.randomUUID());
        return stack;
    }

    private static Set<Frequency> frequenciesOf(Player player) {
        Set<Frequency> frequencies = new java.util.HashSet<>();
        for (RadioNetwork.RadioDevice device : RadioNetwork.devicesOf(player, BAND)) frequencies.add(device.frequency());
        return frequencies;
    }

    private static Player player(GameTestHelper helper, double x) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(x, 0, 0);
        return player;
    }

    @GameTest(template = "empty")
    public static void rightClickTogglesOnlyInMainHand(GameTestHelper helper) {
        Player player = player(helper, 0);
        ItemStack stack = radio(9835, false);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);

        stack.getItem().use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        check(helper, HandheldRadioItem.isOn(stack), "first right-click switches on");
        stack.getItem().use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        check(helper, !HandheldRadioItem.isOn(stack), "second right-click switches off");

        player.setShiftKeyDown(true);
        stack.getItem().use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        check(helper, !HandheldRadioItem.isOn(stack), "sneak + right-click opens the screen and does not toggle");
        player.setShiftKeyDown(false);

        ItemStack offhand = radio(9835, false);
        player.setItemInHand(InteractionHand.OFF_HAND, offhand);
        offhand.getItem().use(helper.getLevel(), player, InteractionHand.OFF_HAND);
        check(helper, !HandheldRadioItem.isOn(offhand), "right-click in the offhand does not toggle");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void freshRadioIsOffOnLowestFrequency(GameTestHelper helper) {
        ItemStack stack = new ItemStack(ModItems.HANDHELD_RADIO.get());
        check(helper, !HandheldRadioItem.isOn(stack), "a new radio is off");
        check(helper, HandheldRadioItem.frequency(stack).equals(OpenChannelConfig.band().minimum()),
                "a new radio is on the band minimum");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void serverValidatesTuning(GameTestHelper helper) {
        Player player = player(helper, 0);
        ItemStack stack = radio(0, false);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        FrequencyBand narrow = new FrequencyBand(Frequency.ofHundredths(5000), Frequency.ofHundredths(6000));

        var id = new dev.openchannel.radio.RadioTarget.Carried(HandheldRadioItem.id(stack));

        check(helper, RadioCommands.setFrequency(player, id, Frequency.ofHundredths(5555), narrow)
                == RadioCommands.Result.OK, "55.55 is inside 50.00-60.00");
        check(helper, stack.get(ModDataComponents.FREQUENCY.get()).hundredths() == 5555, "the radio now holds 55.55");

        check(helper, RadioCommands.setFrequency(player, id, Frequency.ofHundredths(9835), narrow)
                == RadioCommands.Result.OUT_OF_BAND, "98.35 is outside 50.00-60.00");
        check(helper, stack.get(ModDataComponents.FREQUENCY.get()).hundredths() == 5555, "a rejected value changes nothing");

        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
        check(helper, RadioCommands.setFrequency(player, id, Frequency.ofHundredths(5555), narrow)
                == RadioCommands.Result.RADIO_NOT_FOUND, "a radio the player no longer carries cannot be tuned");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void radioWorksFromAnyInventorySlot(GameTestHelper helper) {
        Player player = player(helper, 0);
        player.getInventory().setItem(30, radio(9835, true));
        player.getInventory().offhand.set(0, radio(12000, true));
        player.getInventory().setItem(3, radio(4000, false));

        Set<Frequency> active = frequenciesOf(player);
        check(helper, active.equals(Set.of(Frequency.ofHundredths(9835), Frequency.ofHundredths(12000))),
                "switched-on radios in inventory and offhand count, switched-off ones do not: " + active);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void voiceReachesOnlyPlayersOnTheSameFrequency(GameTestHelper helper) {
        Player speaker = player(helper, 0);
        speaker.getInventory().setItem(0, radio(9835, true));

        Player sameFrequency = player(helper, 10);
        sameFrequency.getInventory().setItem(20, radio(9835, true));

        Player otherFrequency = player(helper, 10);
        otherFrequency.getInventory().setItem(0, radio(9836, true));

        Player radioOff = player(helper, 10);
        radioOff.getInventory().setItem(0, radio(9835, false));

        Player tooFar = player(helper, RANGE + 1);
        tooFar.getInventory().setItem(0, radio(9835, true));

        Player twoRadios = player(helper, 10);
        twoRadios.getInventory().setItem(0, radio(9835, true));
        twoRadios.getInventory().setItem(1, radio(9835, true));

        RadioNetwork.Snapshot snapshot = RadioNetwork.build(
                List.of(speaker, sameFrequency, otherFrequency, radioOff, tooFar, twoRadios), BAND, RANGE);

        Set<java.util.UUID> receivers = snapshot.listeningPlayersOf(speaker.getUUID());
        check(helper, receivers.equals(Set.of(sameFrequency.getUUID(), twoRadios.getUUID())),
                "only same-frequency players in range hear the speaker, never the speaker: " + receivers);
        check(helper, snapshot.listeningPlayersOf(radioOff.getUUID()).isEmpty(), "a player whose radio is off sends nothing");
        check(helper, snapshot.listeningPlayersOf(java.util.UUID.randomUUID()).isEmpty(), "unknown players send nothing");
        helper.succeed();
    }
}

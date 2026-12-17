package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.item.HandheldRadioItem;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.FrequencyBand;
import dev.openchannel.radio.RadioIdentity;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.radio.RadioNetwork.RadioDevice;
import dev.openchannel.registry.ModDataComponents;
import dev.openchannel.registry.ModItems;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NetworkEdgeCaseTests {
    private static final FrequencyBand BAND = OpenChannelConfig.DEFAULT_BAND;
    private static final int RANGE = 100;
    private static final Frequency F = Frequency.ofHundredths(9835);

    private static ItemStack unidentifiedRadio() {
        ItemStack stack = new ItemStack(ModItems.HANDHELD_RADIO.get());
        stack.set(ModDataComponents.FREQUENCY.get(), F);
        stack.set(ModDataComponents.RADIO_ON.get(), true);
        return stack;
    }

    private static ItemStack radio() {
        ItemStack stack = unidentifiedRadio();
        stack.set(ModDataComponents.RADIO_ID.get(), UUID.randomUUID());
        return stack;
    }

    private static UUID idOf(ItemStack stack) {
        return stack.get(ModDataComponents.RADIO_ID.get());
    }

    private static Player playerWithRadio(GameTestHelper helper, double x) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(x, 0, 0);
        player.getInventory().setItem(0, radio());
        return player;
    }

    @GameTest(template = "empty")
    public static void newRadiosGetAnIdAndKeepIt(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack stack = unidentifiedRadio();
        player.getInventory().setItem(5, stack);
        RadioIdentity identity = new RadioIdentity();

        check(helper, RadioNetwork.devicesOf(player, BAND).isEmpty(), "a radio without an id is not on the network yet");
        check(helper, identity.assign(List.of(player)) == 1, "the first pass gives the radio an id");
        UUID id = idOf(stack);
        check(helper, id != null, "the radio has an id");

        player.getInventory().setItem(5, ItemStack.EMPTY);
        player.getInventory().setItem(20, stack);
        check(helper, identity.assign(List.of(player)) == 0, "moving a radio changes nothing");
        check(helper, id.equals(idOf(stack)), "the id survives moving slots");
        check(helper, RadioNetwork.devicesOf(player, BAND).size() == 1, "the radio is on the network now");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void copiedRadiosGetTheirOwnId(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        Player other = helper.makeMockPlayer(GameType.CREATIVE);
        ItemStack original = radio();
        owner.getInventory().setItem(0, original);
        RadioIdentity identity = new RadioIdentity();
        identity.assign(List.of(owner, other));
        UUID id = idOf(original);

        ItemStack copy = original.copy();
        ItemStack secondCopy = original.copy();
        other.getInventory().setItem(0, copy);
        owner.getInventory().setItem(1, secondCopy);

        check(helper, identity.assign(List.of(other, owner)) == 2, "both copies get a new id");
        check(helper, id.equals(idOf(original)), "the original keeps its id, even when a copy is found first");
        Set<UUID> ids = Set.of(idOf(original), idOf(copy), idOf(secondCopy));
        check(helper, ids.size() == 3, "all three radios have different ids");

        var snapshot = RadioNetwork.build(List.of(owner, other), BAND, RANGE);
        check(helper, snapshot.byId().size() == 3, "all three radios are on the network");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void deadAndSpectatingPlayersAreOffTheNetwork(GameTestHelper helper) {
        Player speaker = playerWithRadio(helper, 0);
        Player dead = playerWithRadio(helper, 5);
        dead.setHealth(0);
        Player spectator = helper.makeMockPlayer(GameType.SPECTATOR);
        spectator.getInventory().setItem(0, radio());
        Player alive = playerWithRadio(helper, 5);

        var snapshot = RadioNetwork.build(List.of(speaker, dead, spectator, alive), BAND, RANGE);
        check(helper, snapshot.listeningPlayersOf(speaker.getUUID()).equals(Set.of(alive.getUUID())),
                "only the living, non-spectating player hears the speaker");
        check(helper, snapshot.listeningPlayersOf(dead.getUUID()).isEmpty(), "a dead player transmits nothing");
        check(helper, snapshot.listeningPlayersOf(spectator.getUUID()).isEmpty(), "a spectator transmits nothing");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void radiosInOtherDimensionsDoNotHear(GameTestHelper helper) {
        UUID speaker = UUID.randomUUID(), sameDimension = UUID.randomUUID(), nether = UUID.randomUUID();
        var snapshot = RadioNetwork.Snapshot.of(List.of(
                new RadioDevice(UUID.randomUUID(), speaker, Level.OVERWORLD, Vec3.ZERO, F, true, true),
                new RadioDevice(UUID.randomUUID(), sameDimension, Level.OVERWORLD, new Vec3(10, 0, 0), F, true, true),
                new RadioDevice(UUID.randomUUID(), nether, Level.NETHER, Vec3.ZERO, F, true, true)), RANGE);

        check(helper, snapshot.listeningPlayersOf(speaker).equals(Set.of(sameDimension)),
                "a radio in the Nether at the same coordinates does not hear the Overworld");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void radioOnTheCursorStillWorks(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.containerMenu.setCarried(radio());
        check(helper, RadioNetwork.devicesOf(player, BAND).size() == 1, "a radio held on the cursor is still on");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void switchingOffTakesEffectOnTheNextBuild(GameTestHelper helper) {
        Player speaker = playerWithRadio(helper, 0);
        Player listener = playerWithRadio(helper, 5);
        check(helper, RadioNetwork.build(List.of(speaker, listener), BAND, RANGE)
                .listeningPlayersOf(speaker.getUUID()).size() == 1, "both radios on: the listener hears");

        listener.getInventory().getItem(0).set(ModDataComponents.RADIO_ON.get(), false);
        check(helper, RadioNetwork.build(List.of(speaker, listener), BAND, RANGE)
                .listeningPlayersOf(speaker.getUUID()).isEmpty(), "listener switched off mid-sentence: silence");

        listener.getInventory().getItem(0).set(ModDataComponents.RADIO_ON.get(), true);
        listener.getInventory().getItem(0).set(ModDataComponents.FREQUENCY.get(), Frequency.ofHundredths(1));
        check(helper, RadioNetwork.build(List.of(speaker, listener), BAND, RANGE)
                .listeningPlayersOf(speaker.getUUID()).isEmpty(), "listener retuned: silence");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void bandChangeClampsButKeepsTheStoredFrequency(GameTestHelper helper) {
        Player player = playerWithRadio(helper, 0);
        FrequencyBand narrow = new FrequencyBand(Frequency.ofHundredths(1000), Frequency.ofHundredths(5000));

        List<RadioDevice> devices = RadioNetwork.devicesOf(player, narrow);
        check(helper, devices.get(0).frequency().hundredths() == 5000, "98.35 is clamped to the top of 10.00-50.00");
        check(helper, HandheldRadioItem.storedFrequency(player.getInventory().getItem(0)).equals(F),
                "the radio still remembers 98.35, so widening the band again restores it");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void crowdedFrequencyReachesEveryone(GameTestHelper helper) {
        List<Player> players = new ArrayList<>();
        for (int i = 0; i < 50; i++) players.add(playerWithRadio(helper, i));

        var snapshot = RadioNetwork.build(players, BAND, RANGE);
        Set<UUID> expected = new HashSet<>();
        for (Player player : players.subList(1, players.size())) expected.add(player.getUUID());
        check(helper, snapshot.listeningPlayersOf(players.get(0).getUUID()).equals(expected),
                "all 49 other players hear the first one");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void duplicateIdsInASnapshotAreIgnoredNotFatal(GameTestHelper helper) {
        UUID shared = UUID.randomUUID();
        var snapshot = RadioNetwork.Snapshot.of(List.of(
                new RadioDevice(shared, UUID.randomUUID(), Level.OVERWORLD, Vec3.ZERO, F, true, true),
                new RadioDevice(shared, UUID.randomUUID(), Level.OVERWORLD, Vec3.ZERO, F, true, true)), RANGE);
        check(helper, snapshot.byId().size() == 1, "a second radio with the same id is skipped, not a crash");
        helper.succeed();
    }
}

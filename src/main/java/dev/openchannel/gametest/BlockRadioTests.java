package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.BlockRadioRegistry;
import dev.openchannel.block.RadioBlockEntity;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.FrequencyBand;
import dev.openchannel.radio.RadioCommands;
import dev.openchannel.radio.RadioCommands.Result;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.radio.RadioNetwork.Listener;
import dev.openchannel.radio.RadioNetwork.RadioDevice;
import dev.openchannel.radio.RadioPresets;
import dev.openchannel.radio.RadioTarget;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModDataComponents;
import dev.openchannel.voice.AudioRouting;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BlockRadioTests {
    private static final FrequencyBand BAND = OpenChannelConfig.DEFAULT_BAND;
    private static final Frequency F = Frequency.ofHundredths(9835);
    private static final BlockPos RELATIVE = new BlockPos(1, 1, 1);

    private static RadioBlockEntity place(GameTestHelper helper, BlockPos relative) {
        helper.setBlock(relative, ModBlocks.RADIO.get());
        return (RadioBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(relative));
    }

    @GameTest(template = "empty")
    public static void placedRadioJoinsAndLeavesTheNetwork(GameTestHelper helper) {
        RadioBlockEntity radio = place(helper, RELATIVE);
        helper.runAfterDelay(1, () -> {
            UUID id = radio.radioId();
            check(helper, id != null, "a placed radio gets an id when it loads");
            check(helper, BlockRadioRegistry.get(id) == radio, "it is listed while loaded");

            radio.setFrequency(F);
            check(helper, BlockRadioRegistry.devices(BAND).stream().noneMatch(d -> d.id().equals(id)), "switched off: not on the network");
            radio.setOn(true);
            RadioDevice device = BlockRadioRegistry.devices(BAND).stream().filter(d -> d.id().equals(id)).findFirst().orElse(null);
            check(helper, device != null, "switched on: on the network");
            check(helper, device.holder() == null && device.receives() && !device.transmits(), "a speaker: receives, never transmits");
            check(helper, device.frequency().equals(F), "on its frequency");

            helper.setBlock(RELATIVE, Blocks.AIR);
            check(helper, BlockRadioRegistry.get(id) == null, "breaking it takes it off the network");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void copiedPlacedRadioGetsItsOwnId(GameTestHelper helper) {
        RadioBlockEntity original = place(helper, RELATIVE);
        RadioBlockEntity copy = place(helper, new BlockPos(1, 1, 0));
        helper.runAfterDelay(1, () -> {
            UUID originalId = original.radioId();

            copy.onChunkUnloaded();
            CompoundTag tag = new CompoundTag();
            tag.putUUID("radio_id", originalId);
            copy.loadWithComponents(tag, helper.getLevel().registryAccess());
            copy.onLoad();

            check(helper, originalId.equals(original.radioId()), "the original keeps its id");
            check(helper, copy.radioId() != null && !copy.radioId().equals(originalId), "the copy gets a fresh one");
            check(helper, BlockRadioRegistry.get(originalId) == original && BlockRadioRegistry.get(copy.radioId()) == copy,
                    "both are listed under their own id");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void breakingKeepsTheSettingsAndPlacingRestoresThem(GameTestHelper helper) {
        RadioBlockEntity radio = place(helper, RELATIVE);
        helper.runAfterDelay(1, () -> {
            radio.setFrequency(F);
            radio.setPresets(RadioPresets.EMPTY.with(2, Frequency.ofHundredths(4200)));
            radio.setOn(true);
            BlockPos pos = helper.absolutePos(RELATIVE);
            BlockState state = helper.getLevel().getBlockState(pos);

            List<ItemStack> drops = Block.getDrops(state, helper.getLevel(), pos, radio);
            check(helper, drops.size() == 1 && drops.get(0).is(ModBlocks.RADIO_ITEM.get()), "it drops one radio item");
            ItemStack drop = drops.get(0);
            check(helper, F.equals(drop.get(ModDataComponents.FREQUENCY.get())), "the item keeps the frequency");
            check(helper, radio.presets().equals(drop.get(ModDataComponents.PRESETS.get())), "and the presets");
            check(helper, Boolean.TRUE.equals(drop.get(ModDataComponents.RADIO_ON.get())), "and whether it was on");
            check(helper, radio.radioId().equals(drop.get(ModDataComponents.RADIO_ID.get())), "and its id");

            RadioBlockEntity placedAgain = new RadioBlockEntity(pos, state);
            placedAgain.applyComponentsFromItemStack(drop);
            check(helper, placedAgain.storedFrequency().equals(F) && placedAgain.presets().equals(radio.presets())
                    && placedAgain.isOn(), "placing the item restores everything");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void placedRadioPlaysAloudToPlayersNearItButNotTheSpeaker(GameTestHelper helper) {
        UUID speaker = UUID.randomUUID(), near = UUID.randomUUID(), far = UUID.randomUUID(), withRadio = UUID.randomUUID();
        UUID placedId = UUID.randomUUID();
        var snapshot = RadioNetwork.Snapshot.of(List.of(
                new RadioDevice(UUID.randomUUID(), speaker, Level.OVERWORLD, Vec3.ZERO, F, true, true),
                new RadioDevice(UUID.randomUUID(), withRadio, Level.OVERWORLD, new Vec3(200, 0, 0), F, true, true),
                new RadioDevice(placedId, null, Level.OVERWORLD, new Vec3(10, 0, 0), F, false, true)
        ), List.of(
                new Listener(speaker, Level.OVERWORLD, new Vec3(9, 0, 0)),
                new Listener(near, Level.OVERWORLD, new Vec3(20, 0, 0)),
                new Listener(far, Level.OVERWORLD, new Vec3(100, 0, 0)),
                new Listener(withRadio, Level.OVERWORLD, new Vec3(200, 0, 0))
        ), 1000);

        AudioRouting.Plan plan = AudioRouting.plan(snapshot, speaker, 48);
        check(helper, plan.inEar().keySet().equals(Set.of(withRadio)), "carried radios still hear it in the ear: " + plan.inEar());
        check(helper, plan.speakers().size() == 1 && plan.speakers().get(0).radioId().equals(placedId), "the placed radio plays it");
        check(helper, plan.speakers().get(0).listeners().equals(Set.of(near)),
                "only players within hearing distance hear it, never the speaker: " + plan.speakers().get(0).listeners());
        check(helper, AudioRouting.plan(snapshot, near, 48).isEmpty(), "a player near a placed radio does not transmit through it");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void placedRadioCommandsNeedReachAndTheRightRadio(GameTestHelper helper) {
        RadioBlockEntity radio = place(helper, RELATIVE);
        helper.runAfterDelay(1, () -> {
            BlockPos pos = helper.absolutePos(RELATIVE);
            RadioTarget target = new RadioTarget.Placed(pos, radio.radioId());

            Player close = helper.makeMockPlayer(GameType.SURVIVAL);
            close.setPos(Vec3.atCenterOf(pos).add(1.5, 0, 0));
            check(helper, RadioCommands.setFrequency(close, target, F, BAND) == Result.OK, "a player next to it can tune it");
            check(helper, radio.storedFrequency().equals(F), "the placed radio is now on 98.35");
            check(helper, RadioCommands.setPower(close, target, true) == Result.OK && radio.isOn(), "and switch it on");
            check(helper, RadioCommands.setPreset(close, target, 0, Optional.of(F), BAND) == Result.OK
                    && radio.presets().get(0).equals(Optional.of(F)), "and save presets on it");

            Player away = helper.makeMockPlayer(GameType.SURVIVAL);
            away.setPos(Vec3.atCenterOf(pos).add(40, 0, 0));
            check(helper, RadioCommands.setPower(away, target, false) == Result.TOO_FAR && radio.isOn(), "a player far away cannot");

            RadioTarget wrongId = new RadioTarget.Placed(pos, UUID.randomUUID());
            check(helper, RadioCommands.setPower(close, wrongId, false) == Result.RADIO_NOT_FOUND,
                    "a command meant for a radio that was replaced does nothing");
            RadioTarget empty = new RadioTarget.Placed(pos.above(), radio.radioId());
            check(helper, RadioCommands.setPower(close, empty, false) == Result.RADIO_NOT_FOUND, "nothing there: nothing happens");
            helper.succeed();
        });
    }
}

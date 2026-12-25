package dev.openchannel.item;

import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.RadioPresets;
import dev.openchannel.radio.Split;
import dev.openchannel.registry.ModDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

public class HandheldRadioItem extends Item {
    public static Consumer<InteractionHand> closeUpOpener = hand -> {};

    public HandheldRadioItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);

        if (player.isSecondaryUseActive()) {
            if (level.isClientSide) closeUpOpener.accept(hand);
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }

        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResultHolder.pass(stack);
        }

        if (!level.isClientSide) {
            boolean on = !isOn(stack);
            stack.set(ModDataComponents.RADIO_ON.get(), on);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, 0.3f, on ? 0.9f : 0.6f);
            player.displayClientMessage(on
                    ? Component.translatable("message.openchannel.radio_on", shown(stack))
                            .withStyle(ChatFormatting.GREEN)
                    : Component.translatable("message.openchannel.radio_off").withStyle(ChatFormatting.GRAY), true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || oldStack.getItem() != newStack.getItem();
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.openchannel.frequency", shown(stack))
                .withStyle(ChatFormatting.GRAY));
        RadioPresets presets = presets(stack);
        if (!presets.isEmpty()) {
            List<String> names = new java.util.ArrayList<>();
            boolean anySplit = false;
            for (int slot = 0; slot < RadioPresets.SLOTS; slot++) {
                names.add((slot + 1) + ": " + presetShown(stack, slot, "-"));
                anySplit |= splitPresets(stack).get(slot).on();
            }
            if (anySplit) {
                for (String name : names) {
                    tooltip.add(Component.translatable("tooltip.openchannel.preset", name).withStyle(ChatFormatting.GRAY));
                }
            } else {
                tooltip.add(Component.translatable("tooltip.openchannel.presets", String.join("  ", names))
                        .withStyle(ChatFormatting.GRAY));
            }
        }
        if (stack.has(ModDataComponents.SCRAMBLER_CODE.get())) {
            tooltip.add(Component.translatable("tooltip.openchannel.scrambler").withStyle(ChatFormatting.GRAY));
        }
        tooltip.add(isOn(stack)
                ? Component.translatable("tooltip.openchannel.on").withStyle(ChatFormatting.GREEN)
                : Component.translatable("tooltip.openchannel.off").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("tooltip.openchannel.hint_toggle").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("tooltip.openchannel.hint_tune").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("tooltip.openchannel.hint_scroll").withStyle(ChatFormatting.DARK_GRAY));
    }

    public static boolean isRadio(ItemStack stack) {
        return stack.getItem() instanceof HandheldRadioItem;
    }

    public static boolean isOn(ItemStack stack) {
        return Boolean.TRUE.equals(stack.get(ModDataComponents.RADIO_ON.get()));
    }

    public static Frequency frequency(ItemStack stack) {
        return OpenChannelConfig.bandOrDefault().clamp(storedFrequency(stack));
    }

    public static RadioPresets presets(ItemStack stack) {
        return stack.getOrDefault(ModDataComponents.PRESETS.get(), RadioPresets.EMPTY);
    }

    public static Split split(ItemStack stack) {
        return stack.getOrDefault(ModDataComponents.SPLIT.get(), Split.OFF);
    }

    public static Split.Presets splitPresets(ItemStack stack) {
        return stack.getOrDefault(ModDataComponents.SPLIT_PRESETS.get(), Split.Presets.EMPTY);
    }

    public static Frequency sendFrequency(ItemStack stack) {
        Split split = split(stack);
        return split.on() ? OpenChannelConfig.bandOrDefault().clamp(split.send().get()) : frequency(stack);
    }

    public static Frequency tunedFrequency(ItemStack stack) {
        return split(stack).tunesSend() ? sendFrequency(stack) : frequency(stack);
    }

    public static String shown(ItemStack stack) {
        Split split = split(stack);
        return (split.on() ? split.withSend(sendFrequency(stack)) : split).shown(frequency(stack));
    }

    public static String presetShown(ItemStack stack, int slot, String empty) {
        return presets(stack).get(slot).map(splitPresets(stack).get(slot)::shown).orElse(empty);
    }

    @Nullable
    public static UUID id(ItemStack stack) {
        return stack.get(ModDataComponents.RADIO_ID.get());
    }

    public static Frequency storedFrequency(ItemStack stack) {
        return stack.getOrDefault(ModDataComponents.FREQUENCY.get(), Frequency.ofHundredths(0));
    }
}

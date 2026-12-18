package dev.openchannel.item;

import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.BandPlan;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;

import java.util.List;

public final class RadioStatus {
    private RadioStatus() {}

    public static final int SIGNAL_BARS = 4;

    public static List<Component> lines(ItemStack radio, boolean transmitting, boolean receiving, float signal) {
        Frequency frequency = HandheldRadioItem.frequency(radio);
        boolean on = HandheldRadioItem.isOn(radio);
        int preset = HandheldRadioItem.presets(radio).indexOf(frequency);

        MutableComponent first = Component.literal(BandPlan.DEFAULT.display(frequency)).withStyle(ChatFormatting.WHITE);
        if (preset >= 0) {
            first.append(Component.literal("  "))
                    .append(Component.translatable("hud.openchannel.preset", preset + 1).withStyle(ChatFormatting.YELLOW));
        }

        MutableComponent second = on
                ? Component.translatable("hud.openchannel.on").withStyle(ChatFormatting.GREEN)
                : Component.translatable("hud.openchannel.off").withStyle(ChatFormatting.GRAY);
        if (on && transmitting) {
            second.append(Component.literal("  ")).append(Component.translatable("hud.openchannel.tx").withStyle(ChatFormatting.RED));
        }
        if (on && receiving) {
            second.append(Component.literal("  ")).append(Component.translatable("hud.openchannel.rx").withStyle(ChatFormatting.AQUA))
                    .append(Component.literal(" ")).append(signalBars(signal));
        }
        return List.of(first, second);
    }

    public static int litBars(float signal) {
        return Math.clamp((int) Math.ceil(signal * SIGNAL_BARS), 1, SIGNAL_BARS);
    }

    public static Component signalBars(float signal) {
        int lit = litBars(signal);
        return Component.literal("|".repeat(lit)).withStyle(ChatFormatting.AQUA)
                .append(Component.literal("|".repeat(SIGNAL_BARS - lit)).withStyle(ChatFormatting.DARK_GRAY));
    }
}

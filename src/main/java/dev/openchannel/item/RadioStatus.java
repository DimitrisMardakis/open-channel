package dev.openchannel.item;

import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.CarriedRadio;
import dev.openchannel.radio.RadioPresets;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Locale;

public final class RadioStatus {
    private RadioStatus() {}

    public static final int SIGNAL_BARS = 4;

    public static List<Component> lines(ItemStack radio, boolean transmitting, boolean receiving, float signal) {
        return lines(radio, transmitting, receiving, signalBars(signal));
    }

    public static List<Component> lines(ItemStack radio, boolean transmitting, boolean receiving, Component signal) {
        Frequency frequency = HandheldRadioItem.frequency(radio);
        boolean on = HandheldRadioItem.isOn(radio), split = HandheldRadioItem.split(radio).on();
        RadioPresets presets = HandheldRadioItem.presets(radio);
        int active = CarriedRadio.activePreset(radio);
        int preset = presets.get(active).filter(frequency::equals).isPresent() ? active : presets.indexOf(frequency);

        MutableComponent first = Component.literal((split ? "RX " : "") + BandPlan.DEFAULT.display(frequency)).withStyle(ChatFormatting.WHITE);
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
                    .append(Component.literal(" ")).append(signal);
        }
        if (!split) return List.of(first, second);
        return List.of(first, Component.literal("TX " + BandPlan.DEFAULT.display(HandheldRadioItem.sendFrequency(radio)))
                .withStyle(ChatFormatting.WHITE), second);
    }

    public static int litBars(float signal) {
        return Math.clamp((int) Math.ceil(signal * SIGNAL_BARS), 1, SIGNAL_BARS);
    }

    public static Component signalDb(float spareDb) {
        if (Float.isNaN(spareDb)) return Component.empty();
        return Component.translatable("hud.openchannel.signal_db", String.format(Locale.ROOT, "%.1f", spareDb))
                .withStyle(ChatFormatting.AQUA);
    }

    public static Component signalBars(float signal) {
        int lit = litBars(signal);
        return Component.literal("|".repeat(lit)).withStyle(ChatFormatting.AQUA)
                .append(Component.literal("|".repeat(SIGNAL_BARS - lit)).withStyle(ChatFormatting.DARK_GRAY));
    }
}

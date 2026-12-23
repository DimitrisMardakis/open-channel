package dev.openchannel.rack;

import net.minecraft.world.item.ItemStack;

public record Gauge(String name, float u, float v, Reading reading) {
    public static final float WIDTH = 6f;
    public static final float HEIGHT = 3.4f;

    @FunctionalInterface
    public interface Reading {
        double of(ItemStack stack, int status);
    }

    public double fraction(ItemStack stack, int status) {
        return Math.clamp(reading.of(stack, status), 0.0, 1.0);
    }
}

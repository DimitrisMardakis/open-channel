package dev.openchannel.rack;

import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public record Lamp(String name, float u, float v, Glow glow) {
    public static final float HALF = 0.25f;
    public static final int WORKING = 1;

    public enum Color { GREEN, RED, AMBER }

    @FunctionalInterface
    public interface Lit {
        boolean lit(ItemStack stack, int status);
    }

    @FunctionalInterface
    public interface Glow {
        @Nullable
        Color of(ItemStack stack, int status);
    }

    public static boolean working(int status) {
        return (status & WORKING) != 0;
    }

    public boolean lit(ItemStack stack, int status) {
        return glow.of(stack, status) != null;
    }
}

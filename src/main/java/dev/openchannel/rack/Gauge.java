package dev.openchannel.rack;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

public record Gauge(String name, float u, float v, float size, Scale scale, Reading reading, Words words) {
    private static final float WIDTH = 5.2f;
    private static final float HEIGHT = 3f;

    public enum Scale { WIDE, NARROW, LOSS, SIGNAL }

    @FunctionalInterface
    public interface Reading {
        double of(ItemStack stack, int status);
    }

    @FunctionalInterface
    public interface Words {
        Component of(ItemStack stack, int status);
    }

    public boolean covers(float u, float v) {
        return Math.abs(this.u - u) <= halfWidth() && Math.abs(this.v - v) <= halfHeight();
    }

    public float halfWidth() {
        return WIDTH / 2 * size;
    }

    public float halfHeight() {
        return HEIGHT / 2 * size;
    }

    public Component describe(ItemStack stack, int status) {
        return Component.translatable("message.openchannel.control_value", name, words.of(stack, status));
    }

    public double fraction(ItemStack stack, int status) {
        return Math.clamp(reading.of(stack, status), 0.0, 1.0);
    }
}

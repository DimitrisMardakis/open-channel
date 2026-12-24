package dev.openchannel.rack;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.ToDoubleFunction;

public record Display(Size size, float u, float v, Text text, @Nullable ToDoubleFunction<ItemStack> needle) {
    public Display(Size size, float u, float v, Text text) {
        this(size, u, v, text, null);
    }

    public enum Size {
        DIAL("dial", 7.6f * Surplus.DIAL_SIZE, 2.5f * Surplus.DIAL_SIZE),
        SMALL("display", 7f, 1.7f),
        LARGE("monitor", 12f, 4.6f),
        PAPER("paper", 12f, 5.6f),
        NOTE("note", 7.4f, 3.5f),
        SLIP("slip", 5.4f, 1.8f),
        STRIP("strip", 11.6f, 1.8f);

        private final String model;
        private final float width;
        private final float height;

        Size(String model, float width, float height) {
            this.model = model;
            this.width = width;
            this.height = height;
        }

        public boolean isPaper() {
            return this == PAPER || this == NOTE || oneLine();
        }

        public boolean oneLine() {
            return this == SLIP || this == STRIP;
        }

        public String model() {
            return model;
        }

        public float width() {
            return width;
        }

        public float height() {
            return height;
        }
    }

    @FunctionalInterface
    public interface Text {
        List<Component> lines(ItemStack stack, List<Component> readout);
    }
}

package dev.openchannel.rack;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.List;

public record Display(Size size, float u, float v, Text text) {
    public enum Size {
        SMALL("display", 7f, 1.7f),
        LARGE("monitor", 12f, 4.6f);

        private final String model;
        private final float width;
        private final float height;

        Size(String model, float width, float height) {
            this.model = model;
            this.width = width;
            this.height = height;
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

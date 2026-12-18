package dev.openchannel.item;

import dev.openchannel.block.LatticeCable;
import net.minecraft.world.item.Item;

public class TestCableItem extends Item {
    private final LatticeCable cable;

    public TestCableItem(Properties properties, LatticeCable cable) {
        super(properties);
        this.cable = cable;
    }

    public LatticeCable cable() {
        return cable;
    }
}

package dev.openchannel.rack;

import net.minecraft.world.item.Item;

public class RackModuleItem extends Item {
    private final ModuleSize size;
    private final ModuleBehaviour behaviour;

    public RackModuleItem(Properties properties, ModuleSize size) {
        this(properties, size, ModuleBehaviour.NONE);
    }

    public RackModuleItem(Properties properties, ModuleSize size, ModuleBehaviour behaviour) {
        super(properties);
        this.size = size;
        this.behaviour = behaviour;
    }

    public ModuleSize size() {
        return size;
    }

    public ModuleBehaviour behaviour() {
        return behaviour;
    }
}

package dev.openchannel.power;

import dev.openchannel.registry.ModBlocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

//every ac device exposes a plain FE input, which is what power grid's device connector pushes into
public final class ACDevices {
    private ACDevices() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(ACDevices::capabilities);
    }

    private static void capabilities(RegisterCapabilitiesEvent event) {
        device(event, ModBlocks.MAINFRAME_BLOCK_ENTITY.get());
        device(event, ModBlocks.RACK_BLOCK_ENTITY.get());
        device(event, ModBlocks.ANTENNA_BLOCK_ENTITY.get());
    }

    private static <T extends BlockEntity & ACDevice> void device(RegisterCapabilitiesEvent event,
                                                                  BlockEntityType<T> type) {
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, type, (device, side) -> device.energyInput());
    }
}

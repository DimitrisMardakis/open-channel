package dev.openchannel.rack.modules;

import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.Hearing;
import dev.openchannel.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

public final class Receiver {
    public static final int RF_IN = 0;
    public static final int AUDIO_OUT = 0;

    private Receiver() {}

    public static ModuleBehaviour behaviour() {
        return RadioPanel.on(ModuleBehaviour.builder(), "Hearing")
                .status(Receiver::statusOf)
                .jack("RF", RadioPanel.SOCKET_LEFT, RadioPanel.SOCKET_V, RF_IN, 1)
                .jack("Audio", RadioPanel.SOCKET_RIGHT, RadioPanel.SOCKET_V, 1, AUDIO_OUT)
                .routing((port, in, config, out) -> {})
                .unchained()
                .build();
    }

    private static int statusOf(ServerLevel level, ModuleNode.Id id, ItemStack stack) {
        if (!ModuleRadio.isOn(stack)) return 0;
        RackModuleStore store = RackModuleStore.of(level);
        UUID site = store.siteOf(id.rack());
        BlockPos base = site == null ? null : store.hearingBase(site, id);
        UUID tower = base == null ? null : AntennaStore.of(level).idAt(base);
        boolean hears = tower != null && Hearing.now(level).at(tower, ModuleRadio.frequencyOf(stack));
        return Lamp.WORKING | (hears ? RadioPanel.GOOD : 0);
    }

    public static boolean isReceiver(ItemStack stack) {
        return stack.is(ModItems.RECEIVER.get());
    }
}

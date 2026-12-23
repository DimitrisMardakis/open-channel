package dev.openchannel.rack.modules;

import dev.openchannel.rack.Gauge;
import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.Hearing;
import dev.openchannel.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

public final class Receiver {
    public static final int RF_IN = 0;
    public static final int AUDIO_OUT = 0;

    private Receiver() {}

    public static ModuleBehaviour behaviour() {
        return RadioPanel.on(ModuleBehaviour.builder(), "Hearing", RadioPanel.RECEIVER)
                .surplus()
                .gauge("Signal", 10.55f, 1.75f, 0.74f, Gauge.Scale.SIGNAL,
                        (stack, status) -> (double) RadioPanel.signalLevel(status) / RadioPanel.SIGNAL_LEVELS,
                        (stack, status) -> signal(status))
                .status(Receiver::statusOf)
                .jack("RF", RadioPanel.SOCKET_LEFT, RadioPanel.SOCKET_V, RF_IN, 1)
                .jack("Audio", RadioPanel.SOCKET_RIGHT, RadioPanel.SOCKET_V, 1, AUDIO_OUT)
                .routing((port, in, config, out) -> {})
                .unchained()
                .build();
    }

    private static Component signal(int status) {
        if (!Lamp.working(status)) return Component.translatable("message.openchannel.signal_off");
        int level = RadioPanel.signalLevel(status);
        return level == 0 ? Component.translatable("message.openchannel.signal_none")
                : Component.translatable("message.openchannel.signal_level", 100 * level / RadioPanel.SIGNAL_LEVELS);
    }

    private static int statusOf(ServerLevel level, ModuleNode.Id id, ItemStack stack) {
        if (!ModuleRadio.isOn(stack)) return 0;
        RackModuleStore store = RackModuleStore.of(level);
        UUID site = store.siteOf(id.rack());
        BlockPos base = site == null ? null : store.hearingBase(site, id);
        UUID tower = base == null ? null : AntennaStore.of(level).idAt(base);
        Hearing.Heard heard = tower == null ? null : Hearing.now(level).heardAt(tower, ModuleRadio.frequencyOf(stack));
        return Lamp.WORKING | (heard == null ? 0 : RadioPanel.GOOD | RadioPanel.signalBits(heard.quality()));
    }

    public static boolean isReceiver(ItemStack stack) {
        return stack.is(ModItems.RECEIVER.get());
    }
}

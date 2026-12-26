package dev.openchannel;

import com.mojang.logging.LogUtils;
import dev.openchannel.block.AntennaUpkeep;
import dev.openchannel.block.BlockRadioRegistry;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.network.ModNetwork;
import dev.openchannel.power.ACDevices;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModCreativeTabs;
import dev.openchannel.registry.ModDataComponents;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.SignalCommands;
import dev.openchannel.signal.SignalSync;
import dev.openchannel.signal.WorldTerrain;
import dev.openchannel.world.SableSupport;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import org.slf4j.Logger;

@Mod(OpenChannel.MOD_ID)
public final class OpenChannel {
    public static final String MOD_ID = "openchannel";
    public static final Logger LOGGER = LogUtils.getLogger();

    public OpenChannel(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, OpenChannelConfig.SPEC);

        ModDataComponents.register(modBus);
        ModItems.register(modBus);
        ModBlocks.register(modBus);
        ACDevices.register(modBus);
        ModCreativeTabs.register(modBus);
        BlockRadioRegistry.init();
        AntennaUpkeep.init();
        ModNetwork.register(modBus);
        RadioNetwork.register();
        SignalSync.register();
        WorldTerrain.register();
        SignalCommands.register();
        dev.openchannel.station.StationBroadcaster.register();
        dev.openchannel.station.StationBlock.init();
        dev.openchannel.block.RackBlock.init();
        dev.openchannel.block.SneakClicks.register();
        SableSupport.install();

        LOGGER.info("Open Channel {} loading", container.getModInfo().getVersion());
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}

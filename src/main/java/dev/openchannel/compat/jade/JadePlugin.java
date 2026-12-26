package dev.openchannel.compat.jade;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
import net.minecraft.resources.ResourceLocation;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;

@WailaPlugin
public class JadePlugin implements IWailaPlugin {
    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(new RackModules(), RackBlock.class);
    }

    public static class RackModules implements IBlockComponentProvider {
        private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(OpenChannel.MOD_ID, "rack_modules");

        @Override
        public ResourceLocation getUid() {
            return ID;
        }

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor looking, IPluginConfig config) {
            if (!(looking.getBlockEntity() instanceof RackBlockEntity rack)) return;
            RackTooltip.lines(rack, looking.getHitResult()).forEach(tooltip::add);
        }
    }
}

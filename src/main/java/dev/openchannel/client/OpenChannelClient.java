package dev.openchannel.client;

import dev.openchannel.OpenChannel;
import dev.openchannel.config.OpenChannelClientConfig;
import dev.openchannel.item.HandheldRadioItem;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.SignalStrength;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemProperties;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;


@Mod(value = OpenChannel.MOD_ID, dist = Dist.CLIENT)
public final class OpenChannelClient {
    public OpenChannelClient(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, OpenChannelClientConfig.SPEC);
        modBus.addListener(OpenChannelClient::clientSetup);
        RadioControls.register(modBus);
        RadioHud.register(modBus);
        CableHover.register();
        ControlInput.register();
        CableRenderer.register();
        CableColouring.register();
        PartBuffers.register();
        modBus.addListener(net.neoforged.neoforge.client.event.ModelEvent.ModifyBakingResult.class, RackModel::wrap);
        modBus.addListener(net.neoforged.neoforge.client.event.ModelEvent.ModifyBakingResult.class, AimedAntennaModel::wrap);
        modBus.addListener(net.neoforged.neoforge.client.event.ModelEvent.RegisterAdditional.class, AimedAntennaModel::ask);
        AimScreen.register();
        HandheldRenderer.register(modBus);
        HandheldScreen.register();
        DraftScreen.register();
        NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.client.event.RenderHighlightEvent.Block.class,
                StationRenderer::outline);
        NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.client.event.RenderHighlightEvent.Block.class,
                DraftOutline::draw);
        modBus.addListener(net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers.class,
                event -> {
                    event.registerBlockEntityRenderer(dev.openchannel.registry.ModBlocks.RACK_BLOCK_ENTITY.get(),
                            RackRenderer::new);
                    event.registerBlockEntityRenderer(dev.openchannel.registry.ModBlocks.RADIO_BLOCK_ENTITY.get(),
                            RadioRenderer::new);
                    event.registerBlockEntityRenderer(dev.openchannel.registry.ModBlocks.MAINFRAME_BLOCK_ENTITY.get(),
                            MainframeRenderer::new);
                    event.registerBlockEntityRenderer(dev.openchannel.registry.ModBlocks.STATION_BLOCK_ENTITY.get(),
                            StationRenderer::new);
                });

        dev.openchannel.network.RadioPayloads.ShowCode.shown = (id, code) -> {
            if (Minecraft.getInstance().screen instanceof FrequencyScreen window) window.showCode(id, code);
        };
        HandheldRadioItem.closeUpOpener = HandheldScreen::open;
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> {
            SignalStrength.clear();
            dev.openchannel.voice.ChannelAudio.clear();
            dev.openchannel.voice.RadioAudio.clear();
            dev.openchannel.voice.Howl.clear();
            dev.openchannel.signal.SignalFilter.clear();
            dev.openchannel.signal.SignalPitch.clear();
        });
    }

    private static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ItemProperties.register(ModItems.HANDHELD_RADIO.get(), OpenChannel.id("on"),
                (stack, level, entity, seed) -> HandheldRadioItem.isOn(stack) ? 1f : 0f));
    }
}

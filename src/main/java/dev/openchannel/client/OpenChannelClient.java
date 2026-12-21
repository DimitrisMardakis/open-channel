package dev.openchannel.client;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.RadioBlock;
import dev.openchannel.block.RadioBlockEntity;
import dev.openchannel.config.OpenChannelClientConfig;
import dev.openchannel.item.HandheldRadioItem;
import dev.openchannel.radio.RadioCommands;
import dev.openchannel.radio.RadioState;
import dev.openchannel.radio.RadioTarget;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.SignalStrength;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.UUID;

@Mod(value = OpenChannel.MOD_ID, dist = Dist.CLIENT)
public final class OpenChannelClient {
    public OpenChannelClient(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, OpenChannelClientConfig.SPEC);
        modBus.addListener(OpenChannelClient::clientSetup);
        RadioControls.register(modBus);
        RadioHud.register(modBus);
        CableHover.register();
        modBus.addListener(net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers.class,
                event -> event.registerBlockEntityRenderer(dev.openchannel.registry.ModBlocks.RACK_BLOCK_ENTITY.get(),
                        RackRenderer::new));
        modBus.addListener(net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers.class,
                event -> event.registerBlockEntityRenderer(
                        dev.openchannel.registry.ModBlocks.STATION_BLOCK_ENTITY.get(), StationRenderer::new));

        HandheldRadioItem.frequencyScreenOpener = OpenChannelClient::openHandheldWindow;
        RadioBlock.windowOpener = (pos, player) -> openPlacedWindow(pos);
        dev.openchannel.block.RackBlock.frequencyOpener = OpenChannelClient::openModuleWindow;
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> {
            SignalStrength.clear();
            dev.openchannel.voice.ChannelAudio.clear();
            dev.openchannel.voice.RadioAudio.clear();
            dev.openchannel.signal.SignalFilter.clear();
        });
    }

    public static void openControllerWindow(dev.openchannel.radio.ControllerView view,
                                            net.neoforged.neoforge.network.handling.IPayloadContext context) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof FrequencyListScreen list) {
            if (list.host() instanceof ControllerScreen open) {
                open.update(view);
                list.update();
            }
        } else if (minecraft.screen instanceof ControllerScreen open) {
            open.update(view);
        } else {
            minecraft.setScreen(new ControllerScreen(view));
        }
    }

    private static void openHandheldWindow(InteractionHand hand) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) return;
        ItemStack stack = minecraft.player.getItemInHand(hand);
        UUID id = HandheldRadioItem.isRadio(stack) ? HandheldRadioItem.id(stack) : null;
        if (id == null) return;

        minecraft.setScreen(new FrequencyScreen(new RadioTarget.Carried(id), () -> {
            if (minecraft.player == null) return null;
            ItemStack held = minecraft.player.getItemInHand(hand);
            return HandheldRadioItem.isRadio(held) && id.equals(HandheldRadioItem.id(held)) ? RadioState.of(held) : null;
        }));
    }

    private static void openModuleWindow(BlockPos pos, int bay) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;
        minecraft.setScreen(new FrequencyScreen(new RadioTarget.Module(pos, bay), () -> {
            if (minecraft.level == null || minecraft.player == null) return null;
            if (!(minecraft.level.getBlockEntity(pos) instanceof dev.openchannel.block.RackBlockEntity rack)) return null;
            if (!dev.openchannel.rack.modules.ModuleRadio.tunable(rack.moduleAt(bay))) return null;
            if (!minecraft.player.canInteractWithBlock(pos, RadioCommands.PLACED_REACH_ALLOWANCE)) return null;
            return dev.openchannel.rack.modules.ModuleRadio.stateOf(rack.moduleAt(bay));
        }));
    }

    private static void openPlacedWindow(BlockPos pos) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || !(minecraft.level.getBlockEntity(pos) instanceof RadioBlockEntity radio)) return;
        UUID id = radio.radioId();
        if (id == null) return;

        minecraft.setScreen(new FrequencyScreen(new RadioTarget.Placed(pos, id), () -> {
            if (minecraft.level == null || minecraft.player == null) return null;
            if (!(minecraft.level.getBlockEntity(pos) instanceof RadioBlockEntity current)) return null;
            if (!id.equals(current.radioId())) return null;
            return minecraft.player.canInteractWithBlock(pos, RadioCommands.PLACED_REACH_ALLOWANCE) ? current : null;
        }));
    }

    private static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ItemProperties.register(ModItems.HANDHELD_RADIO.get(), OpenChannel.id("on"),
                (stack, level, entity, seed) -> HandheldRadioItem.isOn(stack) ? 1f : 0f));
    }
}

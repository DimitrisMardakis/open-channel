package dev.openchannel.client;

import dev.openchannel.OpenChannel;
import dev.openchannel.config.OpenChannelClientConfig;
import dev.openchannel.item.RadioStatus;
import dev.openchannel.voice.RadioActivity;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

import java.util.List;

public final class RadioHud {
    private static final int HOTBAR_HALF_WIDTH = 91;
    private static final int GAP = 6;
    private static final int OFFHAND_SLOT_WIDTH = 29;
    private static final int ATTACK_INDICATOR_WIDTH = 24;

    private RadioHud() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(RegisterGuiLayersEvent.class, event ->
                event.registerAbove(VanillaGuiLayers.HOTBAR, OpenChannel.id("radio_hud"), RadioHud::render));
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.options.hideGui || minecraft.player.isSpectator()) return;
        if (!OpenChannelClientConfig.SPEC.isLoaded() || !OpenChannelClientConfig.HUD_ENABLED.get()) return;

        ItemStack radio = RadioControls.heldRadio(minecraft.player);
        if (radio.isEmpty()) return;

        long now = System.currentTimeMillis();
        Component signal = OpenChannelClientConfig.HUD_SIGNAL_IN_DB.get()
                ? RadioStatus.signalDb(RadioActivity.receiveSpareDb())
                : RadioStatus.signalBars(RadioActivity.receiveQuality());
        List<Component> lines = RadioStatus.lines(radio,
                RadioActivity.isTransmitting(now), RadioActivity.isReceiving(now), signal);

        int x = graphics.guiWidth() / 2 + HOTBAR_HALF_WIDTH + GAP;
        if (minecraft.player.getMainArm() == HumanoidArm.LEFT && !minecraft.player.getOffhandItem().isEmpty()) {
            x += OFFHAND_SLOT_WIDTH;
        }
        if (minecraft.options.attackIndicator().get() == AttackIndicatorStatus.HOTBAR) x += ATTACK_INDICATOR_WIDTH;
        int y = graphics.guiHeight() - lines.size() * (minecraft.font.lineHeight + 1);

        x += OpenChannelClientConfig.HUD_OFFSET_X.get();
        y += OpenChannelClientConfig.HUD_OFFSET_Y.get();
        for (Component line : lines) {
            graphics.drawString(minecraft.font, line, x, y, 0xFFFFFFFF, true);
            y += minecraft.font.lineHeight + 1;
        }
    }
}

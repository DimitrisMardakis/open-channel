package dev.openchannel.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.openchannel.item.HandheldRadioItem;
import dev.openchannel.network.RadioPayloads;
import dev.openchannel.radio.CarriedRadio;
import dev.openchannel.radio.RadioTarget;
import dev.openchannel.voice.RadioActivity;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.IKeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.UUID;

public final class RadioControls {
    private static final String CATEGORY = "key.categories.openchannel";
    public static final int LARGE_STEP = 100;

    private static final IKeyConflictContext MODIFIER_CONTEXT = new IKeyConflictContext() {
        @Override
        public boolean isActive() {
            return KeyConflictContext.IN_GAME.isActive();
        }

        @Override
        public boolean conflicts(IKeyConflictContext other) {
            return false;
        }
    };

    public static final KeyMapping FREQUENCY_UP = new KeyMapping("key.openchannel.frequency_up",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UP, CATEGORY);
    public static final KeyMapping FREQUENCY_DOWN = new KeyMapping("key.openchannel.frequency_down",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_DOWN, CATEGORY);
    public static final KeyMapping NEXT_PRESET = new KeyMapping("key.openchannel.next_preset",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT, CATEGORY);
    public static final KeyMapping LARGE_STEP_MODIFIER = new KeyMapping("key.openchannel.large_step",
            MODIFIER_CONTEXT, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_CONTROL, CATEGORY);

    private static double scrollRemainder;

    private RadioControls() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(RegisterKeyMappingsEvent.class, event -> {
            event.register(FREQUENCY_UP);
            event.register(FREQUENCY_DOWN);
            event.register(NEXT_PRESET);
            event.register(LARGE_STEP_MODIFIER);
        });
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> onClientTick());
        NeoForge.EVENT_BUS.addListener(InputEvent.MouseScrollingEvent.class, RadioControls::onScroll);
    }

    public static ItemStack heldRadio(Player player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (HandheldRadioItem.isRadio(stack)) return stack;
        }
        return ItemStack.EMPTY;
    }

    private static void onClientTick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) return;
        RadioActivity.carrying(CarriedRadio.quietest(minecraft.player));
        if (minecraft.screen != null) return;

        while (FREQUENCY_UP.consumeClick()) step(minecraft, 1);
        while (FREQUENCY_DOWN.consumeClick()) step(minecraft, -1);
        while (NEXT_PRESET.consumeClick()) {
            UUID id = heldRadioId(minecraft);
            if (id == null) continue;
            PacketDistributor.sendToServer(new RadioPayloads.NextPreset(new RadioTarget.Carried(id)));
            click(minecraft, 1.4f);
        }
    }

    private static void onScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.screen != null || !minecraft.options.keyShift.isDown()) return;
        if (heldRadio(minecraft.player).isEmpty()) return;

        event.setCanceled(true);
        scrollRemainder += event.getScrollDeltaY();
        int notches = (int) scrollRemainder;
        scrollRemainder -= notches;
        if (notches != 0) step(minecraft, notches);
    }

    private static void step(Minecraft minecraft, int direction) {
        UUID id = heldRadioId(minecraft);
        if (id == null) return;
        int steps = direction * (largeStepHeld(minecraft) ? LARGE_STEP : 1);
        PacketDistributor.sendToServer(new RadioPayloads.Step(new RadioTarget.Carried(id), steps));
        click(minecraft, direction > 0 ? 1.8f : 1.6f);
    }

    private static UUID heldRadioId(Minecraft minecraft) {
        ItemStack radio = heldRadio(minecraft.player);
        return radio.isEmpty() ? null : HandheldRadioItem.id(radio);
    }

    private static boolean largeStepHeld(Minecraft minecraft) {
        InputConstants.Key key = LARGE_STEP_MODIFIER.getKey();
        return key.getType() == InputConstants.Type.KEYSYM && key.getValue() != InputConstants.UNKNOWN.getValue()
                && InputConstants.isKeyDown(minecraft.getWindow().getWindow(), key.getValue());
    }

    private static void click(Minecraft minecraft, float pitch) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.15f));
    }
}

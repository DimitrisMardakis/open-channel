package dev.openchannel.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.openchannel.block.AimedAntennaBlock;
import dev.openchannel.block.AimedAntennaBlockEntity;
import dev.openchannel.block.AntennaAim;
import dev.openchannel.network.AimPayload;
import dev.openchannel.radio.RadioCommands;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

final class AimScreen extends Screen {
    private static final int TICKS_TO_OPEN = 5;
    private static final double PIXELS_PER_DEGREE = 1.5;
    private static final int SPAN = (int) (2 * AntennaAim.MOST_DEGREES * PIXELS_PER_DEGREE);
    private static final int EDGE = 10, TEXT_ROW = 14, BAR = 15, KNOB = 3, MARK = 15;
    private static final double SWING_SLACK = 2, TILT_SLACK = 6;
    private static final int PANEL = 0xFFC6C6C6, LIGHT = 0xFFFFFFFF, SHADOW = 0xFF555555, SLOT = 0xFF8B8B8B,
            SLOT_SHADOW = 0xFF373737, LABEL = 0xFF404040, LINE = 0xFF6F6F6F, OUTLINE = 0xFF000000;

    @Nullable
    private static BlockPos held;
    private static int heldFor;

    private final BlockPos antenna;
    private final BlockState state;
    private final AimedAntennaBlock block;
    private final AntennaAim before;
    private AntennaAim aim;
    private int left, top, slotLeft, slotTop, slotHeight;
    private boolean placedCursor, swinging, tilting, done;

    private AimScreen(BlockPos antenna, BlockState state, AimedAntennaBlock block, AntennaAim before) {
        super(block.getName());
        this.antenna = antenna;
        this.state = state;
        this.block = block;
        this.before = before;
        this.aim = before;
    }

    static void register() {
        AimedAntennaBlock.grabbed = pos -> {
            if (held != null) return;
            held = pos.immutable();
            heldFor = 0;
        };
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> hold());
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> held = null);
        NeoForge.EVENT_BUS.addListener(InputEvent.InteractionKeyMappingTriggered.class, event -> {
            if (held == null || !event.isUseItem()) return;
            event.setSwingHand(false);
            event.setCanceled(true);
        });
    }

    private static void hold() {
        Minecraft minecraft = Minecraft.getInstance();
        if (held == null) return;
        if (minecraft.level == null || minecraft.player == null || minecraft.screen != null || !minecraft.options.keyUse.isDown()) {
            held = null;
            return;
        }
        if (++heldFor != TICKS_TO_OPEN) return;
        if (!(minecraft.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
                || !hit.getBlockPos().equals(held)) return;
        BlockState state = minecraft.level.getBlockState(held);
        if (!(state.getBlock() instanceof AimedAntennaBlock block)) return;
        minecraft.setScreen(new AimScreen(held, state, block, AimedAntennaBlockEntity.aimAt(minecraft.level, held, state)));
    }

    @Override
    protected void init() {
        slotHeight = block.tilts() ? SPAN : BAR;
        left = (width - SPAN) / 2 - EDGE;
        top = (height - slotHeight) / 2 - EDGE - TEXT_ROW;
        slotLeft = left + EDGE;
        slotTop = top + EDGE + TEXT_ROW;
        if (placedCursor || minecraft == null) return;
        placedCursor = true;
        var window = minecraft.getWindow();
        GLFW.glfwSetCursorPos(window.getWindow(), knobX(before) * window.getScreenWidth() / window.getGuiScaledWidth(),
                knobY(before) * window.getScreenHeight() / window.getGuiScaledHeight());
    }

    private double knobX(AntennaAim at) {
        return slotLeft + SPAN / 2.0 + at.swing() * PIXELS_PER_DEGREE;
    }

    private double knobY(AntennaAim at) {
        return slotTop + slotHeight / 2.0 - (block.tilts() ? at.tilt() * PIXELS_PER_DEGREE : 0);
    }

    private void aimWith(double x, double y) {
        double step = hasShiftDown() ? AntennaAim.FINE_STEP_DEGREES : AntennaAim.STEP_DEGREES;
        swinging |= Math.abs(x - knobX(before)) > SWING_SLACK;
        tilting |= block.tilts() && Math.abs(y - knobY(before)) > TILT_SLACK;
        aim = new AntennaAim(
                swinging ? AntennaAim.nearest((x - slotLeft - SPAN / 2.0) / PIXELS_PER_DEGREE, step) : before.swing(),
                tilting ? AntennaAim.nearest((slotTop + slotHeight / 2.0 - y) / PIXELS_PER_DEGREE, step) : before.tilt());
    }

    @Override
    public void mouseMoved(double x, double y) {
        aimWith(x, y);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (minecraft == null || !minecraft.options.keyUse.matchesMouse(button)) return super.mouseReleased(x, y, button);
        letGo();
        return true;
    }

    @Override
    public boolean keyReleased(int key, int scanCode, int modifiers) {
        if (minecraft == null || !minecraft.options.keyUse.matches(key, scanCode)) return super.keyReleased(key, scanCode, modifiers);
        letGo();
        return true;
    }

    private void letGo() {
        if (done) return;
        done = true;
        if (!aim.equals(before)) PacketDistributor.sendToServer(new AimPayload(antenna, aim));
        onClose();
    }

    @Override
    public void tick() {
        if (minecraft == null || minecraft.player == null || minecraft.level == null) return;
        if (minecraft.level.getBlockState(antenna).getBlock() != block
                || !minecraft.player.canInteractWithBlock(antenna, RadioCommands.PLACED_REACH_ALLOWANCE)) {
            done = true;
            onClose();
        } else if (!stillHeld(minecraft)) {
            letGo();
        }
    }

    private static boolean stillHeld(Minecraft minecraft) {
        InputConstants.Key key = minecraft.options.keyUse.getKey();
        long window = minecraft.getWindow().getWindow();
        return switch (key.getType()) {
            case MOUSE -> GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
            case KEYSYM -> InputConstants.isKeyDown(window, key.getValue());
            case SCANCODE -> true;
        };
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int right = left + SPAN + 2 * EDGE, bottom = slotTop + slotHeight + EDGE + TEXT_ROW;
        graphics.fill(left - 1, top - 1, right + 1, bottom + 1, OUTLINE);
        graphics.fill(left, top, right, bottom, SHADOW);
        graphics.fill(left, top, right - 1, bottom - 1, LIGHT);
        graphics.fill(left + 1, top + 1, right - 1, bottom - 1, PANEL);

        int slotRight = slotLeft + SPAN, slotBottom = slotTop + slotHeight;
        graphics.fill(slotLeft - KNOB - 1, slotTop - KNOB - 1, slotRight + KNOB + 1, slotBottom + KNOB + 1, LIGHT);
        graphics.fill(slotLeft - KNOB - 1, slotTop - KNOB - 1, slotRight + KNOB, slotBottom + KNOB, SLOT_SHADOW);
        graphics.fill(slotLeft - KNOB, slotTop - KNOB, slotRight + KNOB, slotBottom + KNOB, SLOT);
        for (int degrees = (int) -AntennaAim.MOST_DEGREES; degrees <= AntennaAim.MOST_DEGREES; degrees += MARK) {
            AntennaAim mark = new AntennaAim(degrees, degrees);
            int x = (int) knobX(mark), y = (int) knobY(mark), length = degrees == 0 ? 0 : 4;
            graphics.fill(x, length == 0 ? slotTop : slotBottom - length, x + 1, slotBottom, LINE);
            if (block.tilts()) graphics.fill(slotLeft, y, length == 0 ? slotRight : slotLeft + length, y + 1, LINE);
        }

        int x = (int) knobX(aim), y = (int) knobY(aim), tall = block.tilts() ? KNOB : BAR / 2;
        graphics.fill(x - KNOB - 1, y - tall - 1, x + KNOB + 2, y + tall + 2, OUTLINE);
        graphics.fill(x - KNOB, y - tall, x + KNOB + 1, y + tall + 1, SHADOW);
        graphics.fill(x - KNOB, y - tall, x + KNOB, y + tall, LIGHT);
        graphics.fill(x - KNOB + 1, y - tall + 1, x + KNOB, y + tall, PANEL);

        centred(graphics, block.settings(state, aim), top + 6);
        centred(graphics, Component.translatable("screen.openchannel.aim_hint"), bottom - 13);
    }

    private void centred(GuiGraphics graphics, Component text, int y) {
        graphics.drawString(font, text, (width - font.width(text)) / 2, y, LABEL, false);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

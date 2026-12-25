package dev.openchannel.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.openchannel.item.HandheldRadioItem;
import dev.openchannel.network.RadioPayloads;
import dev.openchannel.rack.Control;
import dev.openchannel.rack.Controls;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.HandheldFront;
import dev.openchannel.radio.RadioState;
import dev.openchannel.radio.RadioTarget;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import java.util.UUID;

final class HandheldScreen extends Screen {
    private static final float MIDDLE = 10.8f / 16;
    private static final float BLOCKS_TALL = 1.4f;
    private static final int HOTBAR = 44;
    private static final int IN_FRONT = 2000;
    private static final float RISE_MILLIS = 180;
    private static final double DRAG_PER_NOTCH = 7;
    private static final int TICKS_BETWEEN_TURNS = 2;

    private final InteractionHand hand;
    private final UUID id;
    private final RadioTarget target;
    private final long opened = Util.getMillis();
    private int held = HandheldFront.NOTHING;
    private boolean moved;
    private double dragged;
    private double scrolled;
    private int turning = HandheldFront.NOTHING;
    private int waiting;
    private int wait;

    private HandheldScreen(InteractionHand hand, UUID id, Component title) {
        super(title);
        this.hand = hand;
        this.id = id;
        this.target = new RadioTarget.Carried(id);
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener(RenderHandEvent.class, event -> {
            if (Minecraft.getInstance().screen instanceof HandheldScreen open && open.hand == event.getHand()) event.setCanceled(true);
        });
    }

    static void open(InteractionHand hand) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) return;
        ItemStack stack = minecraft.player.getItemInHand(hand);
        UUID id = HandheldRadioItem.isRadio(stack) ? HandheldRadioItem.id(stack) : null;
        if (id != null) minecraft.setScreen(new HandheldScreen(hand, id, stack.getHoverName()));
    }

    @Nullable
    private ItemStack radio() {
        Minecraft game = Minecraft.getInstance();
        if (game.player == null || !game.player.isAlive()) return null;
        ItemStack stack = game.player.getItemInHand(hand);
        return HandheldRadioItem.isRadio(stack) && id.equals(HandheldRadioItem.id(stack)) ? stack : null;
    }

    private void typeFrequency(int dial) {
        Minecraft.getInstance().setScreen(new FrequencyScreen(target, () -> {
            ItemStack stack = radio();
            return stack == null ? null : RadioState.of(stack);
        }, dial == HandheldFront.SEND_DIAL));
    }

    private void place(PoseStack pose) {
        float left = 1 - Math.min(1, (Util.getMillis() - opened) / RISE_MILLIS);
        float size = Math.max(1, height - HOTBAR) / BLOCKS_TALL;
        pose.translate(width / 2f, (height - HOTBAR) / 2f + left * left * height / 2f, IN_FRONT);
        pose.scale(size, -size, size);
        pose.mulPose(Axis.XP.rotationDegrees(HandheldFront.TILT));
        pose.mulPose(Axis.YP.rotationDegrees(180));
        pose.translate(-0.5f, -MIDDLE, -0.5f);
    }

    private Vec3 seen(double mouseX, double mouseY, float depth) {
        PoseStack pose = new PoseStack();
        place(pose);
        Vector3f at = pose.last().pose().invert(new Matrix4f()).transformPosition(new Vector3f((float) mouseX, (float) mouseY, depth)).mul(16);
        return new Vec3(at);
    }

    private int controlAt(double mouseX, double mouseY) {
        return HandheldFront.at(seen(mouseX, mouseY, 2 * IN_FRONT), seen(mouseX, mouseY, 0));
    }

    private int dialAt(ItemStack stack, double mouseX, double mouseY) {
        int dial = HandheldFront.dialAt(seen(mouseX, mouseY, 2 * IN_FRONT), seen(mouseX, mouseY, 0));
        return dial == HandheldFront.SEND_DIAL && !HandheldRadioItem.split(stack).on() ? HandheldFront.NOTHING : dial;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        ItemStack stack = radio();
        if (stack == null) return;
        graphics.flush();
        graphics.pose().pushPose();
        place(graphics.pose());
        Lighting.setupForFlatItems();
        HandheldRenderer.draw(stack, graphics.pose(), graphics.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                true, true);
        graphics.flush();
        Lighting.setupFor3DItems();
        graphics.pose().popPose();

        int looking = held != HandheldFront.NOTHING ? held : controlAt(mouseX, mouseY);
        int dial = dialAt(stack, mouseX, mouseY);
        Component name = looking != HandheldFront.NOTHING ? Controls.describe(stack, HandheldFront.CONTROLS.get(looking))
                : dial != HandheldFront.NOTHING ? Component.translatable("message.openchannel.type_frequency",
                BandPlan.DEFAULT.display(dial == HandheldFront.SEND_DIAL ? HandheldRadioItem.sendFrequency(stack)
                        : HandheldRadioItem.frequency(stack))) : null;
        if (name == null) return;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 2 * IN_FRONT);
        graphics.renderTooltip(font, name, mouseX, mouseY);
        graphics.pose().popPose();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        boolean left = button == GLFW.GLFW_MOUSE_BUTTON_LEFT, right = button == GLFW.GLFW_MOUSE_BUTTON_RIGHT;
        ItemStack stack = radio();
        if (!left && !right || stack == null) return false;
        int control = controlAt(mouseX, mouseY);
        if (control == HandheldFront.NOTHING) {
            int dial = dialAt(stack, mouseX, mouseY);
            if (right) onClose();
            else if (dial != HandheldFront.NOTHING) typeFrequency(dial);
            return true;
        }
        Control pressed = HandheldFront.CONTROLS.get(control);
        if (pressed.turns()) {
            held = control;
            moved = false;
            dragged = 0;
            return true;
        }
        if (pressed.kind() == Control.Kind.SELECTOR) {
            int wanted = HandheldFront.positionAt(control, seen(mouseX, mouseY, 2 * IN_FRONT), seen(mouseX, mouseY, 0));
            turn(control, wanted - (int) Controls.valueOf(stack, pressed));
            return true;
        }
        if (pressed.pushes()) ControlRenderer.press(HandheldRenderer.ownerOf(stack), control, pressed);
        send(control, 1);
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (held == HandheldFront.NOTHING) return false;
        dragged += (dragX - dragY) / DRAG_PER_NOTCH;
        int notches = (int) dragged;
        dragged -= notches;
        if (notches != 0) moved = true;
        turn(held, notches);
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (held == HandheldFront.NOTHING) return false;
        if (!moved) turn(held, button == GLFW.GLFW_MOUSE_BUTTON_RIGHT ? -1 : 1);
        held = HandheldFront.NOTHING;
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int control = held != HandheldFront.NOTHING ? held : controlAt(mouseX, mouseY);
        if (control == HandheldFront.NOTHING) return false;
        Control turned = HandheldFront.CONTROLS.get(control);
        if (!turned.turns() && turned.kind() != Control.Kind.SELECTOR) return false;
        scrolled += scrollY;
        int notches = (int) scrolled;
        scrolled -= notches;
        if (notches != 0) moved = true;
        turn(control, notches);
        return true;
    }

    private void turn(int control, int notches) {
        if (notches == 0) return;
        if (control != turning) flush();
        turning = control;
        waiting += notches;
    }

    private void flush() {
        if (waiting != 0) send(turning, waiting);
        waiting = 0;
        wait = TICKS_BETWEEN_TURNS;
    }

    private void send(int control, int steps) {
        PacketDistributor.sendToServer(new RadioPayloads.UseControl(target, control, steps));
    }

    @Override
    public void tick() {
        if (radio() == null) {
            onClose();
            return;
        }
        if (wait > 0) wait--;
        else if (waiting != 0) flush();
    }

    @Override
    public void removed() {
        flush();
        super.removed();
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (Minecraft.getInstance().options.keyInventory.matches(key, scanCode)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

package dev.openchannel.client;

import dev.openchannel.network.LabelPayload;
import dev.openchannel.rack.Controls;
import dev.openchannel.rack.LabelLink;
import dev.openchannel.radio.RadioCommands;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

final class LabelScreen extends Screen {
    private static final int BLINK_MILLIS = 500;
    private static final int OUT_OF_SIGHT = -1000;
    private static final String CURSOR = "|";

    private final Controls.Place place;
    private final int limit;
    private final String before;
    private final java.util.function.Consumer<String> done;
    @Nullable
    private EditBox typed;

    private LabelScreen(Controls.Place place, String name, int limit, String before,
                        java.util.function.Consumer<String> done) {
        super(Component.literal(name));
        this.place = place;
        this.limit = limit;
        this.before = before;
        this.done = done;
    }

    static void open(Controls.Place place, String name, int limit, String before, java.util.function.Consumer<String> done) {
        Minecraft.getInstance().setScreen(new LabelScreen(place, name, limit, before, done));
    }

    static void open(Controls.Place place, Controls.Found found, LabelLink label) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) return;
        Component refusal = label.refusal(found.stack(), minecraft.player.getUUID());
        if (refusal != null) {
            Controls.refuse(minecraft.player, refusal);
            return;
        }
        open(place, found.control().name(), label.limit(), label.text(found.rack().readoutOf(place.bay())),
                text -> PacketDistributor.sendToServer(new LabelPayload(place, text)));
    }

    @Nullable
    static LabelScreen on(BlockPos rack, int bay, int control) {
        return Minecraft.getInstance().screen instanceof LabelScreen open && open.place.bay() == bay
                && open.place.control() == control && open.place.rack().equals(rack) ? open : null;
    }

    String shown() {
        if (typed == null) return before + CURSOR;
        String text = typed.getValue();
        int at = Math.clamp(typed.getCursorPosition(), 0, text.length());
        return text.substring(0, at) + CURSOR + text.substring(at);
    }

    boolean blinkedOff() {
        return Util.getMillis() / BLINK_MILLIS % 2 != 0;
    }

    String withoutCursor() {
        return typed == null ? before : typed.getValue();
    }

    @Override
    protected void init() {
        String text = typed == null ? before : typed.getValue();
        typed = new EditBox(font, OUT_OF_SIGHT, OUT_OF_SIGHT, 200, 20, title);
        typed.setMaxLength(limit);
        typed.setValue(text);
        addWidget(typed);
        setInitialFocus(typed);
    }

    @Override
    public void tick() {
        if (minecraft == null || minecraft.player == null || minecraft.level == null) return;
        Controls.Found found = Controls.find(minecraft.level, place);
        if (found == null || !found.control().typed()
                || !minecraft.player.canInteractWithBlock(place.rack(), RadioCommands.PLACED_REACH_ALLOWANCE)) {
            onClose();
        }
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            String text = withoutCursor();
            if (!text.equals(before)) done.accept(text);
            onClose();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

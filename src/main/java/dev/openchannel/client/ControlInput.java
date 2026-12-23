package dev.openchannel.client;

import dev.openchannel.block.MainframeFront;
import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RadioBlock;
import dev.openchannel.network.ControlPayload;
import dev.openchannel.rack.Control;
import dev.openchannel.rack.Controls;
import dev.openchannel.rack.LabelLink;
import dev.openchannel.rack.RackFace;
import dev.openchannel.radio.RadioCommands;
import dev.openchannel.station.StationBlock;
import dev.openchannel.station.StationBlockEntity;
import dev.openchannel.station.StationFront;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

public final class ControlInput {
    private static final int TICKS_BETWEEN_TURNS = 4;
    private static final int TICKS_BETWEEN_NAMES = 20;

    @Nullable
    private static Controls.Place held;
    private static boolean backwards;
    private static boolean scrolled;
    private static double remainder;
    private static int waiting;
    private static int wait;
    private static double slidTo;
    @Nullable
    private static Component shown;
    private static int shownFor;

    private ControlInput() {}

    public static void register() {
        RackBlock.controlPresser = ControlInput::press;
        RackBlock.controlPressed = ControlRenderer::pressed;
        RadioBlock.controlPresser = ControlInput::press;
        RadioBlock.controlPressed = ControlRenderer::pressed;
        StationBlock.controlPresser = ControlInput::press;
        StationBlock.controlPressed = ControlRenderer::pressed;
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> tick());
        NeoForge.EVENT_BUS.addListener(InputEvent.InteractionKeyMappingTriggered.class, ControlInput::onKey);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, InputEvent.MouseScrollingEvent.class, ControlInput::onScroll);
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> letGo());
    }

    private static void press(Controls.Place place, boolean sneaking) {
        Minecraft minecraft = Minecraft.getInstance();
        if (held != null || minecraft.level == null) return;
        Controls.Found found = Controls.find(minecraft.level, place);
        if (found == null) return;
        if (found.control().link() instanceof LabelLink label) {
            LabelScreen.open(place, found, label);
            shownFor = -TICKS_BETWEEN_NAMES;
            return;
        }
        if (found.station() != null && StationInput.opens(minecraft, place, found, sneaking)) {
            shownFor = -TICKS_BETWEEN_NAMES;
            return;
        }
        letGo();
        held = place;
        backwards = sneaking;
        slidTo = found.value();
        if (!found.control().turns()) send(place, 1);
    }

    private static void letGo() {
        held = null;
        backwards = false;
        scrolled = false;
        remainder = 0;
        waiting = 0;
        wait = 0;
    }

    private static void onKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem() || held == null) return;
        event.setSwingHand(false);
        event.setCanceled(true);
    }

    private static void onScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (held == null || minecraft.level == null || minecraft.screen != null) return;
        Controls.Found found = Controls.find(minecraft.level, held);
        if (found == null || !found.control().turns()) return;
        event.setCanceled(true);
        scrolled = true;
        remainder += event.getScrollDeltaY();
        int notches = (int) remainder;
        remainder -= notches;
        waiting += notches;
    }

    private static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            letGo();
            shown = null;
            return;
        }
        if (held != null) turn(minecraft, held);
        showName(minecraft);
    }

    private static void turn(Minecraft minecraft, Controls.Place place) {
        Controls.Found found = Controls.find(minecraft.level, place);
        if (found == null || !minecraft.player.canInteractWithBlock(place.rack(), RadioCommands.PLACED_REACH_ALLOWANCE)) {
            letGo();
            return;
        }
        boolean released = minecraft.screen != null || !minecraft.options.keyUse.isDown();
        if (wait > 0) wait--;
        if (found.control().kind() == Control.Kind.SLIDER && !scrolled) slide(minecraft, place, found.control());
        if (waiting != 0 && (released || wait == 0)) {
            send(place, waiting);
            waiting = 0;
            wait = TICKS_BETWEEN_TURNS;
        }
        if (!released) return;
        if (found.control().turns() && found.control().kind() != Control.Kind.SLIDER && !scrolled && minecraft.screen == null) {
            send(place, backwards ? -1 : 1);
        }
        letGo();
    }

    private static void slide(Minecraft minecraft, Controls.Place place, Control control) {
        if (!(minecraft.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
                || !hit.getBlockPos().equals(place.rack())) return;
        double aimed = control.slidTo(RackFace.fromTop(place.rack(), hit.getLocation()));
        waiting += (int) Math.round((aimed - slidTo) / control.step());
        slidTo = aimed;
    }

    private static void showName(Minecraft minecraft) {
        Controls.Place looking = held;
        Component gauge = null;
        if (looking == null && minecraft.screen == null && !CableHover.holdingCable(minecraft.player)
                && minecraft.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            looking = Controls.at(minecraft.level, hit.getBlockPos(), hit.getDirection(), hit.getLocation(),
                    minecraft.player.getEyePosition());
            if (looking == null && minecraft.level.getBlockEntity(hit.getBlockPos()) instanceof StationBlockEntity station) {
                gauge = StationFront.lampAt(station, minecraft.player.getEyePosition(), hit.getLocation());
            }
            if (looking == null && gauge == null) gauge = Controls.gaugeAt(minecraft.level, hit.getBlockPos(), hit.getDirection(), hit.getLocation());
            if (looking == null && gauge == null) {
                gauge = MainframeFront.at(minecraft.level, hit.getBlockPos(), hit.getDirection(), hit.getLocation());
            }
        }
        Controls.Found found = looking == null ? null : Controls.find(minecraft.level, looking);
        if (found == null && gauge == null) {
            shown = null;
            return;
        }
        Component now = found == null ? gauge : Controls.describe(found, looking.bay());
        if (now.equals(shown) && ++shownFor < TICKS_BETWEEN_NAMES) return;
        shown = now;
        shownFor = 0;
        minecraft.player.displayClientMessage(now, true);
    }

    private static void send(Controls.Place place, int steps) {
        PacketDistributor.sendToServer(new ControlPayload(place, steps));
        shownFor = -TICKS_BETWEEN_NAMES;
    }
}

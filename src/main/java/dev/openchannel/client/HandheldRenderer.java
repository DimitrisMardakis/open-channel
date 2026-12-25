package dev.openchannel.client;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.openchannel.OpenChannel;
import dev.openchannel.item.HandheldRadioItem;
import dev.openchannel.rack.Control;
import dev.openchannel.rack.Controls;
import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.Surplus;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.CarriedRadio;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.HandheldFront;
import dev.openchannel.radio.RadioCommands;
import dev.openchannel.radio.RadioFront;
import dev.openchannel.radio.RadioPresets;
import dev.openchannel.radio.Split;
import dev.openchannel.registry.ModItems;
import dev.openchannel.voice.RadioActivity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

final class HandheldRenderer extends BlockEntityWithoutLevelRenderer {
    private static final ModelResourceLocation BODY = ModelResourceLocation.standalone(OpenChannel.id("item/handheld_radio_body"));
    private static final float SMALL_PARTS_DISTANCE = 16;
    private static final float TEXT_DISTANCE = 6;
    private static final Object UNNAMED = new Object();
    private static final Cache<UUID, Object> OWNERS = CacheBuilder.newBuilder().expireAfterAccess(1, TimeUnit.MINUTES)
            .maximumSize(256).build();

    private HandheldRenderer(Minecraft minecraft) {
        super(minecraft.getBlockEntityRenderDispatcher(), minecraft.getEntityModels());
    }

    static void register(IEventBus modBus) {
        modBus.addListener(ModelEvent.RegisterAdditional.class, event -> event.register(BODY));
        modBus.addListener(RegisterClientExtensionsEvent.class, event -> event.registerItem(new IClientItemExtensions() {
            @Nullable
            private HandheldRenderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) renderer = new HandheldRenderer(Minecraft.getInstance());
                return renderer;
            }
        }, ModItems.HANDHELD_RADIO.get()));
    }

    static Object ownerOf(ItemStack stack) {
        UUID id = HandheldRadioItem.id(stack);
        if (id == null) return UNNAMED;
        Object owner = OWNERS.getIfPresent(id);
        if (owner == null) OWNERS.put(id, owner = new Object());
        return owner;
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers, int light,
                             int overlay) {
        float away = pose.last().pose().getTranslation(new Vector3f()).length();
        draw(stack, pose, buffers, light, overlay, away < SMALL_PARTS_DISTANCE, away < TEXT_DISTANCE);
    }

    static void draw(ItemStack stack, PoseStack pose, MultiBufferSource buffers, int light, int overlay, boolean parts,
                     boolean text) {
        Minecraft minecraft = Minecraft.getInstance();
        float partialTick = minecraft.getTimer().getGameTimeDeltaPartialTick(false);
        BakedModel body = minecraft.getModelManager().getModel(BODY);
        minecraft.getItemRenderer().renderModelLists(body, stack, light, overlay, pose, buffers.getBuffer(Sheets.cutoutBlockSheet()));

        Object owner = ownerOf(stack);
        boolean on = HandheldRadioItem.isOn(stack);
        Split split = HandheldRadioItem.split(stack);
        dial(owner, HandheldFront.LISTEN_DIAL, HandheldFront.LISTEN_V, on, HandheldRadioItem.frequency(stack), text, pose, buffers,
                light, partialTick);
        dial(owner, HandheldFront.SEND_DIAL, HandheldFront.SEND_V, on && split.on(), HandheldRadioItem.sendFrequency(stack),
                text && split.on(), pose, buffers, light, partialTick);
        if (!parts) return;

        for (int i = 0; i < HandheldFront.CONTROLS.size(); i++) {
            Control control = HandheldFront.CONTROLS.get(i);
            pose.pushPose();
            moveTo(pose, HandheldFront.where(i));
            if (HandheldFront.onTop(i)) pose.mulPose(Axis.XP.rotationDegrees(90));
            ControlRenderer.sized(pose, control.size());
            ControlRenderer.draw(owner, 0, i, control, Controls.valueOf(stack, control), pose, buffers, light, partialTick);
            pose.popPose();
        }

        long now = System.currentTimeMillis();
        boolean sending = on && RadioActivity.isTransmitting(now) && mine(stack);
        boolean hearing = on && RadioActivity.isReceiving(now) && mine(stack);
        boolean tuning = on && split.on();
        lamp(HandheldFront.SIGN_U, HandheldFront.LISTEN_V, hearing ? Lamp.Color.GREEN
                : tuning && !split.tunesSend() ? Lamp.Color.AMBER : null, pose, buffers, light, partialTick);
        lamp(HandheldFront.SIGN_U, HandheldFront.SEND_V, sending ? Lamp.Color.RED
                : tuning && split.tunesSend() ? Lamp.Color.AMBER : null, pose, buffers, light, partialTick);
        int active = on ? CarriedRadio.activePreset(stack) : -1;
        for (int slot = 0; slot < RadioPresets.SLOTS; slot++) {
            lamp(HandheldFront.presetU(slot), HandheldFront.PRESET_LAMP_V, slot == active ? Lamp.Color.AMBER : null, pose, buffers,
                    light, partialTick);
        }
    }

    private static void dial(Object owner, int dial, float v, boolean on, Frequency frequency, boolean text, PoseStack pose,
                             MultiBufferSource buffers, int light, float partialTick) {
        pose.pushPose();
        moveTo(pose, HandheldFront.inFront(HandheldFront.DIAL_U, v));
        DialRenderer.render(owner, dial, on, RadioFront.inBand(frequency), text ? BandPlan.DEFAULT.display(frequency) : null,
                HandheldFront.DIAL_SIZE, pose, buffers, light, partialTick);
        pose.popPose();
    }

    private static boolean mine(ItemStack stack) {
        Minecraft minecraft = Minecraft.getInstance();
        UUID id = HandheldRadioItem.id(stack);
        return id != null && minecraft.player != null && !RadioCommands.findCarried(minecraft.player, id).isEmpty();
    }

    private static void lamp(float u, float v, @Nullable Lamp.Color color, PoseStack pose, MultiBufferSource buffers, int light,
                             float partialTick) {
        pose.pushPose();
        moveTo(pose, HandheldFront.inFront(u, v));
        ControlRenderer.sized(pose, Surplus.SIZE);
        PanelRenderer.lamp(color, pose, buffers, light, partialTick);
        pose.popPose();
    }

    private static void moveTo(PoseStack pose, Vec3 pixels) {
        pose.translate(pixels.x * RackFace.PIXEL, pixels.y * RackFace.PIXEL, pixels.z * RackFace.PIXEL);
    }
}

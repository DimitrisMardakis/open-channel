package dev.openchannel.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.openchannel.block.RadioBlock;
import dev.openchannel.block.RadioBlockEntity;
import dev.openchannel.rack.Control;
import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.Surplus;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.PlacedHearing;
import dev.openchannel.radio.RadioFront;
import dev.openchannel.radio.RadioPresets;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

public final class RadioRenderer implements BlockEntityRenderer<RadioBlockEntity> {
    public RadioRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public boolean shouldRender(RadioBlockEntity radio, Vec3 camera) {
        return true;
    }

    @Override
    public void render(RadioBlockEntity radio, float partialTick, PoseStack pose, MultiBufferSource buffers, int light,
                       int overlay) {
        BlockPos at = radio.getBlockPos();
        Direction facing = radio.getBlockState().getValue(RadioBlock.FACING);
        boolean close = ControlRenderer.close(pose);
        buffers = PartBuffers.over(buffers);
        for (int i = 0; i < RadioFront.CONTROLS.size(); i++) {
            Control control = RadioFront.CONTROLS.get(i);
            if (!close && ControlRenderer.small(control)) continue;
            pose.pushPose();
            ControlRenderer.moveTo(pose, at, RadioFront.sideOf(radio, i), control.u(), control.v(), RadioFront.OUT,
                    control.size());
            ControlRenderer.draw(radio, 0, i, control, RadioFront.linkOf(control).read(radio), pose, buffers, light, partialTick);
            pose.popPose();
        }

        DialRenderer.render(radio, 0, at, facing, RadioFront.DIAL_U, RadioFront.DIAL_V, RadioFront.OUT, radio.isOn(),
                RadioFront.inBand(radio.frequency()), BandPlan.DEFAULT.display(radio.frequency()), pose, buffers, light, partialTick);

        lamp(at, facing, RadioFront.RX_U, RadioFront.RX_V, switch (radio.hearing()) {
            case PlacedHearing.CLEAR -> Lamp.Color.GREEN;
            case PlacedHearing.SCRAMBLED -> Lamp.Color.RED;
            default -> null;
        }, pose, buffers, light, partialTick);
        for (int slot = 0; slot < RadioPresets.SLOTS; slot++) {
            lamp(at, facing, RadioFront.presetU(slot), RadioFront.PRESET_LAMP_V,
                    radio.isOn() && radio.activePreset() == slot ? Lamp.Color.AMBER : null, pose, buffers, light, partialTick);
        }
    }

    private static void lamp(BlockPos at, Direction facing, float u, float v, Lamp.Color color, PoseStack pose,
                             MultiBufferSource buffers, int light, float partialTick) {
        pose.pushPose();
        ControlRenderer.moveTo(pose, at, facing, u, v, RadioFront.OUT, Surplus.SIZE);
        PanelRenderer.lamp(color, pose, buffers, light, partialTick);
        pose.popPose();
    }
}

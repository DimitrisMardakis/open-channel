package dev.openchannel.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.Control;
import dev.openchannel.rack.Display;
import dev.openchannel.rack.LabelLink;
import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.RackBays;
import dev.openchannel.rack.RackFace;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.renderer.GeoObjectRenderer;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class PanelRenderer {
    private static final double TEXT_DISTANCE = 24;
    private static final int TEXT_COLOR = 0xFF8CF08C;
    private static final int DIM_COLOR = 0xFF4E7A4E;
    private static final double TEXT_OUT = 0.2 * RackFace.PIXEL;
    private static final double MARGIN = 0.35;
    private static final int LETTER_HEIGHT = 7;
    private static final int LINE_HEIGHT = 10;
    private static final int ROWS = 4;
    private static final int MOST_ROWS = 9;
    private static final String OFF = "off";

    private static final Map<String, PanelPart> LAMPS = Stream.of(OFF, "green", "red", "amber")
            .collect(Collectors.toMap(Function.identity(), PanelPart::new));
    private static final PanelPart SCREEN = new PanelPart("screen");
    private static final GeoObjectRenderer<PanelPart> LAMP =
            new GeoObjectRenderer<>(new PanelPartModel("lamp", List.copyOf(LAMPS.keySet())));
    private static final Map<Display.Size, GeoObjectRenderer<PanelPart>> DISPLAYS = new EnumMap<>(Display.Size.class);

    private PanelRenderer() {}

    static void render(RackBlockEntity rack, Direction facing, int start, ModuleBehaviour behaviour, ItemStack stack,
                       PoseStack pose, MultiBufferSource buffers, int light, float partialTick) {
        int status = rack.statusOf(start);
        for (Lamp lamp : behaviour.lamps()) {
            Lamp.Color color = lamp.glow().of(stack, status);
            pose.pushPose();
            ControlRenderer.moveTo(pose, rack.getBlockPos(), facing, start, lamp.u(), lamp.v());
            LAMP.render(pose, LAMPS.get(color == null ? OFF : color.name().toLowerCase(Locale.ROOT)), buffers, null, null,
                    color == null ? light : LightTexture.FULL_BRIGHT, partialTick);
            pose.popPose();
        }
        for (Display display : behaviour.displays()) {
            pose.pushPose();
            ControlRenderer.moveTo(pose, rack.getBlockPos(), facing, start, display.u(), display.v());
            DISPLAYS.computeIfAbsent(display.size(), size -> new GeoObjectRenderer<>(new PanelPartModel(size.model(), List.of())))
                    .render(pose, SCREEN, buffers, null, null, light, partialTick);
            pose.popPose();
            if (Lamp.working(status) && near(rack.getBlockPos())) {
                List<Component> lines = display.text().lines(stack, rack.readoutOf(start));
                pose.pushPose();
                toFace(pose, rack.getBlockPos(), facing, start, display.u(), display.v());
                if (display.size() == Display.Size.LARGE) writeRows(lines, display.size(), pose, buffers);
                else if (!lines.isEmpty()) writeOne(lines.getFirst(), lines.getFirst(), display.size().width(),
                        display.size().height(), TEXT_COLOR, pose, buffers);
                pose.popPose();
            }
        }
        writeLabels(rack, facing, start, behaviour, status, pose, buffers);
    }

    private static void writeLabels(RackBlockEntity rack, Direction facing, int start, ModuleBehaviour behaviour,
                                    int status, PoseStack pose, MultiBufferSource buffers) {
        List<Control> controls = behaviour.controls();
        for (int i = 0; i < controls.size(); i++) {
            Control control = controls.get(i);
            if (!(control.link() instanceof LabelLink label) || !near(rack.getBlockPos())) continue;
            LabelScreen typing = LabelScreen.on(rack.getBlockPos(), start, i);
            if (typing == null && !Lamp.working(status)) continue;
            String text = label.text(rack.readoutOf(start));
            boolean unnamed = typing == null && text.isBlank();
            Component whole = typing != null ? Component.literal(typing.shown())
                    : unnamed ? Component.translatable("screen.openchannel.landline_rack_unnamed_base")
                    : Component.literal(text);
            Component drawn = typing != null && typing.blinkedOff() ? Component.literal(typing.withoutCursor()) : whole;
            float half = control.kind().half();
            pose.pushPose();
            toFace(pose, rack.getBlockPos(), facing, start, control.u(), control.v());
            writeOne(drawn, whole, 2 * (half + control.kind().stretch()), 2 * half, unnamed ? DIM_COLOR : TEXT_COLOR,
                    pose, buffers);
            pose.popPose();
        }
    }

    private static void toFace(PoseStack pose, BlockPos at, Direction facing, int start, float u, float v) {
        Vec3 center = RackFace.point(at, facing, u, RackBays.PIXELS * start + v, TEXT_OUT);
        pose.translate(center.x - at.getX(), center.y - at.getY(), center.z - at.getZ());
        pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
    }

    private static boolean near(BlockPos at) {
        return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()
                .closerThan(Vec3.atCenterOf(at), TEXT_DISTANCE);
    }

    private static void writeOne(Component text, Component widest, float width, float height, int color, PoseStack pose,
                                 MultiBufferSource buffers) {
        Font font = Minecraft.getInstance().font;
        int wide = Math.max(1, font.width(widest) - 1);
        float scale = (float) (Math.min((width - 2 * MARGIN) / wide, (height - 2 * MARGIN) / LETTER_HEIGHT)
                * RackFace.PIXEL);
        pose.scale(scale, -scale, scale);
        draw(font, text.getVisualOrderText(), -wide / 2f, -LETTER_HEIGHT / 2f, color, pose, buffers);
    }

    private static void writeRows(List<Component> lines, Display.Size size, PoseStack pose, MultiBufferSource buffers) {
        Font font = Minecraft.getInstance().font;
        double wide = size.width() - 2 * MARGIN, tall = size.height() - 2 * MARGIN;
        double scale = 0;
        List<FormattedCharSequence> rows = List.of();
        for (int fit = ROWS; fit <= MOST_ROWS; fit++) {
            scale = tall / (fit * LINE_HEIGHT);
            int room = (int) (wide / scale);
            rows = lines.stream().flatMap(line -> font.split(line, room).stream()).toList();
            if (rows.size() <= fit) break;
        }
        pose.translate(-wide / 2 * RackFace.PIXEL, tall / 2 * RackFace.PIXEL, 0);
        float out = (float) (scale * RackFace.PIXEL);
        pose.scale(out, -out, out);
        for (int i = 0; i < Math.min(rows.size(), MOST_ROWS); i++) {
            draw(font, rows.get(i), 0, i * LINE_HEIGHT, TEXT_COLOR, pose, buffers);
        }
    }

    private static void draw(Font font, FormattedCharSequence text, float x, float y, int color, PoseStack pose,
                             MultiBufferSource buffers) {
        font.drawInBatch(text, x, y, color, false, pose.last().pose(), buffers, Font.DisplayMode.POLYGON_OFFSET, 0,
                LightTexture.FULL_BRIGHT);
    }
}

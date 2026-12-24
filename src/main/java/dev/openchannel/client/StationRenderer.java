package dev.openchannel.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.openchannel.rack.Control;
import dev.openchannel.rack.Port;
import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.Surplus;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.station.PlayMode;
import dev.openchannel.station.StationBlock;
import dev.openchannel.station.StationBlockEntity;
import dev.openchannel.station.StationFront;
import dev.openchannel.station.StationPanel;
import dev.openchannel.station.StationView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import software.bernie.geckolib.renderer.GeoObjectRenderer;

import java.util.List;

public final class StationRenderer implements BlockEntityRenderer<StationBlockEntity> {
    private static final PanelPart PAPER_OFF = new PanelPart("off");
    private static final PanelPart PAPER_ON = new PanelPart("on");
    private static final GeoObjectRenderer<PanelPart> PAPER = new GeoObjectRenderer<>(
            new PanelPartModel("station_paper", List.of("off", "on"), ControlModel.PAPER));
    private static final int INK = DialRenderer.INK, FAINT = 0xFF6E6C65, RED = 0xFF8F2A20, PAPER_INK = 0xFFCFCDC3;
    private static final double TEXT_OUT = 0.2;
    private static final int WIDE = 148, TALL = 78, ROW = 11;
    private static final float UNIT = 0.08f;
    private static final float LARGEST_TITLE = 1.8f;
    static final double FARTHEST_OUTLINE = 32;
    private static final String MORE = "...";
    private static final long SCROLL_STEP_MILLIS = 200, SCROLL_REST_MILLIS = 1500;
    private static final String KEY = "message.openchannel.station_panel_";
    private static final double[][] SIDE = {{0, 0}, {StationFront.LOW, 0}, {StationFront.TALL, StationFront.RUN},
            {StationFront.TALL, StationFront.WIDE}, {0, StationFront.WIDE}};

    public StationRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public boolean shouldRender(StationBlockEntity station, Vec3 camera) {
        return true;
    }

    @Override
    public void render(StationBlockEntity station, float partialTick, PoseStack pose, MultiBufferSource buffers, int light,
                       int overlay) {
        BlockPos at = station.getBlockPos();
        Direction facing = station.facing();
        buffers = PartBuffers.over(buffers);
        StationPanel panel = station.panel();
        boolean on = station.isOn(), close = ControlRenderer.close(pose);
        int screen = 0, name = 0;
        for (int i = 0; i < StationFront.CONTROLS.size(); i++) {
            Control control = StationFront.CONTROLS.get(i);
            if (control == StationFront.NAME) name = i;
            if (control.kind() == Control.Kind.SLOT || !close && ControlRenderer.small(control)) continue;
            pose.pushPose();
            moveTo(pose, at, facing, StationFront.faceOf(i), control.u(), control.v(), control.size());
            if (control == StationFront.SCREEN) {
                screen = i;
                PAPER.render(pose, on ? PAPER_ON : PAPER_OFF, buffers, null, null, on ? LightTexture.FULL_BRIGHT : light, partialTick);
            } else {
                boolean label = control.kind() == Control.Kind.LABEL;
                ControlRenderer.draw(station, 0, i, control, label ? on ? 1 : 0 : StationFront.linkOf(control).read(station),
                        pose, buffers, label && on ? LightTexture.FULL_BRIGHT : light, partialTick);
            }
            pose.popPose();
        }
        for (StationFront.Light lamp : StationFront.LAMPS) {
            pose.pushPose();
            moveTo(pose, at, facing, lamp.face(), lamp.u(), lamp.v(), Surplus.SIZE);
            PanelRenderer.lamp(on && panel != null && lamp.lit().test(panel) ? lamp.color() : null, pose, buffers, light, partialTick);
            pose.popPose();
        }
        if (close) SocketRenderer.render(at, RackFace.socketSide(facing), StationFront.PORT_U, StationFront.PORT_V, Port.Type.OUT, pose,
                buffers, light, partialTick);
        if (!PanelRenderer.near(at)) return;
        writeName(station, name, facing, pose, buffers);
        LabelScreen typing = LabelScreen.on(at, 0, screen);
        if (!on || panel == null) return;
        pose.pushPose();
        toFace(pose, at, facing, StationFront.faceOf(screen), StationFront.SCREEN);
        float scale = (float) (UNIT * RackFace.PIXEL);
        pose.scale(scale, -scale, scale);
        pose.translate(-WIDE / 2f, -TALL / 2f, 0);
        Page page = new Page(Minecraft.getInstance().font, pose, buffers);
        if (typing != null) page.link(typing);
        else switch (station.marked().isEmpty() ? station.page() : StationPanel.TRACKS) {
            case StationPanel.TRACKS -> page.tracks(panel, station.marked(), station.titleShownMillis());
            case StationPanel.FREQUENCIES -> page.frequencies(panel);
            default -> page.playing(panel, station.positionNow(), station.titleShownMillis());
        }
        pose.popPose();
    }

    private static void writeName(StationBlockEntity station, int control, Direction facing, PoseStack pose, MultiBufferSource buffers) {
        LabelScreen typing = LabelScreen.on(station.getBlockPos(), 0, control);
        if (typing == null && !station.isOn()) return;
        String name = station.stationName();
        boolean unnamed = typing == null && name.isBlank();
        Component whole = typing != null ? Component.literal(typing.shown())
                : unnamed ? Component.translatable(KEY + "unnamed") : Component.literal(name);
        Component drawn = typing != null && typing.blinkedOff() ? Component.literal(typing.withoutCursor()) : whole;
        Control.Kind kind = Control.Kind.LABEL;
        pose.pushPose();
        toFace(pose, station.getBlockPos(), facing, StationFront.faceOf(control), StationFront.NAME);
        PanelRenderer.writeOne(drawn, whole, 2 * (kind.half() + kind.stretch()), 2 * kind.half(), unnamed ? FAINT : INK, pose, buffers);
        pose.popPose();
    }

    private static void moveTo(PoseStack pose, BlockPos at, Direction facing, StationFront.Face face, float u, float v, float size) {
        Vec3 center = StationFront.point(at, facing, face, u, v, 0);
        pose.translate(center.x - at.getX(), center.y - at.getY(), center.z - at.getZ());
        pose.mulPose(Axis.YP.rotationDegrees(180f - facing.toYRot()));
        pose.mulPose(Axis.XP.rotationDegrees(face.tilt()));
        pose.scale(size, size, size);
        pose.translate(-0.5f, -0.51f, -0.5f);
    }

    private static void toFace(PoseStack pose, BlockPos at, Direction facing, StationFront.Face face, Control control) {
        Vec3 center = StationFront.point(at, facing, face, control.u(), control.v(), TEXT_OUT);
        pose.translate(center.x - at.getX(), center.y - at.getY(), center.z - at.getZ());
        pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
        pose.mulPose(Axis.XP.rotationDegrees(-face.tilt()));
    }

    static void outline(RenderHighlightEvent.Block event) {
        Minecraft minecraft = Minecraft.getInstance();
        BlockPos at = event.getTarget().getBlockPos();
        if (minecraft.level == null || !(minecraft.level.getBlockState(at).getBlock() instanceof StationBlock)) return;
        Direction facing = minecraft.level.getBlockState(at).getValue(StationBlock.FACING);
        Vec3 camera = event.getCamera().getPosition();
        if (!camera.closerThan(at.getCenter(), FARTHEST_OUTLINE)) return;
        event.setCanceled(true);
        PoseStack.Pose pose = event.getPoseStack().last();
        VertexConsumer lines = event.getMultiBufferSource().getBuffer(RenderType.lines());
        for (int i = 0; i < SIDE.length; i++) {
            double[] here = SIDE[i], next = SIDE[(i + 1) % SIDE.length];
            line(lines, pose, corner(at, facing, 0, here).subtract(camera), corner(at, facing, 0, next).subtract(camera));
            line(lines, pose, corner(at, facing, 16, here).subtract(camera), corner(at, facing, 16, next).subtract(camera));
            line(lines, pose, corner(at, facing, 0, here).subtract(camera), corner(at, facing, 16, here).subtract(camera));
        }
    }

    private static Vec3 corner(BlockPos at, Direction facing, double u, double[] side) {
        return RackFace.point(at, facing, u, 16 - side[0], -side[1] * RackFace.PIXEL);
    }

    static void line(VertexConsumer lines, PoseStack.Pose pose, Vec3 from, Vec3 to) {
        Vec3 along = to.subtract(from).normalize();
        for (Vec3 end : List.of(from, to)) {
            lines.addVertex(pose, (float) end.x, (float) end.y, (float) end.z).setColor(0f, 0f, 0f, 0.4f)
                    .setNormal(pose, (float) along.x, (float) along.y, (float) along.z);
        }
    }

    private record Page(Font font, PoseStack pose, MultiBufferSource buffers) {
        private void playing(StationPanel panel, long position, long shown) {
            StationView view = panel.view();
            boolean wrong = panel.problem() != null;
            int y = wrapped(panel.state(), 0, 0, WIDE, wrong ? 2 : 1, wrong ? RED : INK);
            if (view.source().isBlank()) return;
            String title = panel.title(view.source());
            float size = Math.clamp((float) WIDE / Math.max(1, font.width(title)), 1f, wrong ? 1.4f : LARGEST_TITLE);
            pose.pushPose();
            pose.translate(0, y + (42 - y - 7 * size) / 2, 0);
            pose.scale(size, size, size);
            text(scrolled(title, WIDE, shown), 0, 0, INK);
            pose.popPose();
            if (view.lengthMillis() == StationView.LIVE) {
                text(Component.translatable("screen.openchannel.station_live").getString(), 0, 50, INK);
            } else if (view.lengthMillis() > 0) {
                float reached = 2 + (WIDE - 4) * Math.clamp((float) position / view.lengthMillis(), 0f, 1f);
                box(0, 46, reached - 1, 48, INK);
                box(reached + 1, 46.5f, WIDE, 47.5f, FAINT);
                box(reached - 1, 43, reached + 1, 51, RED);
                text(StationFront.clock(position), 0, 55, INK);
                right(StationFront.clock(view.lengthMillis()), 55, INK);
            }
            text(modeName(view.mode()), 0, 69, FAINT);
        }

        private static String modeName(PlayMode mode) {
            return Component.translatable(switch (mode) {
                case LOOP_ALL -> KEY + "loop_all";
                case LOOP_SAME -> KEY + "loop_one";
                case RANDOM -> KEY + "shuffle";
            }).getString();
        }

        private void tracks(StationPanel panel, String marked, long shown) {
            List<String> entries = panel.entries();
            if (entries.isEmpty()) {
                wrapped(Component.translatable(KEY + "empty"), 0, 0, WIDE, 3, INK);
                return;
            }
            int rows = TALL / ROW, current = Math.max(0, entries.indexOf(marked.isEmpty() ? panel.view().source() : marked));
            int first = Math.clamp(current - rows / 2, 0, Math.max(0, entries.size() - rows));
            for (int i = first; i < Math.min(entries.size(), first + rows); i++) {
                String entry = entries.get(i);
                float y = (i - first) * ROW;
                boolean chosen = entry.equals(marked);
                if (chosen) box(0, y, WIDE, y + ROW, INK);
                int color = chosen ? PAPER_INK : INK;
                if (entry.equals(panel.view().source())) box(3, y + 3, 7, y + 8, color);
                String title = panel.title(entry);
                text(chosen ? scrolled(title, WIDE - 14, shown) : fitted(title, WIDE - 14), 11, y + 2, color);
            }
        }

        private void frequencies(StationPanel panel) {
            List<StationView.Outlet> outlets = panel.view().outlets();
            if (outlets.isEmpty()) {
                wrapped(Component.translatable(KEY + "no_cable"), 0, 0, WIDE, 3, RED);
                return;
            }
            text(Component.translatable(KEY + "receiving", panel.view().listeners()).getString(), 0, 0, FAINT);
            int rows = outlets.size() <= 3 ? 2 : 1;
            float y = ROW;
            int across = outlets.stream().mapToInt(outlet -> font.width(BandPlan.DEFAULT.display(outlet.frequency()))).max().orElse(0) + 6;
            for (StationView.Outlet outlet : outlets) {
                Component problem = StationPanel.problem(outlet);
                text(BandPlan.DEFAULT.display(outlet.frequency()), 0, y, INK);
                wrapped(problem == null ? Component.translatable(KEY + "works") : problem, across, y, WIDE - across, rows, problem == null ? INK : RED);
                y += rows * ROW;
            }
        }

        private void link(LabelScreen typing) {
            if (typing.withoutCursor().isEmpty()) {
                wrapped(Component.translatable("screen.openchannel.station_link_hint"), 0, 0, WIDE, 2, FAINT);
                if (!typing.blinkedOff()) text(typing.shown(), 0, 2 * ROW, INK);
                return;
            }
            List<FormattedCharSequence> lines = font.split(Component.literal(typing.blinkedOff() ? typing.withoutCursor() : typing.shown()), WIDE);
            int rows = TALL / ROW, first = Math.max(0, lines.size() - rows);
            for (int i = first; i < lines.size(); i++) draw(lines.get(i), 0, (i - first) * ROW, INK);
        }

        private int wrapped(Component text, float x, float y, int room, int most, int color) {
            List<FormattedCharSequence> lines = font.split(text, room);
            if (lines.size() > most && most == 1) {
                draw(Component.literal(fitted(text.getString(), room)).getVisualOrderText(), x, y, color);
                return ROW;
            }
            int shown = Math.min(lines.size(), most);
            for (int i = 0; i < shown; i++) draw(lines.get(i), x, y + i * (ROW - 1), color);
            return shown * ROW;
        }

        private String fitted(String text, int room) {
            return font.width(text) <= room ? text : font.plainSubstrByWidth(text, room - font.width(MORE)) + MORE;
        }

        private String scrolled(String text, int room, long shown) {
            if (font.width(text) <= room) return text;
            int last = text.length() - font.plainSubstrByWidth(text, room, true).length();
            int steps = text.codePointCount(0, last);
            long now = shown % (2 * SCROLL_REST_MILLIS + steps * SCROLL_STEP_MILLIS);
            int step = Math.clamp((now - SCROLL_REST_MILLIS) / SCROLL_STEP_MILLIS, 0, steps);
            return font.plainSubstrByWidth(text.substring(text.offsetByCodePoints(0, step)), room);
        }

        private void right(String text, float y, int color) {
            text(text, WIDE - font.width(text) + 1, y, color);
        }

        private void text(String text, float x, float y, int color) {
            draw(Component.literal(text).getVisualOrderText(), x, y, color);
        }

        private void draw(FormattedCharSequence text, float x, float y, int color) {
            font.drawInBatch(text, x, y, color, false, pose.last().pose(), buffers, Font.DisplayMode.POLYGON_OFFSET, 0,
                    LightTexture.FULL_BRIGHT);
        }

        private void box(float left, float top, float right, float bottom, int color) {
            if (right <= left) return;
            VertexConsumer out = buffers.getBuffer(RenderType.textBackground());
            float[][] corners = {{left, top}, {left, bottom}, {right, bottom}, {right, top}};
            for (float[] corner : corners) {
                out.addVertex(pose.last(), corner[0], corner[1], 0).setColor(color).setLight(LightTexture.FULL_BRIGHT);
            }
        }
    }
}

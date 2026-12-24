package dev.openchannel.station;

import dev.openchannel.rack.Control;
import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.Surplus;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

public final class StationFront {
    public static final double TALL = 16, LOW = 9.6, TOP_DEPTH = 4, WIDE = 16, INSET = 0.8;
    public static final double RISE = TALL - LOW, RUN = WIDE - TOP_DEPTH;
    private static final double SLOPE = Math.hypot(RISE, RUN);
    public static final float PORT_U = 8, PORT_V = 12.5f;
    private static final double FARTHEST_EYE = 16;
    private static final int LAMP_REACH = 1;
    private static final long SEEK_MILLIS = 5000;

    public enum Face {
        SLOPE(TALL, RUN, -RISE / StationFront.SLOPE, -RUN / StationFront.SLOPE, StationFront.SLOPE, INSET),
        FRONT(LOW, 0, -1, 0, LOW, INSET),
        TOP(TALL, WIDE, 0, -1, TOP_DEPTH, 0);

        private final double y, depth, downY, downDepth, outY, outDepth, length, inset;

        Face(double y, double depth, double downY, double downDepth, double length, double inset) {
            this.y = y;
            this.depth = depth;
            this.downY = downY;
            this.downDepth = downDepth;
            this.outY = -downDepth;
            this.outDepth = downY;
            this.length = length;
            this.inset = inset;
        }

        public double length() {
            return length;
        }

        public float tilt() {
            return (float) Math.toDegrees(Math.atan2(outY, -outDepth));
        }
    }

    public record Aim(Face face, float u, float v) {}

    public record Light(String name, Face face, float u, float v, Lamp.Color color, Predicate<StationPanel> lit) {}

    private record Link(ToDoubleFunction<StationBlockEntity> value, Function<StationBlockEntity, String> text,
                        Turn turned) implements StationLink {
        @FunctionalInterface
        private interface Turn {
            boolean turn(StationBlockEntity station, int steps, @Nullable Player player);
        }

        @Override
        public double read(StationBlockEntity station) {
            return value.applyAsDouble(station);
        }

        @Override
        public String show(StationBlockEntity station) {
            return text.apply(station);
        }

        @Override
        public boolean turn(StationBlockEntity station, int steps, @Nullable Player player) {
            return turned.turn(station, steps, player);
        }
    }

    public static final List<Control> CONTROLS;
    public static final List<Light> LAMPS;
    public static final Control SCREEN;
    public static final Control NAME;
    private static final List<Face> FACES;

    static {
        List<Control> all = new ArrayList<>();
        List<Face> faces = new ArrayList<>();
        SCREEN = add(all, faces, Face.SLOPE, Control.Kind.SCREEN, "Add a link", 8, 4.5f, nothing());
        add(all, faces, Face.SLOPE, Control.Kind.BUTTON, "Previous", 1.9f, 11.4f,
                new Link(station -> 0, station -> "", (station, steps, player) -> station.pressSkip(false, player)));
        add(all, faces, Face.SLOPE, Control.Kind.BUTTON, "Play", 3.35f, 11.4f, new Link(station -> 0,
                StationFront::playShown, (station, steps, player) -> station.pressPlay(player)));
        add(all, faces, Face.SLOPE, Control.Kind.BUTTON, "Next", 4.8f, 11.4f,
                new Link(station -> 0, station -> "", (station, steps, player) -> station.pressSkip(true, player)));
        add(all, faces, Face.SLOPE, Control.Kind.BUTTON, "Page", 6.4f, 11.4f, new Link(station -> 0,
                station -> List.of("now playing", "tracks", "frequencies").get(station.page()),
                (station, steps, player) -> station.turnPage()));
        add(all, faces, Face.SLOPE, Control.Kind.KNOB, "Track", 8.05f, 11.4f, new Link(StationBlockEntity::markedIndex,
                StationFront::trackShown, (station, steps, player) -> station.mark(steps, player)));
        add(all, faces, Face.SLOPE, Control.Kind.KNOB, "Seek", 9.85f, 11.4f, new Link(
                station -> (double) station.positionNow() / SEEK_MILLIS, StationFront::positionShown,
                (station, steps, player) -> station.seek(steps * SEEK_MILLIS, player)));
        List<Light> lamps = new ArrayList<>(List.of(
                new Light("On air", Face.SLOPE, 1.9f, 9.4f, Lamp.Color.GREEN, StationPanel::onAir),
                new Light("Playing", Face.SLOPE, 3.35f, 9.4f, Lamp.Color.GREEN, StationPanel::playing),
                new Light("Fault", Face.SLOPE, 4.8f, 9.4f, Lamp.Color.RED, panel -> panel.problem() != null)));
        for (PlayMode mode : PlayMode.values()) {
            float u = 11.5f + 1.3f * mode.ordinal();
            String name = switch (mode) {
                case LOOP_ALL -> "Loop all";
                case LOOP_SAME -> "Loop one";
                case RANDOM -> "Shuffle";
            };
            add(all, faces, Face.SLOPE, Control.Kind.BUTTON, name, u, 11.4f,
                    new Link(station -> 0, station -> "", (station, steps, player) -> station.pressMode(mode)));
            lamps.add(new Light(name, Face.SLOPE, u, 10.1f, Lamp.Color.AMBER,
                    panel -> panel.view().on() && panel.view().mode() == mode));
        }
        NAME = add(all, faces, Face.FRONT, Control.Kind.LABEL, "Name", 8, 2.3f, nothing());
        add(all, faces, Face.FRONT, Control.Kind.POWER, "Power", 12.1f, 6.3f, new Link(station -> station.isOn() ? 1 : 0,
                station -> "", (station, steps, player) -> station.pressPower()));
        add(all, faces, Face.TOP, Control.Kind.SLOT, "Import files", 8, 2, nothing());
        CONTROLS = List.copyOf(all);
        FACES = List.copyOf(faces);
        LAMPS = List.copyOf(lamps);
    }

    private StationFront() {}

    private static Link nothing() {
        return new Link(station -> 0, station -> "", (station, steps, player) -> false);
    }

    private static Control add(List<Control> all, List<Face> faces, Face face, Control.Kind kind, String name, float u,
                               float v, Link link) {
        Control control = Surplus.fitted(Control.linked(kind, name, u, v, link));
        all.add(control);
        faces.add(face);
        return control;
    }

    public static StationLink linkOf(Control control) {
        return (StationLink) control.link();
    }

    public static Face faceOf(int control) {
        return FACES.get(control);
    }

    public static Vec3 point(BlockPos pos, Direction facing, Face face, double u, double v, double out) {
        double from = out - face.inset;
        double y = face.y + face.downY * v + face.outY * from, depth = face.depth + face.downDepth * v + face.outDepth * from;
        return RackFace.point(pos, facing, u, TALL - y, -depth * RackFace.PIXEL);
    }

    @Nullable
    public static Aim aim(BlockPos pos, Direction facing, Vec3 eye, Vec3 hit) {
        Vec3 from = eye.distanceToSqr(hit) > FARTHEST_EYE * FARTHEST_EYE
                ? hit.add(Vec3.atLowerCornerOf(facing.getNormal()).scale(RISE / SLOPE)).add(0, RUN / SLOPE, 0) : eye;
        double startY = height(pos, from), startDepth = depth(pos, facing, from), startU = RackFace.u(pos, facing, from);
        double alongY = height(pos, hit) - startY, alongDepth = depth(pos, facing, hit) - startDepth;
        double alongU = RackFace.u(pos, facing, hit) - startU;
        for (Face face : Face.values()) {
            double toward = alongY * face.outY + alongDepth * face.outDepth;
            if (toward >= -1.0e-9) continue;
            double above = (startY - face.y) * face.outY + (startDepth - face.depth) * face.outDepth;
            if (above < -1.0e-6 || !inside(face, above / -toward, startU, startY, startDepth, alongU, alongY, alongDepth)) continue;
            double reached = (above + face.inset) / -toward;
            if (!inside(face, reached, startU, startY, startDepth, alongU, alongY, alongDepth)) return null;
            double v = (startY + alongY * reached - face.y) * face.downY
                    + (startDepth + alongDepth * reached - face.depth) * face.downDepth;
            return new Aim(face, (float) (startU + alongU * reached), (float) v);
        }
        return null;
    }

    private static boolean inside(Face face, double at, double startU, double startY, double startDepth, double alongU,
                                  double alongY, double alongDepth) {
        double u = startU + alongU * at;
        double v = (startY + alongY * at - face.y) * face.downY + (startDepth + alongDepth * at - face.depth) * face.downDepth;
        return u >= 0 && u <= WIDE && v >= 0 && v <= face.length;
    }

    private static double height(BlockPos pos, Vec3 at) {
        return (at.y - pos.getY()) / RackFace.PIXEL;
    }

    private static double depth(BlockPos pos, Direction facing, Vec3 at) {
        return (0.5 - at.subtract(Vec3.atCenterOf(pos)).dot(Vec3.atLowerCornerOf(facing.getNormal()))) / RackFace.PIXEL;
    }

    public static int at(StationBlockEntity station, Vec3 eye, Vec3 hit) {
        Aim aim = aim(station.getBlockPos(), station.facing(), eye, hit);
        if (aim == null) return -1;
        int best = -1;
        float nearest = Float.MAX_VALUE;
        for (int i = 0; i < CONTROLS.size(); i++) {
            Control control = CONTROLS.get(i);
            float distance = control.distanceTo(aim.u(), aim.v());
            if (FACES.get(i) != aim.face() || distance > control.reach() || distance >= nearest) continue;
            nearest = distance;
            best = i;
        }
        return best;
    }

    @Nullable
    public static Component lampAt(StationBlockEntity station, Vec3 eye, Vec3 hit) {
        Aim aim = aim(station.getBlockPos(), station.facing(), eye, hit);
        StationPanel panel = station.panel();
        if (aim == null || panel == null) return null;
        for (Light lamp : LAMPS) {
            if (lamp.face() != aim.face() || Math.hypot(lamp.u() - aim.u(), lamp.v() - aim.v()) > LAMP_REACH * 0.6) continue;
            Component problem = lamp.color() == Lamp.Color.RED ? panel.problem() : null;
            return Component.translatable("message.openchannel.control_value", lamp.name(), problem != null ? problem
                    : Component.translatable(lamp.lit().test(panel) ? "message.openchannel.control_on" : "message.openchannel.control_off"));
        }
        return null;
    }

    private static String playShown(StationBlockEntity station) {
        if (!station.marked().isEmpty()) return "start " + station.title(station.marked());
        return station.runningNow() ? "playing" : "stopped";
    }

    private static String trackShown(StationBlockEntity station) {
        if (!station.marked().isEmpty()) return station.title(station.marked()) + ", press Play to start it";
        return station.playingSource().isBlank() ? "none" : station.title(station.playingSource());
    }

    private static String positionShown(StationBlockEntity station) {
        long length = station.lengthNow();
        if (length == StationView.LIVE) return "live";
        return length <= 0 ? "-:--" : clock(station.positionNow()) + " of " + clock(length);
    }

    public static String clock(long millis) {
        long seconds = Math.max(0, millis) / 1000;
        return seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
    }
}

package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.rack.Cabling;
import dev.openchannel.rack.Control;
import dev.openchannel.rack.Controls;
import dev.openchannel.rack.RackFace;
import dev.openchannel.radio.Frequency;
import dev.openchannel.rack.modules.Transmitter;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.station.Links;
import dev.openchannel.station.PlayMode;
import dev.openchannel.station.StationBlock;
import dev.openchannel.station.StationBlockEntity;
import dev.openchannel.station.StationClips;
import dev.openchannel.station.StationFront;
import dev.openchannel.station.StationPanel;
import dev.openchannel.station.StationStore;
import dev.openchannel.station.StationView;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StationFrontTests {
    private static final BlockPos STATION = new BlockPos(1, 1, 1);
    private static final Frequency FM = Frequency.ofHundredths(9835);
    private static final String ONE = "https://front.example.com/one", TWO = "https://front.example.com/two";

    private StationFrontTests() {}

    private static StationBlockEntity place(GameTestHelper helper, Direction facing) {
        helper.setBlock(STATION, ModBlocks.STATION.get().defaultBlockState().setValue(StationBlock.FACING, facing));
        return (StationBlockEntity) helper.getBlockEntity(STATION);
    }

    private static int indexOf(String name) {
        for (int i = 0; i < StationFront.CONTROLS.size(); i++) {
            if (StationFront.CONTROLS.get(i).name().equals(name)) return i;
        }
        throw new IllegalArgumentException(name);
    }

    private static boolean use(GameTestHelper helper, String name, int steps) {
        return Controls.use(helper.getLevel(), new Controls.Place(helper.absolutePos(STATION), 0, indexOf(name)), steps, null);
    }

    private static BlockHitResult seen(GameTestHelper helper, Vec3 eye, Vec3 point) {
        BlockPos pos = helper.absolutePos(STATION);
        Vec3 past = point.add(point.subtract(eye).normalize().scale(0.5));
        return helper.getBlockState(STATION).getShape(helper.getLevel(), pos).clip(eye, past, pos);
    }

    @GameTest(template = "empty")
    public static void everyControlIsFoundWhereItIsDrawnFromSeveralEyes(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(STATION);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            place(helper, facing);
            Vec3 ahead = Vec3.atLowerCornerOf(facing.getNormal()), side = Vec3.atLowerCornerOf(facing.getClockWise().getNormal());
            for (Vec3 eye : List.of(pos.getCenter().add(ahead.scale(1.5)).add(0, 1.3, 0),
                    pos.getCenter().add(ahead.scale(2.5)).add(side.scale(0.8)).add(0, 1.2, 0),
                    pos.getCenter().add(ahead.scale(1.8)).add(side.scale(-0.6)).add(0, 0.9, 0))) {
                for (int i = 0; i < StationFront.CONTROLS.size(); i++) {
                    Control control = StationFront.CONTROLS.get(i);
                    Vec3 point = StationFront.point(pos, facing, StationFront.faceOf(i), control.u(), control.v(), 0);
                    BlockHitResult hit = seen(helper, eye, point);
                    check(helper, hit != null, control.name() + " can be hit, facing " + facing);
                    check(helper, new Controls.Place(pos, 0, i).equals(Controls.at(helper.getLevel(), pos, hit.getDirection(),
                            hit.getLocation(), eye)), control.name() + " is found where it is drawn, facing " + facing);
                }
            }
            Vec3 back = pos.getCenter().add(ahead.scale(-2));
            check(helper, Controls.at(helper.getLevel(), pos, facing.getOpposite(), pos.getCenter().add(ahead.scale(-0.5)), back) == null,
                    "nothing to press on the back, facing " + facing);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void nothingOverlapsOrSticksOut(GameTestHelper helper) {
        List<Control> all = StationFront.CONTROLS;
        for (int i = 0; i < all.size(); i++) {
            Control one = all.get(i);
            StationFront.Face face = StationFront.faceOf(i);
            float half = one.half() + one.kind().stretch();
            check(helper, one.u() - half >= 0.4 && one.u() + half <= 15.6 && one.v() - one.half() >= 0.4
                    && one.v() + one.half() <= face.length() - 0.4, one.name() + " stays on its panel");
            for (int j = i + 1; j < all.size(); j++) {
                Control two = all.get(j);
                if (StationFront.faceOf(j) != face) continue;
                double wide = Math.abs(one.u() - two.u()) - half - two.half() - two.kind().stretch();
                double tall = Math.abs(one.v() - two.v()) - one.half() - two.half();
                check(helper, Math.max(wide, tall) >= 0, one.name() + " and " + two.name() + " overlap");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void thePatchCableOnlyGoesInAtTheBack(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(STATION);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            place(helper, facing);
            for (Direction side : Direction.values()) {
                Cabling.Plug found = Cabling.plugAt(helper.getLevel(), pos, side, pos.getCenter().relative(side, 0.5));
                check(helper, side == facing.getOpposite() ? new Cabling.Station(pos).equals(found) : found == null,
                        "the port facing " + facing + " from " + side + ": " + found);
            }
        }
        check(helper, RackFace.point(pos, Direction.SOUTH, StationFront.PORT_U, StationFront.PORT_V, 0).y < pos.getY() + 0.4,
                "it sits low");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theFrontPlaysAndSwitches(GameTestHelper helper) {
        StationBlockEntity station = place(helper, Direction.NORTH);
        StationStore store = StationStore.of(helper.getLevel().getServer());
        store.addLink(new Links.Link(ONE, "One", true));
        store.addLink(new Links.Link(TWO, "Two", true));
        try {
            for (String name : List.of("Play", "Next", "Previous", "Page", "Track", "Seek")) {
                check(helper, !use(helper, name, 1), name + " does nothing while the station is off");
            }
            check(helper, use(helper, "Power", 1) && station.isOn(), "POWER on");
            station.apply("Front", FM, ONE, true);
            check(helper, use(helper, "Play", 1) && !station.playback().running(), "PLAY stops what plays");
            check(helper, use(helper, "Play", 1) && station.playback().running(), "and starts it again");
            for (int i = 0; i < 200 && !station.marked().equals(TWO); i++) use(helper, "Track", 1);
            check(helper, station.marked().equals(TWO) && station.source().equals(ONE), "TRACK only marks, the music goes on");
            check(helper, use(helper, "Play", 1) && station.source().equals(TWO) && station.marked().isEmpty()
                    && station.playback().running(), "PLAY starts the marked track");
            check(helper, use(helper, "Previous", 1) && !station.source().equals(TWO), "PREVIOUS goes back");
            station.apply("Front", FM, ONE, true);
            check(helper, !use(helper, "Seek", 1), "a live stream can't be moved");
            check(helper, use(helper, "Shuffle", 1) && station.mode() == PlayMode.RANDOM && !use(helper, "Shuffle", 1),
                    "the order buttons pick the order");
            for (int page = 1; page <= StationPanel.PAGES; page++) {
                check(helper, use(helper, "Page", 1) && station.page() == page % StationPanel.PAGES, "PAGE goes round");
            }
            check(helper, use(helper, "Power", 1) && !station.isOn(), "POWER off");
            check(helper, !use(helper, "Import files", 1) && !use(helper, "Add a link", 1) && !use(helper, "Name", 1),
                    "what opens on your side does nothing on the server");
        } finally {
            store.removeLink(ONE);
            store.removeLink(TWO);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void aFileInTheFolderShowsUpInTheList(GameTestHelper helper) {
        String name = "front_" + java.util.UUID.randomUUID() + ".wav";
        java.nio.file.Path file = StationClips.folder().resolve(name);
        try {
            java.nio.file.Files.createDirectories(StationClips.folder());
            java.nio.file.Files.write(file, new byte[1]);
        } catch (java.io.IOException e) {
            helper.fail(e.toString());
        }
        long since = System.currentTimeMillis();
        helper.succeedWhen(() -> {
            StationClips.availableRecently();
            check(helper, System.currentTimeMillis() - since > 100 && StationClips.availableRecently().contains(name), "it is listed");
            try {
                java.nio.file.Files.deleteIfExists(file);
            } catch (java.io.IOException e) {
                helper.fail(e.toString());
            }
        });
    }

    @GameTest(template = "empty")
    public static void theNameIsWrittenOnTheStrip(GameTestHelper helper) {
        StationBlockEntity station = place(helper, Direction.NORTH);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos pos = helper.absolutePos(STATION);
        check(helper, Controls.write(helper.getLevel(), new Controls.Place(pos, 0, indexOf("Name")), "  Harbour Radio ", player)
                && station.stationName().equals("Harbour Radio"), "the strip names the station: " + station.stationName());
        check(helper, !Controls.write(helper.getLevel(), new Controls.Place(pos, 0, indexOf("Play")), "no", player)
                && station.stationName().equals("Harbour Radio"), "nothing else can be written on");
        Vec3 corner = StationFront.point(pos, Direction.NORTH, StationFront.Face.FRONT, 0.6, 9, 0);
        player.setPos(corner.x, corner.y - player.getEyeHeight(), corner.z - 2);
        check(helper, helper.getBlockState(STATION).useWithoutItem(helper.getLevel(), player, new BlockHitResult(corner,
                Direction.NORTH, pos, false)) == InteractionResult.PASS, "bare panel does nothing");
        helper.succeed();
    }

    private static StationView view(boolean on, long position, long length, PlayMode mode, StationView.Status status,
                                    StationView.Outlet... outlets) {
        return new StationView(BlockPos.ZERO, "x", List.of(outlets), 0, "a.mp3", on, List.of("a.mp3"), status, 1, 1, true,
                position, length, mode, List.of(), false, "");
    }

    @GameTest(template = "empty")
    public static void theLampsAndTheClockFollowTheView(GameTestHelper helper) {
        StationView.Outlet good = new StationView.Outlet(FM, Transmitter.Status.ON_AIR, "one", null);
        StationView.Outlet bad = new StationView.Outlet(FM, Transmitter.Status.ON_AIR, "two", StationView.Status.OFF_TUNE);
        StationView.Outlet off = new StationView.Outlet(FM, Transmitter.Status.SWITCHED_OFF, "", null);
        StationPanel fine = new StationPanel(view(true, 1000, 60_000, PlayMode.LOOP_ALL, StationView.Status.ON_AIR, good), 0, "");
        check(helper, fine.onAir() && fine.playing() && fine.problem() == null, "all works");
        check(helper, fine.positionAfter(5000) == 6000 && fine.positionAfter(90_000) == 60_000, "the clock goes on by itself and stops at the end");
        StationPanel same = new StationPanel(view(true, 1000, 60_000, PlayMode.LOOP_SAME, StationView.Status.ON_AIR, good), 0, "");
        check(helper, same.positionAfter(60_000) == 1000, "looping one track it starts over");
        StationPanel some = new StationPanel(view(true, 0, 60_000, PlayMode.LOOP_ALL, StationView.Status.ON_AIR, good, bad), 0, "");
        check(helper, some.onAir() && some.problem() != null, "one bad frequency lights both");
        StationPanel spare = new StationPanel(view(true, 0, 60_000, PlayMode.LOOP_ALL, StationView.Status.ON_AIR, good, off), 0, "");
        check(helper, spare.problem() == null, "a spare transmitter that is switched off is no fault");
        StationPanel none = new StationPanel(view(true, 0, 60_000, PlayMode.LOOP_ALL, StationView.Status.QUIET), 0, "");
        check(helper, !none.onAir() && none.problem() != null, "no cable is a fault");
        StationPanel dark = new StationPanel(view(false, 0, 60_000, PlayMode.LOOP_ALL, StationView.Status.OFF), 0, "");
        check(helper, !dark.onAir() && !dark.playing() && dark.problem() == null, "switched off, no lamp");
        for (StationView.Status status : StationView.Status.values()) {
            String key = "message.openchannel.station_panel_" + status.name().toLowerCase(java.util.Locale.ROOT);
            check(helper, status == StationView.Status.ON_AIR || net.minecraft.locale.Language.getInstance().has(key), key);
        }
        for (Transmitter.Status status : Transmitter.Status.values()) {
            String key = "message.openchannel.station_panel_route_" + status.name().toLowerCase(java.util.Locale.ROOT);
            check(helper, net.minecraft.locale.Language.getInstance().has(key), key);
        }
        var buffer = io.netty.buffer.Unpooled.buffer();
        StationPanel sent = new StationPanel(some.view(), 2, "b.mp3");
        StationPanel.STREAM_CODEC.encode(buffer, sent);
        check(helper, sent.equals(StationPanel.STREAM_CODEC.decode(buffer)) && !buffer.isReadable(), "it arrives as it left");
        helper.succeed();
    }
}

package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.cable.CablePath;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CablePathTests {
    private CablePathTests() {}

    @GameTest(template = "empty")
    public static void cableEndsAtItsAnchorsAndSagsInTheMiddle(GameTestHelper helper) {
        Vec3 start = new Vec3(0.0, 8.0, 0.0);
        Vec3 end = new Vec3(0.0, 8.0, 4.0);
        Vec3 face = new Vec3(1.0, 0.0, 0.0);
        List<Vec3> points = CablePath.spline(start, face, end, face);
        check(helper, points.size() > 2, "a cable has interior points");
        check(helper, points.getFirst().equals(start), "a cable starts at its anchor");
        check(helper, points.getLast().equals(end), "a cable ends at its anchor");
        Vec3 middle = points.get(points.size() / 2);
        check(helper, middle.y < start.y, "a cable sags below its anchors");
        check(helper, middle.y > start.y - 1.0, "a cable sag is bounded");
        Vec3 first = points.get(1).subtract(points.get(0)).normalize();
        Vec3 last = points.get(points.size() - 1).subtract(points.get(points.size() - 2)).normalize();
        check(helper, first.dot(face) > 0.85, "a cable leaves its face along the face normal");
        check(helper, last.dot(face) < -0.85, "a cable enters its face along the face normal");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void cablePointsArePushedOutOfBlocks(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(new BlockPos(4, 10, 4));
        helper.setBlock(new BlockPos(4, 10, 4), Blocks.STONE);
        Vec3 inside = Vec3.atCenterOf(at);
        Vec3 outside = inside.add(2.0, 0.0, 0.0);
        List<Vec3> points = new ArrayList<>(List.of(outside, inside, outside));
        CablePath.avoidBlocks(helper.getLevel(), points, 0.07);
        Vec3 moved = points.get(1);
        check(helper, !moved.equals(inside), "a cable point inside a block is moved");
        check(helper, Math.abs(moved.x - inside.x) > 0.5 || Math.abs(moved.y - inside.y) > 0.5
                        || Math.abs(moved.z - inside.z) > 0.5,
                "a cable point is pushed out of the block: " + moved);
        helper.succeed();
    }
}

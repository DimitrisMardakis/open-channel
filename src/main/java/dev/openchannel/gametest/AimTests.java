package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.AimedAntennaBlock;
import dev.openchannel.block.AimedAntennaBlockEntity;
import dev.openchannel.block.AntennaAim;
import dev.openchannel.block.YagiBlock;
import dev.openchannel.network.AimPayload;
import dev.openchannel.registry.ModBlocks;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AimTests {
    private static final BlockPos AT = new BlockPos(1, 2, 1);

    private static ServerPlayer player(GameTestHelper helper, String name) {
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(), new com.mojang.authlib.GameProfile(UUID.randomUUID(), name));
        player.setPos(Vec3.atCenterOf(helper.absolutePos(AT)).add(0, 0, 2));
        return player;
    }

    private static void click(GameTestHelper helper, ServerPlayer player, boolean sneaking) {
        BlockPos real = helper.absolutePos(AT);
        player.setShiftKeyDown(sneaking);
        player.gameMode.useItemOn(player, helper.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(real), Direction.UP, real, false));
        player.setShiftKeyDown(false);
    }

    private static AntennaAim aim(GameTestHelper helper) {
        return AimedAntennaBlockEntity.aimAt(helper.getLevel(), helper.absolutePos(AT), helper.getBlockState(AT));
    }

    @GameTest(template = "empty")
    public static void anOldAntennaKeepsItsDirectionUntilItIsSet(GameTestHelper helper) {
        for (AimedAntennaBlock block : List.of(ModBlocks.YAGI.get(), ModBlocks.SECTOR_PANEL.get())) {
            for (int swing = 0; swing <= 4; swing++) {
                for (int tilt = 0; tilt <= (block.tilts() ? 4 : 0); tilt++) {
                    BlockState state = block.defaultBlockState().setValue(AimedAntennaBlock.SWING, swing);
                    if (block.tilts()) state = state.setValue(AimedAntennaBlock.TILT, tilt);
                    helper.setBlock(AT, Blocks.AIR);
                    helper.setBlock(AT, state);
                    AntennaAim old = new AntennaAim((swing - 2) * 22.5, block.tilts() ? (tilt - 2) * 22.5 : 0);
                    AimedAntennaBlockEntity antenna = helper.getBlockEntity(AT);
                    check(helper, aim(helper).equals(old), "it points where it did: " + aim(helper) + ", not " + old);
                    antenna.loadWithComponents(new CompoundTag(), helper.getLevel().registryAccess());
                    check(helper, antenna.aim().equals(old), "also with nothing saved for it");

                    AntennaAim set = new AntennaAim(-17, block.tilts() ? 31 : 0);
                    antenna.setAim(new AntennaAim(-17, 31));
                    check(helper, aim(helper).equals(set), "then it keeps what is set: " + aim(helper));
                    AimedAntennaBlockEntity other = new AimedAntennaBlockEntity(AT, state);
                    other.loadWithComponents(antenna.saveWithoutMetadata(helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
                    AimedAntennaBlockEntity seen = new AimedAntennaBlockEntity(AT, state);
                    seen.loadWithComponents(antenna.getUpdateTag(helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
                    check(helper, other.aim().equals(set) && seen.aim().equals(set)
                            && set.equals(seen.getModelData().get(AimedAntennaBlockEntity.AIM)), "in a save and for the player");
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theServerOnlyTakesWhatThePlayerHolds(GameTestHelper helper) {
        helper.setBlock(AT, ModBlocks.SECTOR_PANEL.get().defaultBlockState());
        ServerPlayer player = player(helper, "aims");
        BlockPos real = helper.absolutePos(AT);
        AimPayload turn = new AimPayload(real, new AntennaAim(10, -5));
        check(helper, !turn.applyFor(player) && aim(helper).equals(AntennaAim.STRAIGHT), "not without a click first");
        click(helper, player, false);
        check(helper, aim(helper).equals(AntennaAim.STRAIGHT), "a click changes nothing");
        check(helper, !turn.applyFor(player(helper, "other")), "and only the one who clicked");
        check(helper, turn.applyFor(player) && aim(helper).equals(new AntennaAim(10, -5)), "then it is set: " + aim(helper));
        check(helper, !new AimPayload(real, AntennaAim.STRAIGHT).applyFor(player), "once for each click");

        click(helper, player, true);
        check(helper, aim(helper).equals(new AntennaAim(10, -5)), "sneaking does nothing special on a panel");
        check(helper, new AimPayload(real, 9_999, Integer.MIN_VALUE).applyFor(player)
                && aim(helper).equals(new AntennaAim(45, -45)), "never past the end: " + aim(helper));

        click(helper, player, false);
        player.setPos(player.position().add(0, 0, 40));
        check(helper, !turn.applyFor(player) && aim(helper).equals(new AntennaAim(45, -45)), "not from far away");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aFrequencyChangeKeepsTheDirection(GameTestHelper helper) {
        helper.setBlock(AT, ModBlocks.YAGI.get().defaultBlockState());
        ServerPlayer player = player(helper, "tunes");
        click(helper, player, false);
        check(helper, new AimPayload(helper.absolutePos(AT), new AntennaAim(33, 0)).applyFor(player), "it turns");
        int cut = helper.getBlockState(AT).getValue(YagiBlock.CUT);
        click(helper, player, true);
        check(helper, helper.getBlockState(AT).getValue(YagiBlock.CUT) != cut && aim(helper).equals(new AntennaAim(33, 0)),
                "sneaking changes only the frequency: " + aim(helper));
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void whatYouPointAtFollowsTheAngle(GameTestHelper helper) {
        helper.setBlock(AT, ModBlocks.YAGI.get().defaultBlockState());
        AimedAntennaBlockEntity antenna = helper.getBlockEntity(AT);
        BlockPos real = helper.absolutePos(AT);
        var before = helper.getBlockState(AT).getShape(helper.getLevel(), real).bounds();
        antenna.setAim(new AntennaAim(30, 0));
        var after = helper.getBlockState(AT).getShape(helper.getLevel(), real).bounds();
        BlockState old = helper.getBlockState(AT).setValue(AimedAntennaBlock.SWING, 4);
        check(helper, after.maxX > before.maxX + 0.05, "turned right, it reaches further right: " + before + ", " + after);
        helper.setBlock(AT, Blocks.AIR);
        helper.getLevel().setBlock(real, old, Block.UPDATE_ALL);
        var far = helper.getBlockState(AT).getShape(helper.getLevel(), real).bounds();
        check(helper, !far.equals(after) && far.maxX > before.maxX, "an old one has its own: " + far);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void everyDegreeReachesTheServer(GameTestHelper helper) {
        for (int swing = -45; swing <= 45; swing++) {
            AimPayload sent = new AimPayload(helper.absolutePos(AT), new AntennaAim(swing, -swing));
            ByteBuf buffer = Unpooled.buffer();
            AimPayload.STREAM_CODEC.encode(buffer, sent);
            check(helper, AimPayload.STREAM_CODEC.decode(buffer).equals(sent) && !buffer.isReadable(), "it arrives: " + sent);
            check(helper, AntennaAim.ofHalves(sent.swingHalves(), sent.tiltHalves()).equals(new AntennaAim(swing, -swing)), "exactly");
        }
        check(helper, AntennaAim.nearest(12.4, 5) == 10 && AntennaAim.nearest(-12.6, 5) == -15 && AntennaAim.nearest(80, 1) == 45
                && new AntennaAim(Double.NaN, 1e9).equals(new AntennaAim(0, 45)), "and it snaps to the steps");
        helper.succeed();
    }
}

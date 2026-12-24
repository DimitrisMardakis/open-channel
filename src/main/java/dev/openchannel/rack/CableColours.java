package dev.openchannel.rack;

import dev.openchannel.cable.CableSpace;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.Wire;
import dev.openchannel.world.SableSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.WoolCarpetBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class CableColours {
    private static final double REACH = 8;

    public record Click(BlockPos rack, int bay, int port, boolean leaving, Vec3 at, boolean bare) {
        public static Click on(Wire wire, Vec3 at, boolean bare) {
            boolean leaving = wire.from().module();
            Wire.End end = leaving ? wire.from() : wire.to();
            return new Click(end.node().rack(), end.node().bay(), end.port(), leaving, at, bare);
        }

        private boolean means(Wire wire) {
            Wire.End end = leaving ? wire.from() : wire.to();
            return !wire.isLandline() && end.port() == port && new ModuleNode.Id(rack, bay).equals(end.node());
        }
    }

    public enum Result { DONE, SAME, NO_CARPET, NOT_ALLOWED, TOO_FAR, NO_CABLE }

    private CableColours() {}

    @Nullable
    public static DyeColor of(ItemStack stack) {
        return Block.byItem(stack.getItem()) instanceof WoolCarpetBlock carpet ? carpet.getColor() : null;
    }

    public static ItemStack carpetOf(Player player) {
        ItemStack main = player.getMainHandItem(), other = player.getOffhandItem();
        if (of(main) != null) return main;
        return main.isEmpty() && of(other) != null ? other : ItemStack.EMPTY;
    }

    private static boolean near(Wire wire, Vec3 at) {
        AABB all = null;
        for (BlockPos stop : wire.stops()) {
            AABB one = new AABB(stop);
            all = all == null ? one : all.minmax(one);
        }
        return all != null && all.inflate(CableSpace.MARGIN + 1).contains(at);
    }

    public static Result use(ServerLevel level, Player player, Click click) {
        ItemStack carpet = carpetOf(player);
        DyeColor colour = of(carpet);
        if (colour == null) return Result.NO_CARPET;
        BlockPos at = BlockPos.containing(click.at());
        if (player.isSpectator() || !player.mayBuild() || !level.mayInteract(player, at)) return Result.NOT_ALLOWED;
        Vec3 where = SableSupport.project(level, click.at());
        if (!(player.getEyePosition().distanceToSqr(where) <= REACH * REACH)) return Result.TOO_FAR;
        RackModuleStore store = RackModuleStore.of(level);
        Wire wire = store.findWire(click::means);
        if (wire == null) return Result.NO_CABLE;
        if (!near(wire, click.at())) return Result.TOO_FAR;
        if (!store.colourWire(wire, click.bare() ? null : colour)) return Result.SAME;
        if (!click.bare() && !player.getAbilities().instabuild) carpet.shrink(1);
        level.playSound(null, where.x, where.y, where.z, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 0.6f, 1.2f);
        return Result.DONE;
    }
}

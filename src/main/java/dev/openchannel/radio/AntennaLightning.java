package dev.openchannel.radio;

import dev.openchannel.block.AntennaBaseBlockEntity;
import dev.openchannel.block.CollinearBlock;
import dev.openchannel.block.FmDipoleBlock;
import dev.openchannel.block.SurgeProtectionBlock;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.signal.Collinear;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public final class AntennaLightning {
    public static final int NORMAL_STRIKE_CHANCE = 100_000;
    public static final int ANTENNA_STRIKE_WEIGHT = 5;

    private AntennaLightning() {}

    public static void tick(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            if (!level.isThundering()) continue;
            AntennaStore store = AntennaStore.of(level);
            if (store.size() == 0) continue;
            for (BlockPos at : store.positions()) {
                if (level.random.nextInt(NORMAL_STRIKE_CHANCE) < ANTENNA_STRIKE_WEIGHT) {
                    strike(level, at, false);
                }
            }
        }
    }

    public static void strike(ServerLevel level, BlockPos base, boolean visualOnly) {
        if (!level.isLoaded(base)) return;
        if (!(level.getBlockEntity(base) instanceof AntennaBaseBlockEntity antenna)) return;
        int height = antenna.height();
        BlockPos target = base.above(Math.max(0, height));
        if (!SurgeProtectionBlock.beside(level, base)) {
            destroy(level, base);
        }
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt == null) return;
        bolt.moveTo(Vec3.atBottomCenterOf(target));
        bolt.setVisualOnly(visualOnly);
        level.addFreshEntity(bolt);
    }

    public static void destroy(ServerLevel level, BlockPos base) {
        BlockPos.MutableBlockPos at = base.above().mutable();
        while (level.getBlockState(at).getBlock() instanceof TestLatticeBlock) at.move(0, 1, 0);
        Collinear collinear = CollinearBlock.standingOn(level, at);
        for (int i = collinear == null ? -1 : collinear.sections() - 1; i >= 0; i--) {
            level.setBlock(at.above(i), Blocks.AIR.defaultBlockState(), 3);
        }
        at.set(base.above());
        while (level.getBlockState(at).getBlock() instanceof TestLatticeBlock) {
            level.setBlock(at.immutable(), Blocks.AIR.defaultBlockState(), 3);
            at.move(0, 1, 0);
        }
        if (level.getBlockState(at).getBlock() instanceof FmDipoleBlock) {
            level.setBlock(at.immutable(), Blocks.AIR.defaultBlockState(), 3);
        }
        level.setBlock(base, Blocks.AIR.defaultBlockState(), 3);
        AntennaStore.of(level).forget(base);
    }
}

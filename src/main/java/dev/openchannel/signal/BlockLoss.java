package dev.openchannel.signal;

import dev.openchannel.OpenChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class BlockLoss {
    public record Materials(float lightDb, float woodDb, float solidDb, float metalDb, float waterDb) {
        public static final Materials DEFAULTS = new Materials(2f, 4f, 8f, 30f, 10f);
    }

    public static final TagKey<Block> LIGHT = tag("signal/light");
    public static final TagKey<Block> WOOD = tag("signal/wood");
    public static final TagKey<Block> METAL = tag("signal/metal");
    public static final TagKey<Block> MESH = tag("signal/mesh");
    public static final TagKey<Block> IGNORE = tag("signal/ignore");

    private static final Set<SoundType> METAL_SOUNDS = Set.of(SoundType.METAL, SoundType.COPPER, SoundType.COPPER_BULB,
            SoundType.COPPER_GRATE, SoundType.NETHERITE_BLOCK, SoundType.ANVIL, SoundType.CHAIN, SoundType.LANTERN,
            SoundType.HEAVY_CORE, SoundType.VAULT);
    private static final Set<SoundType> LIGHT_SOUNDS = Set.of(SoundType.GLASS, SoundType.WOOL);
    private static final Set<SoundType> WOOD_SOUNDS = Set.of(SoundType.WOOD, SoundType.BAMBOO_WOOD,
            SoundType.NETHER_WOOD, SoundType.CHERRY_WOOD);

    public record Profile(float materialDb, @Nullable List<AABB> boxes, float fluidDb) {
        public static final Profile NOTHING = new Profile(0f, List.of(), 0f);
    }

    private final Materials materials;
    private final Map<BlockState, Profile> cache = new ConcurrentHashMap<>();

    public BlockLoss(Materials materials) {
        this.materials = materials;
    }

    public Materials materials() {
        return materials;
    }

    public void clear() {
        cache.clear();
    }

    public Profile profile(BlockState state) {
        Profile cached = cache.get(state);
        if (cached != null) return cached;
        Profile profile = workOut(state);
        cache.put(state, profile);
        return profile;
    }

    public float lossPerBlock(BlockState state) {
        Profile profile = profile(state);
        boolean solid = profile.boxes() == null || !profile.boxes().isEmpty();
        return Math.max(solid ? profile.materialDb() : 0f, profile.fluidDb());
    }

    private Profile workOut(BlockState state) {
        if (state.isAir()) return Profile.NOTHING;
        float fluidDb = state.getFluidState().is(FluidTags.WATER) ? materials.waterDb()
                : state.getFluidState().is(FluidTags.LAVA) ? materials.solidDb() : 0f;
        if (state.is(IGNORE)) return new Profile(0f, List.of(), fluidDb);

        List<AABB> boxes = state.is(MESH) ? null : boxesOf(state);
        return new Profile(materialDb(state), boxes, fluidDb);
    }

    private float materialDb(BlockState state) {
        if (state.is(METAL) || state.is(MESH)) return materials.metalDb();
        if (state.is(LIGHT)) return materials.lightDb();
        if (state.is(WOOD)) return materials.woodDb();
        SoundType sound = state.getSoundType();
        if (METAL_SOUNDS.contains(sound)) return materials.metalDb();
        if (LIGHT_SOUNDS.contains(sound)) return materials.lightDb();
        if (WOOD_SOUNDS.contains(sound)) return materials.woodDb();
        return materials.solidDb();
    }

    @Nullable
    private static List<AABB> boxesOf(BlockState state) {
        VoxelShape shape;
        try {
            shape = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        } catch (RuntimeException e) {
            return null;
        }
        if (shape == Shapes.block()) return null;
        if (shape.isEmpty()) return List.of();
        return List.copyOf(shape.toAabbs());
    }

    private static TagKey<Block> tag(String path) {
        return TagKey.create(Registries.BLOCK, OpenChannel.id(path));
    }
}

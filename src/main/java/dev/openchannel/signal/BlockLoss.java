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
    public static final double REFERENCE_MHZ = 100.0;
    private static final float MIN_SCALE = 0.25f;
    private static final float MAX_SCALE = 8.0f;
    private static final double LIGHT_EXPONENT = 0.55;
    private static final double WOOD_EXPONENT = 0.45;
    private static final double SOLID_EXPONENT = 0.40;
    private static final double METAL_EXPONENT = 0.10;
    private static final double WATER_EXPONENT = 1.10;

    public enum Kind {
        NONE, LIGHT, WOOD, SOLID, METAL, WATER
    }

    public record Materials(float lightDb, float woodDb, float solidDb, float metalDb, float waterDb) {
        public static final Materials DEFAULTS = new Materials(2f, 4f, 8f, 30f, 10f);
    }

    public record Scales(float light, float wood, float solid, float metal, float water) {
        public static final Scales NEUTRAL = new Scales(1f, 1f, 1f, 1f, 1f);

        public float of(Kind kind) {
            return switch (kind) {
                case LIGHT -> light;
                case WOOD -> wood;
                case SOLID -> solid;
                case METAL -> metal;
                case WATER -> water;
                case NONE -> 1f;
            };
        }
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

    public record Profile(float materialDb, @Nullable List<AABB> boxes, float fluidDb,
                          Kind materialKind, Kind fluidKind) {
        public static final Profile NOTHING = new Profile(0f, List.of(), 0f, Kind.NONE, Kind.NONE);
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

    public float lossPerBlock(BlockState state, double frequencyMhz) {
        return lossPerBlock(profile(state), scales(frequencyMhz));
    }

    public float lossPerBlock(Profile profile, Scales scales) {
        boolean solid = profile.boxes() == null || !profile.boxes().isEmpty();
        return Math.max(solid ? profile.materialDb() * scales.of(profile.materialKind()) : 0f,
                profile.fluidDb() * scales.of(profile.fluidKind()));
    }

    public float materialDb(Profile profile, Scales scales) {
        return profile.materialDb() * scales.of(profile.materialKind());
    }

    public float fluidDb(Profile profile, Scales scales) {
        return profile.fluidDb() * scales.of(profile.fluidKind());
    }

    public Scales scales(double frequencyMhz) {
        if (!(frequencyMhz > 0.0) || !Double.isFinite(frequencyMhz)) return Scales.NEUTRAL;
        double ratio = frequencyMhz / REFERENCE_MHZ;
        return new Scales(
                scale(ratio, LIGHT_EXPONENT),
                scale(ratio, WOOD_EXPONENT),
                scale(ratio, SOLID_EXPONENT),
                scale(ratio, METAL_EXPONENT),
                scale(ratio, WATER_EXPONENT));
    }

    private static float scale(double ratio, double exponent) {
        double value = Math.pow(ratio, exponent);
        return (float) Math.clamp(value, MIN_SCALE, MAX_SCALE);
    }

    public float reflectionAmplitude(BlockState state, double frequencyMhz) {
        Profile profile = profile(state);
        Kind kind = state.getFluidState().is(FluidTags.WATER) ? Kind.WATER
                : profile.materialKind() != Kind.NONE ? profile.materialKind() : profile.fluidKind();
        double amplitude = switch (kind) {
            case METAL -> 0.90;
            case WATER -> 0.75;
            case SOLID -> 0.55;
            case WOOD -> 0.35;
            case LIGHT -> 0.25;
            case NONE -> 0.20;
        };
        if (frequencyMhz > 0.0 && Double.isFinite(frequencyMhz)) {
            amplitude *= Math.pow(Math.min(4.0, Math.max(0.25, frequencyMhz / REFERENCE_MHZ)), -0.05);
        }
        return (float) Math.clamp(amplitude, 0.0, 0.98);
    }

    public boolean isSolid(BlockState state) {
        return lossPerBlock(state) > 0f;
    }

    private Profile workOut(BlockState state) {
        if (state.isAir()) return Profile.NOTHING;
        float fluidDb = state.getFluidState().is(FluidTags.WATER) ? materials.waterDb()
                : state.getFluidState().is(FluidTags.LAVA) ? materials.solidDb() : 0f;
        Kind fluidKind = state.getFluidState().is(FluidTags.WATER) ? Kind.WATER
                : state.getFluidState().is(FluidTags.LAVA) ? Kind.SOLID : Kind.NONE;
        if (state.is(IGNORE)) return new Profile(0f, List.of(), fluidDb, Kind.NONE, fluidKind);

        List<AABB> boxes = state.is(MESH) ? null : boxesOf(state);
        Classified material = classify(state);
        return new Profile(material.db(), boxes, fluidDb, material.kind(), fluidKind);
    }

    private record Classified(float db, Kind kind) {}

    private Classified classify(BlockState state) {
        if (state.is(METAL) || state.is(MESH)) return new Classified(materials.metalDb(), Kind.METAL);
        if (state.is(LIGHT)) return new Classified(materials.lightDb(), Kind.LIGHT);
        if (state.is(WOOD)) return new Classified(materials.woodDb(), Kind.WOOD);
        SoundType sound = state.getSoundType();
        if (METAL_SOUNDS.contains(sound)) return new Classified(materials.metalDb(), Kind.METAL);
        if (LIGHT_SOUNDS.contains(sound)) return new Classified(materials.lightDb(), Kind.LIGHT);
        if (WOOD_SOUNDS.contains(sound)) return new Classified(materials.woodDb(), Kind.WOOD);
        return new Classified(materials.solidDb(), Kind.SOLID);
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

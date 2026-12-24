package dev.openchannel.client;

import com.mojang.math.Transformation;
import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.RackBays;
import dev.openchannel.rack.RackModuleItem;
import dev.openchannel.registry.ModBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.QuadTransformers;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

final class RackModel extends BakedModelWrapper<BakedModel> {
    private static final float BAY_HEIGHT = 4f / 16f;
    private static final ChunkRenderTypeSet CUTOUT = ChunkRenderTypeSet.of(RenderType.cutout());

    private record Fitted(Item item, Direction facing, int lowest) {}

    private final Map<Fitted, List<BakedQuad>> cases;

    private RackModel(BakedModel rack, Map<Fitted, List<BakedQuad>> cases) {
        super(rack);
        this.cases = cases;
    }

    static void wrap(ModelEvent.ModifyBakingResult event) {
        Map<Fitted, List<BakedQuad>> cases = new ConcurrentHashMap<>();
        for (BlockState state : ModBlocks.EQUIPMENT_RACK.get().getStateDefinition().getPossibleStates()) {
            event.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state), (at, rack) -> new RackModel(rack, cases));
        }
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
        ChunkRenderTypeSet own = super.getRenderTypes(state, random, data);
        return data.has(RackBlockEntity.FITTED) ? ChunkRenderTypeSet.union(own, CUTOUT) : own;
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data,
                                    @Nullable RenderType type) {
        List<BakedQuad> own = super.getQuads(state, side, random, data, type);
        List<Item> fitted = data.get(RackBlockEntity.FITTED);
        if (state == null || side != null || fitted == null || type != null && type != RenderType.cutout()) return own;
        List<BakedQuad> all = new ArrayList<>(own);
        for (int start = 0; start < fitted.size(); start++) {
            if (!(fitted.get(start) instanceof RackModuleItem module)) continue;
            all.addAll(cases.computeIfAbsent(new Fitted(module, state.getValue(RackBlock.FACING), RackBays.lowest(start, module.size())),
                    RackModel::caseOf));
        }
        return all;
    }

    private static List<BakedQuad> caseOf(Fitted module) {
        Matrix4f place = new Matrix4f().translate(0.5f, 0.5f, 0.5f)
                .rotateY((float) Math.toRadians(180f - module.facing.toYRot()))
                .translate(-0.5f, (RackBays.COUNT - 1 - module.lowest) * BAY_HEIGHT - 0.5f, -0.5f);
        IQuadTransformer move = QuadTransformers.applying(new Transformation(place));
        BakedModel model = Minecraft.getInstance().getItemRenderer().getItemModelShaper().getItemModel(module.item);
        if (model == null) return List.of();
        model = model.applyTransform(ItemDisplayContext.NONE, new com.mojang.blaze3d.vertex.PoseStack(), false);
        List<BakedQuad> quads = new ArrayList<>();
        RandomSource random = RandomSource.create(42);
        List<Direction> sides = new ArrayList<>(List.of(Direction.values()));
        sides.add(null);
        for (Direction side : sides) {
            for (BakedQuad quad : model.getQuads(null, side, random, ModelData.EMPTY, null)) {
                BakedQuad moved = move.process(quad);
                quads.add(new BakedQuad(moved.getVertices(), moved.getTintIndex(), Direction.rotate(place, quad.getDirection()),
                        moved.getSprite(), moved.isShade(), moved.hasAmbientOcclusion()));
            }
        }
        return List.copyOf(quads);
    }
}

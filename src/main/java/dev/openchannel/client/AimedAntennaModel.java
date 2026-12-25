package dev.openchannel.client;

import com.mojang.math.Transformation;
import dev.openchannel.OpenChannel;
import dev.openchannel.block.AimedAntennaBlock;
import dev.openchannel.block.AimedAntennaBlockEntity;
import dev.openchannel.block.AntennaAim;
import dev.openchannel.block.AntennaPose;
import dev.openchannel.block.YagiBlock;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.signal.YagiSize;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.QuadTransformers;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

final class AimedAntennaModel extends BakedModelWrapper<BakedModel> {
    private record Part(String name, Function<AntennaAim, Matrix4f> pose) {
        ModelResourceLocation at() {
            return ModelResourceLocation.standalone(OpenChannel.id("block/" + name));
        }
    }

    private record Piece(BakedModel model, Function<AntennaAim, Matrix4f> pose) {}

    private static final List<Part> PANEL = List.of(new Part("sector_panel/bracket", aim -> new Matrix4f()),
            new Part("sector_panel/pivot", AntennaPose::pivot), new Part("sector_panel/arm", AntennaPose::arm),
            new Part("sector_panel/cover", AntennaPose::cover));
    private static final List<Part> SHORT = List.of(new Part("yagi/short", aim -> new Matrix4f()));
    private static final List<Part> LONG = List.of(new Part("yagi/long", aim -> new Matrix4f()));

    private final List<Piece> pieces;

    private AimedAntennaModel(BakedModel mount, List<Piece> pieces) {
        super(mount);
        this.pieces = pieces;
    }

    static void ask(ModelEvent.RegisterAdditional event) {
        for (List<Part> parts : List.of(PANEL, SHORT, LONG)) parts.forEach(part -> event.register(part.at()));
    }

    static void wrap(ModelEvent.ModifyBakingResult event) {
        for (Block block : List.of(ModBlocks.SECTOR_PANEL.get(), ModBlocks.YAGI.get())) {
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                List<Piece> pieces = new ArrayList<>();
                for (Part part : partsOf(state)) {
                    BakedModel model = event.getModels().get(part.at());
                    if (model != null) pieces.add(new Piece(model, part.pose()));
                }
                event.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state),
                        (at, mount) -> new AimedAntennaModel(mount, List.copyOf(pieces)));
            }
        }
    }

    private static List<Part> partsOf(BlockState state) {
        if (!state.hasProperty(YagiBlock.SIZE)) return PANEL;
        return state.getValue(YagiBlock.SIZE) == YagiSize.LONG ? LONG : SHORT;
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data,
                                    @Nullable RenderType type) {
        List<BakedQuad> mount = super.getQuads(state, side, random, data, type);
        if (state == null || side != null) return mount;
        AntennaAim set = data.get(AimedAntennaBlockEntity.AIM);
        AntennaAim aim = set != null ? set : AimedAntennaBlock.startingAim(state);
        Matrix4f swung = AntennaPose.swung(state.getValue(AimedAntennaBlock.FACING), aim);
        List<BakedQuad> all = new ArrayList<>(mount);
        for (Piece piece : pieces) {
            Matrix4f place = new Matrix4f(swung).mul(piece.pose().apply(aim));
            IQuadTransformer move = QuadTransformers.applying(new Transformation(place));
            for (BakedQuad quad : piece.model().getQuads(null, null, random, ModelData.EMPTY, type)) {
                BakedQuad moved = move.process(quad);
                all.add(new BakedQuad(moved.getVertices(), moved.getTintIndex(), Direction.rotate(place, quad.getDirection()),
                        moved.getSprite(), moved.isShade(), moved.hasAmbientOcclusion()));
            }
        }
        return all;
    }
}

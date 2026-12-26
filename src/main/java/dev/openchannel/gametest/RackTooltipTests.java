package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.compat.jade.JadePlugin;
import dev.openchannel.compat.jade.RackTooltip;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.ITooltip;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RackTooltipTests {
    private RackTooltipTests() {}

    @GameTest(template = "empty")
    public static void jadeListsTheModulesOfARack(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 2, 2);
        helper.setBlock(at, ModBlocks.EQUIPMENT_RACK.get().defaultBlockState().setValue(RackBlock.FACING, Direction.NORTH));
        RackBlockEntity placed = (RackBlockEntity) helper.getBlockEntity(at);
        check(helper, RackTooltip.lines(placed, looking(placed, Direction.NORTH, 0.5)).isEmpty(), "an empty rack says nothing");
        ItemStack named = new ItemStack(ModItems.SCRAMBLER.get());
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Guards"));
        placed.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        placed.insert(3, named);

        var registries = helper.getLevel().registryAccess();
        RackBlockEntity seen = new RackBlockEntity(placed.getBlockPos(), placed.getBlockState());
        seen.loadWithComponents(placed.getUpdateTag(registries), registries);
        for (Direction side : List.of(Direction.NORTH, Direction.SOUTH)) {
            reads(helper, seen, side, 0.9, 0);
            reads(helper, seen, side, 0.6, 0);
            reads(helper, seen, side, 0.3, -1);
            reads(helper, seen, side, 0.1, 1);
        }
        reads(helper, seen, Direction.UP, 1, -1);
        if (ModList.get().isLoaded("jade")) {
            check(helper, WithJade.shows(seen, looking(seen, Direction.NORTH, 0.1)) == 2, "Jade gets both lines");
        }
        helper.succeed();
    }

    private static BlockHitResult looking(RackBlockEntity rack, Direction side, double height) {
        return new BlockHitResult(Vec3.atLowerCornerOf(rack.getBlockPos()).add(0.5, height, 0.5), side, rack.getBlockPos(), false);
    }

    private static void reads(GameTestHelper helper, RackBlockEntity rack, Direction side, double height, int looked) {
        List<Component> lines = RackTooltip.lines(rack, looking(rack, side, height));
        check(helper, lines.size() == 2 && lines.getFirst().getString().equals(ModItems.TRANSMITTER.get().getDescription().getString())
                && lines.getLast().getString().equals("Guards"), "from top to bottom: " + lines);
        for (int i = 0; i < 2; i++) {
            ChatFormatting colour = i == looked ? ChatFormatting.WHITE : ChatFormatting.GRAY;
            check(helper, lines.get(i).getStyle().getColor().getValue() == colour.getColor(),
                    "only the one you look at is white: " + side + " " + height + " " + lines);
        }
    }

    private static final class WithJade {
        static int shows(RackBlockEntity rack, BlockHitResult hit) {
            List<Object> added = new ArrayList<>();
            ITooltip tooltip = (ITooltip) Proxy.newProxyInstance(ITooltip.class.getClassLoader(),
                    new Class<?>[]{ITooltip.class}, (self, method, args) -> {
                        if (method.getName().equals("add")) added.add(args[0]);
                        return null;
                    });
            BlockAccessor looking = (BlockAccessor) Proxy.newProxyInstance(BlockAccessor.class.getClassLoader(),
                    new Class<?>[]{BlockAccessor.class}, (self, method, args) -> switch (method.getName()) {
                        case "getBlockEntity" -> rack;
                        case "getHitResult" -> hit;
                        default -> null;
                    });
            new JadePlugin.RackModules().appendTooltip(tooltip, looking, null);
            return added.size();
        }
    }
}

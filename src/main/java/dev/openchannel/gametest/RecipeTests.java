package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.item.RsaKeyCardItem;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModDataComponents;
import dev.openchannel.registry.ModItems;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RecipeTests {
    private static final BlockPos AT = new BlockPos(1, 1, 1);

    private RecipeTests() {}

    private static List<RecipeHolder<?>> ours(ServerLevel level) {
        return level.getRecipeManager().getRecipes().stream()
                .filter(recipe -> recipe.id().getNamespace().equals(OpenChannel.MOD_ID)).toList();
    }

    @GameTest(template = "empty")
    public static void everyItemButThePlaceholdersAndLandlinesHasARecipe(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Set<Item> made = new HashSet<>();
        for (RecipeHolder<?> recipe : ours(level)) {
            if (recipe.value().getType() == RecipeType.CRAFTING || recipe.value().getType() == RecipeType.STONECUTTING) {
                made.add(recipe.value().getResultItem(level.registryAccess()).getItem());
            }
        }
        Set<Item> without = Set.of(ModItems.QUARTER_MODULE.get(), ModItems.HALF_MODULE.get(),
                ModItems.FULL_MODULE.get(), ModItems.AUTO_TUNE_MOTOR.get(), ModBlocks.LANDLINE_ITEM.get(),
                ModBlocks.SHIELDED_LANDLINE_ITEM.get(), ModBlocks.HARDLINE_LANDLINE_ITEM.get());
        Set<String> wrong = BuiltInRegistries.ITEM.stream()
                .filter(item -> BuiltInRegistries.ITEM.getKey(item).getNamespace().equals(OpenChannel.MOD_ID))
                .filter(item -> made.contains(item) == without.contains(item))
                .map(Item::toString).collect(Collectors.toSet());
        check(helper, wrong.isEmpty(), "a recipe for everything but the placeholders and landlines, wrong: " + wrong);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void everyGridMakesOnlyItsOwnItem(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        for (RecipeHolder<?> holder : ours(level)) {
            if (!(holder.value() instanceof CraftingRecipe recipe)) continue;
            int width = recipe instanceof ShapedRecipe shaped ? shaped.getWidth() : recipe.getIngredients().size();
            int height = recipe instanceof ShapedRecipe shaped ? shaped.getHeight() : 1;
            List<ItemStack> grid = recipe.getIngredients().stream().map(ingredient -> first(helper, ingredient)).toList();
            List<RecipeHolder<CraftingRecipe>> found = level.getRecipeManager()
                    .getRecipesFor(RecipeType.CRAFTING, CraftingInput.of(width, height, grid), level);
            check(helper, found.size() == 1 && found.getFirst().id().equals(holder.id()),
                    holder.id() + " should be the only match of its grid, found "
                            + found.stream().map(RecipeHolder::id).toList());
        }
        helper.succeed();
    }

    private static ItemStack first(GameTestHelper helper, Ingredient ingredient) {
        if (ingredient.isEmpty()) return ItemStack.EMPTY;
        ItemStack stack = ingredient.getItems()[0];
        check(helper, !stack.is(Items.BARRIER), "every ingredient has items");
        return stack.copy();
    }

    @GameTest(template = "empty")
    public static void craftingAKeyCardEmptiesIt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ItemStack card = new ItemStack(ModItems.RSA_KEY_CARD.get());
        card.set(ModDataComponents.RSA_KEY.get(), UUID.randomUUID());
        CraftingInput grid = CraftingInput.of(1, 1, List.of(card));
        ItemStack made = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level)
                .map(recipe -> recipe.value().assemble(grid, level.registryAccess())).orElse(ItemStack.EMPTY);
        check(helper, made.is(ModItems.RSA_KEY_CARD.get()) && made.getCount() == 1 && !RsaKeyCardItem.hasKey(made),
                "a card with a key turns into one empty card: " + made);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void everyRecipeCanBeUnlocked(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Set<Object> unlocked = level.getServer().getAdvancements().getAllAdvancements().stream()
                .flatMap(advancement -> advancement.value().rewards().recipes().stream()).collect(Collectors.toSet());
        for (RecipeHolder<?> recipe : ours(level)) {
            check(helper, unlocked.contains(recipe.id()), recipe.id() + " shows up in the recipe book");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aBrokenLandlineDropsItself(GameTestHelper helper) {
        Stream.of(ModBlocks.LANDLINE, ModBlocks.SHIELDED_LANDLINE, ModBlocks.HARDLINE_LANDLINE).forEach(line -> {
            List<ItemStack> drops = Block.getDrops(line.get().defaultBlockState(), helper.getLevel(),
                    helper.absolutePos(AT), null);
            check(helper, drops.size() == 1 && drops.getFirst().is(line.get().asItem()) && drops.getFirst().getCount() == 1,
                    line.getId() + " should drop itself, dropped " + drops);
        });
        helper.succeed();
    }
}

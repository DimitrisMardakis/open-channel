package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.AimedAntennaBlock;
import dev.openchannel.block.AntennaAim;
import dev.openchannel.block.CollinearBlock;
import dev.openchannel.block.LatticeTower;
import dev.openchannel.block.LogPeriodicBlock;
import dev.openchannel.rack.Cabling;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.Collinear;
import dev.openchannel.station.Station;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ActionBarTests {
    private static final int SMALLEST_SCREEN = 320, EDGE = 5, SLIDER = 147;

    private static int width(String text) {
        return text.chars().map(letter -> "!',.:;i|".indexOf(letter) >= 0 ? 2
                : "`l".indexOf(letter) >= 0 ? 3
                : " ()*It[]{}\"".indexOf(letter) >= 0 ? 4
                : "<>fk".indexOf(letter) >= 0 ? 5
                : "@~".indexOf(letter) >= 0 ? 7 : 6).sum();
    }

    private static void fits(GameTestHelper helper, Component message) {
        String text = message.getString();
        check(helper, !text.contains("openchannel.") && !text.contains("%"), "has a text: " + text);
        check(helper, width(text) <= SMALLEST_SCREEN - 2 * EDGE, "fits the smallest screen: " + width(text) + ", " + text);
    }

    private static void everyState(GameTestHelper helper, Block block, Function<BlockState, Component> settings) {
        for (BlockState state : block.getStateDefinition().getPossibleStates()) {
            for (LatticeTower.PanelPlace place : LatticeTower.PanelPlace.values()) {
                fits(helper, place.report(settings.apply(state)));
            }
        }
    }

    @GameTest(template = "empty")
    public static void whatAnAntennaIsSetToFitsTheScreen(GameTestHelper helper) {
        everyState(helper, ModBlocks.LOG_PERIODIC.get(), LogPeriodicBlock::settings);
        for (AimedAntennaBlock block : List.of(ModBlocks.YAGI.get(), ModBlocks.SECTOR_PANEL.get())) {
            for (AntennaAim aim : List.of(new AntennaAim(-45, -45), new AntennaAim(38, -22.5), new AntennaAim(44, 44))) {
                everyState(helper, block, state -> block.settings(state, aim));
                for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                    check(helper, width(block.settings(state, aim).getString()) <= SLIDER, "fits above the slider: "
                            + block.settings(state, aim).getString());
                }
            }
        }
        for (int sections = 1; sections <= Collinear.MOST_SECTIONS; sections++) {
            for (int cut = 0; cut < CollinearBlock.CUTS; cut++) {
                Component set = CollinearBlock.settings(new Collinear(sections, cut));
                for (LatticeTower.PanelPlace place : LatticeTower.PanelPlace.values()) fits(helper, place.report(set));
                fits(helper, Component.translatable("message.openchannel.collinear_dipole", set));
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void whatACableSaysFitsTheScreen(GameTestHelper helper) {
        for (Cabling.Result result : Cabling.Result.values()) {
            if (result == Cabling.Result.DONE) continue;
            fits(helper, Component.translatable("message.openchannel.cable_" + result.name().toLowerCase(Locale.ROOT), 100, 100));
        }
        for (String key : List.of("anchor_first", "over_anchor", "off_anchor", "unplugged", "nothing_plugged",
                "port_behind", "port_behind_station")) {
            fits(helper, Component.translatable("message.openchannel.cable_" + key, 100));
        }
        for (String plug : List.of("antenna base -14999 319 -14999", "radio station -14999 319 -14999",
                "station " + "W".repeat(Station.NAME_LIMIT))) {
            for (String key : List.of("hover", "started", "connected")) {
                fits(helper, Component.translatable("message.openchannel.cable_" + key, plug, plug));
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void everyAntennaSaysHowToUseIt(GameTestHelper helper) {
        for (Item item : List.of(ModBlocks.LOG_PERIODIC_ITEM.get(), ModBlocks.SECTOR_PANEL_ITEM.get(),
                ModBlocks.YAGI_ITEM.get(), ModBlocks.YAGI_LONG_ITEM.get(), ModBlocks.COLLINEAR_ITEM.get(),
                ModBlocks.COLLINEAR_DIPOLES_ITEM.get(), ModBlocks.COLLINEAR_WHIP_ITEM.get())) {
            List<Component> lines = new ArrayList<>();
            item.appendHoverText(new ItemStack(item), Item.TooltipContext.EMPTY, lines, TooltipFlag.NORMAL);
            check(helper, lines.size() == 3, item + " has its lines: " + lines);
            lines.forEach(line -> fits(helper, line));
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void everyCableSaysHowToUseIt(GameTestHelper helper) {
        for (Item item : List.of(ModItems.PATCH_CABLE.get(), ModItems.TEST_CABLE_THIN.get(),
                ModItems.TEST_CABLE_SHIELDED.get(), ModItems.TEST_CABLE_HARDLINE.get())) {
            List<Component> lines = new ArrayList<>();
            item.appendHoverText(new ItemStack(item), Item.TooltipContext.EMPTY, lines, TooltipFlag.NORMAL);
            check(helper, lines.size() == 4, item + " has its lines: " + lines);
            lines.forEach(line -> fits(helper, line));
        }
        helper.succeed();
    }
}

package dev.openchannel.registry;

import dev.openchannel.OpenChannel;
import dev.openchannel.item.HandheldRadioItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(OpenChannel.MOD_ID);

    public static final DeferredItem<HandheldRadioItem> HANDHELD_RADIO = ITEMS.registerItem("handheld_radio",
            HandheldRadioItem::new,
            new Item.Properties().stacksTo(1));

    private ModItems() {}

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        modBus.addListener(ModItems::addToCreativeTabs);
    }

    private static void addToCreativeTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(HANDHELD_RADIO);
            event.accept(ModBlocks.RADIO_ITEM);
            event.accept(ModBlocks.ANTENNA_ITEM);
            event.accept(ModBlocks.ANTENNA_MAST_ITEM);
            event.accept(ModBlocks.SHIELDED_MAST_ITEM);
            event.accept(ModBlocks.HARDLINE_MAST_ITEM);
            event.accept(ModBlocks.MAINFRAME_ITEM);
            event.accept(ModBlocks.EQUIPMENT_RACK_ITEM);
            event.accept(ModBlocks.DUPLEXER_ITEM);
            event.accept(ModBlocks.SECTOR_PANEL_ITEM);
            event.accept(ModBlocks.STATION_ITEM);
            event.accept(ModBlocks.LANDLINE_ITEM);
            event.accept(ModBlocks.SHIELDED_LANDLINE_ITEM);
            event.accept(ModBlocks.HARDLINE_LANDLINE_ITEM);
        }
    }
}

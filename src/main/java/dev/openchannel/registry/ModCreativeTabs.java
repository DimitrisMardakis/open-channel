package dev.openchannel.registry;

import dev.openchannel.OpenChannel;
import dev.openchannel.rack.RackModuleItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.Set;

public final class ModCreativeTabs {
    private static final Set<DeferredItem<RackModuleItem>> UNFINISHED = Set.of(ModItems.QUARTER_MODULE,
            ModItems.HALF_MODULE, ModItems.FULL_MODULE, ModItems.AUTO_TUNE_MOTOR);

    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, OpenChannel.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> OPEN_CHANNEL = TABS.register("open_channel",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.openchannel"))
                    .withTabsBefore(CreativeModeTabs.TOOLS_AND_UTILITIES)
                    .icon(() -> ModItems.HANDHELD_RADIO.get().getDefaultInstance())
                    .displayItems((parameters, output) -> {
        output.accept(ModItems.HANDHELD_RADIO.get());
                        output.accept(ModBlocks.RADIO_ITEM.get());
                        output.accept(ModBlocks.ANTENNA_BASE_ITEM.get());
                        output.accept(ModBlocks.ANTENNA_BASE_ROUND_ITEM.get());
                        output.accept(ModBlocks.ANTENNA_BASE_CABINET_ITEM.get());
                        output.accept(ModBlocks.MAINFRAME_ITEM.get());
                        output.accept(ModBlocks.EQUIPMENT_RACK_ITEM.get());
                        output.accept(ModBlocks.SURGE_PROTECTOR_ITEM.get());
                        output.accept(ModBlocks.SURGE_PROTECTOR_CABINET_ITEM.get());
                        output.accept(ModBlocks.SURGE_PROTECTOR_GAP_ITEM.get());
                        output.accept(ModBlocks.FM_DIPOLE_ITEM.get());
                        output.accept(ModBlocks.FM_DIPOLE_RING_ITEM.get());
                        output.accept(ModBlocks.COLLINEAR_ITEM.get());
                        output.accept(ModBlocks.COLLINEAR_DIPOLES_ITEM.get());
                        output.accept(ModBlocks.COLLINEAR_WHIP_ITEM.get());
                        output.accept(ModBlocks.SECTOR_PANEL_ITEM.get());
                        output.accept(ModBlocks.YAGI_ITEM.get());
                        output.accept(ModBlocks.YAGI_LONG_ITEM.get());
                        output.accept(ModBlocks.LOG_PERIODIC_ITEM.get());
                        output.accept(ModBlocks.STATION_ITEM.get());
                        output.accept(ModBlocks.LANDLINE_ITEM.get());
                        output.accept(ModBlocks.SHIELDED_LANDLINE_ITEM.get());
                        output.accept(ModBlocks.HARDLINE_LANDLINE_ITEM.get());
                        output.accept(ModBlocks.TEST_LATTICE_ITEM.get());
                        output.accept(ModItems.TEST_CABLE_THIN.get());
                        output.accept(ModItems.TEST_CABLE_SHIELDED.get());
                        output.accept(ModItems.TEST_CABLE_HARDLINE.get());
                        output.accept(ModItems.PATCH_CABLE.get());
                        output.accept(ModItems.RSA_KEY_CARD.get());
                        output.accept(ModBlocks.CABLE_ANCHOR_ITEM.get());
                        output.accept(ModBlocks.DRAFTING_TABLE_ITEM.get());
                        ModItems.RACK_MODULES.stream().filter(module -> !UNFINISHED.contains(module))
                                .forEach(module -> output.accept(module.get()));
                    })
                    .build());

    private ModCreativeTabs() {}

    public static void register(IEventBus modBus) {
        TABS.register(modBus);
    }
}

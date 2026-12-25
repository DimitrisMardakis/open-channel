package dev.openchannel.registry;

import dev.openchannel.signal.YagiSize;
import dev.openchannel.item.CollinearItem;
import dev.openchannel.item.StyledBlockItem;
import dev.openchannel.OpenChannel;
import dev.openchannel.block.*;
import dev.openchannel.signal.Feeder;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(OpenChannel.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, OpenChannel.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(OpenChannel.MOD_ID);

    public static final DeferredBlock<RadioBlock> RADIO = BLOCKS.registerBlock("radio", RadioBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GRAY)
                    .strength(1.0f)
                    .sound(SoundType.METAL)
                    .noOcclusion());

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RadioBlockEntity>> RADIO_BLOCK_ENTITY =
            BLOCK_ENTITIES.register("radio", () ->
                    BlockEntityType.Builder.of(RadioBlockEntity::new, RADIO.get()).build(null));

    public static final DeferredItem<BlockItem> RADIO_ITEM =
            ITEMS.registerSimpleBlockItem("radio", RADIO, new Item.Properties().stacksTo(1));

    public static final DeferredBlock<AntennaBaseBlock> ANTENNA_BASE = BLOCKS.registerBlock("antenna_base",
            AntennaBaseBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(2.0f)
                    .sound(SoundType.METAL));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<AntennaBaseBlockEntity>>
            ANTENNA_BASE_BLOCK_ENTITY = BLOCK_ENTITIES.register("antenna_base", () ->
                    BlockEntityType.Builder.of(AntennaBaseBlockEntity::new, ANTENNA_BASE.get()).build(null));

    public static final DeferredItem<StyledBlockItem> ANTENNA_BASE_ITEM = baseItem("antenna_base", BaseStyle.CONCRETE);
    public static final DeferredItem<StyledBlockItem> ANTENNA_BASE_ROUND_ITEM = baseItem("antenna_base_round", BaseStyle.ROUND);
    public static final DeferredItem<StyledBlockItem> ANTENNA_BASE_CABINET_ITEM = baseItem("antenna_base_cabinet", BaseStyle.CABINET);

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredBlock<MainframeBlock> MAINFRAME = BLOCKS.registerBlock("mainframe",
            MainframeBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GRAY)
                    .strength(2.0f * 10 / 3, 2.0f)
                    .sound(SoundType.METAL)
                    .noOcclusion());

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MainframeBlockEntity>>
            MAINFRAME_BLOCK_ENTITY = BLOCK_ENTITIES.register("mainframe", () ->
                    BlockEntityType.Builder.of(MainframeBlockEntity::new, MAINFRAME.get()).build(null));

    public static final DeferredBlock<RackBlock> EQUIPMENT_RACK = BLOCKS.registerBlock("equipment_rack",
            RackBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GRAY)
                    .strength(1.5f * 10 / 3, 1.5f)
                    .sound(SoundType.METAL)
                    .noOcclusion());

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RackBlockEntity>> RACK_BLOCK_ENTITY =
            BLOCK_ENTITIES.register("equipment_rack", () ->
                    BlockEntityType.Builder.of(RackBlockEntity::new, EQUIPMENT_RACK.get()).build(null));

    public static final DeferredBlock<SurgeProtectionBlock> SURGE_PROTECTOR =
            BLOCKS.registerBlock("surge_protector", SurgeProtectionBlock::new,
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_LIGHT_GRAY)
                            .strength(1.5f)
                            .sound(SoundType.METAL)
                            .noOcclusion());

    public static final DeferredBlock<FmDipoleBlock> FM_DIPOLE = BLOCKS.registerBlock("fm_dipole",
            FmDipoleBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_LIGHT_GRAY)
                    .strength(1.0f)
                    .sound(SoundType.METAL)
                    .noOcclusion());

    public static final DeferredBlock<CollinearBlock> COLLINEAR = BLOCKS.registerBlock("collinear",
            CollinearBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.SNOW)
                    .strength(1.0f)
                    .sound(SoundType.METAL)
                    .noOcclusion());

    public static final DeferredBlock<YagiBlock> YAGI = BLOCKS.registerBlock("yagi",
            YagiBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(1.0f)
                    .sound(SoundType.METAL)
                    .noOcclusion());

    public static final DeferredBlock<LogPeriodicBlock> LOG_PERIODIC = BLOCKS.registerBlock("log_periodic",
            LogPeriodicBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(1.0f)
                    .sound(SoundType.METAL)
                    .noOcclusion());

    public static final DeferredBlock<PanelBlock> SECTOR_PANEL = BLOCKS.registerBlock("sector_panel",
            PanelBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_LIGHT_GRAY)
                    .strength(1.0f)
                    .sound(SoundType.METAL)
                    .noOcclusion());

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<AimedAntennaBlockEntity>>
            AIMED_ANTENNA_BLOCK_ENTITY = BLOCK_ENTITIES.register("aimed_antenna", () ->
                    BlockEntityType.Builder.of(AimedAntennaBlockEntity::new, YAGI.get(), SECTOR_PANEL.get()).build(null));

    public static final DeferredBlock<dev.openchannel.station.StationBlock> STATION = BLOCKS.registerBlock("station",
            dev.openchannel.station.StationBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GRAY)
                    .strength(2.0f)
                    .sound(SoundType.METAL)
                    .noOcclusion());

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.openchannel.station.StationBlockEntity>>
            STATION_BLOCK_ENTITY = BLOCK_ENTITIES.register("station", () ->
                    BlockEntityType.Builder.of(dev.openchannel.station.StationBlockEntity::new, STATION.get())
                            .build(null));

    public static final DeferredBlock<LandlineBlock> LANDLINE = BLOCKS.registerBlock("landline",
            properties -> new LandlineBlock(properties, Feeder.THIN),
            landlineProperties());

    public static final DeferredBlock<LandlineBlock> SHIELDED_LANDLINE = BLOCKS.registerBlock("shielded_landline",
            properties -> new LandlineBlock(properties, Feeder.SHIELDED),
            landlineProperties());

    public static final DeferredBlock<LandlineBlock> HARDLINE_LANDLINE = BLOCKS.registerBlock("hardline_landline",
            properties -> new LandlineBlock(properties, Feeder.HARDLINE),
            landlineProperties());

    private static BlockBehaviour.Properties landlineProperties() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.COLOR_BLACK)
                .strength(0.8f)
                .sound(SoundType.METAL)
                .noOcclusion();
    }

    public static final DeferredItem<BlockItem> MAINFRAME_ITEM =
            ITEMS.registerSimpleBlockItem("mainframe", MAINFRAME, new Item.Properties());

    public static final DeferredItem<BlockItem> EQUIPMENT_RACK_ITEM =
            ITEMS.registerSimpleBlockItem("equipment_rack", EQUIPMENT_RACK, new Item.Properties());

    public static final DeferredBlock<TestLatticeBlock> TEST_LATTICE = BLOCKS.registerBlock("test_lattice",
            TestLatticeBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(1.5f)
                    .sound(SoundType.METAL)
                    .noOcclusion());

    public static final DeferredBlock<CableAnchorBlock> CABLE_ANCHOR = BLOCKS.registerBlock("cable_anchor",
            CableAnchorBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(1.0f)
                    .sound(SoundType.METAL)
                    .noCollission()
                    .noOcclusion());

    public static final DeferredItem<BlockItem> CABLE_ANCHOR_ITEM =
            ITEMS.registerSimpleBlockItem("cable_anchor", CABLE_ANCHOR, new Item.Properties());

    public static final DeferredItem<BlockItem> TEST_LATTICE_ITEM =
            ITEMS.registerSimpleBlockItem("test_lattice", TEST_LATTICE, new Item.Properties());

    public static final DeferredItem<StyledBlockItem> SURGE_PROTECTOR_ITEM = surgeItem("surge_protector", SurgeStyle.POST);
    public static final DeferredItem<StyledBlockItem> SURGE_PROTECTOR_CABINET_ITEM = surgeItem("surge_protector_cabinet", SurgeStyle.CABINET);
    public static final DeferredItem<StyledBlockItem> SURGE_PROTECTOR_GAP_ITEM = surgeItem("surge_protector_gap", SurgeStyle.GAP);

    public static final DeferredItem<StyledBlockItem> FM_DIPOLE_ITEM = dipoleItem("fm_dipole", DipoleStyle.CROSSED);
    public static final DeferredItem<StyledBlockItem> FM_DIPOLE_RING_ITEM = dipoleItem("fm_dipole_ring", DipoleStyle.RING);

    public static final DeferredItem<CollinearItem> COLLINEAR_ITEM = collinearItem("collinear", CollinearStyle.TUBE);
    public static final DeferredItem<CollinearItem> COLLINEAR_DIPOLES_ITEM = collinearItem("collinear_dipoles", CollinearStyle.DIPOLES);
    public static final DeferredItem<CollinearItem> COLLINEAR_WHIP_ITEM = collinearItem("collinear_whip", CollinearStyle.WHIP);

    public static final DeferredItem<StyledBlockItem> YAGI_ITEM = yagiItem("yagi", YagiSize.SHORT);
    public static final DeferredItem<StyledBlockItem> YAGI_LONG_ITEM = yagiItem("yagi_long", YagiSize.LONG);

    public static final DeferredItem<BlockItem> LOG_PERIODIC_ITEM =
            ITEMS.registerSimpleBlockItem("log_periodic", LOG_PERIODIC, new Item.Properties());

    public static final DeferredItem<BlockItem> SECTOR_PANEL_ITEM =
            ITEMS.registerSimpleBlockItem("sector_panel", SECTOR_PANEL, new Item.Properties());

    public static final DeferredItem<BlockItem> STATION_ITEM =
            ITEMS.registerSimpleBlockItem("station", STATION, new Item.Properties());

    public static final DeferredItem<BlockItem> LANDLINE_ITEM =
            ITEMS.registerSimpleBlockItem("landline", LANDLINE, new Item.Properties());

    public static final DeferredItem<BlockItem> SHIELDED_LANDLINE_ITEM =
            ITEMS.registerSimpleBlockItem("shielded_landline", SHIELDED_LANDLINE, new Item.Properties());

    public static final DeferredItem<BlockItem> HARDLINE_LANDLINE_ITEM =
            ITEMS.registerSimpleBlockItem("hardline_landline", HARDLINE_LANDLINE, new Item.Properties());

    public static final DeferredBlock<dev.openchannel.draft.DraftingTableBlock> DRAFTING_TABLE =
            BLOCKS.registerBlock("drafting_table", dev.openchannel.draft.DraftingTableBlock::new,
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_GRAY)
                            .strength(2.0f)
                            .sound(SoundType.METAL)
                            .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)
                            .noOcclusion());

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.openchannel.draft.DraftingTableBlockEntity>>
            DRAFTING_TABLE_BLOCK_ENTITY = BLOCK_ENTITIES.register("drafting_table", () ->
                    BlockEntityType.Builder.of(dev.openchannel.draft.DraftingTableBlockEntity::new, DRAFTING_TABLE.get())
                            .build(null));

    public static final DeferredItem<BlockItem> DRAFTING_TABLE_ITEM =
            ITEMS.registerSimpleBlockItem("drafting_table", DRAFTING_TABLE, new Item.Properties());

    private ModBlocks() {}

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        ITEMS.register(modBus);
    }

    private static DeferredItem<StyledBlockItem> baseItem(String name, BaseStyle style) {
        return ITEMS.registerItem(name, properties -> new StyledBlockItem(ANTENNA_BASE.get(),
                state -> state.setValue(AntennaBaseBlock.STYLE, style), style == BaseStyle.CONCRETE, properties));
    }

    public static Item baseItem(BaseStyle style) {
        return switch (style) {
            case CONCRETE -> ANTENNA_BASE_ITEM.get();
            case ROUND -> ANTENNA_BASE_ROUND_ITEM.get();
            case CABINET -> ANTENNA_BASE_CABINET_ITEM.get();
        };
    }

    private static DeferredItem<StyledBlockItem> surgeItem(String name, SurgeStyle style) {
        return ITEMS.registerItem(name, properties -> new StyledBlockItem(SURGE_PROTECTOR.get(),
                state -> state.setValue(SurgeProtectionBlock.STYLE, style), style == SurgeStyle.POST, properties));
    }

    public static Item surgeItem(SurgeStyle style) {
        return switch (style) {
            case POST -> SURGE_PROTECTOR_ITEM.get();
            case CABINET -> SURGE_PROTECTOR_CABINET_ITEM.get();
            case GAP -> SURGE_PROTECTOR_GAP_ITEM.get();
        };
    }

    private static DeferredItem<StyledBlockItem> dipoleItem(String name, DipoleStyle style) {
        return ITEMS.registerItem(name, properties -> new StyledBlockItem(FM_DIPOLE.get(),
                state -> state.setValue(FmDipoleBlock.STYLE, style), style == DipoleStyle.CROSSED, properties));
    }

    public static Item dipoleItem(DipoleStyle style) {
        return style == DipoleStyle.RING ? FM_DIPOLE_RING_ITEM.get() : FM_DIPOLE_ITEM.get();
    }

    private static DeferredItem<StyledBlockItem> yagiItem(String name, YagiSize size) {
        return ITEMS.registerItem(name, properties -> new StyledBlockItem(YAGI.get(),
                state -> state.setValue(YagiBlock.SIZE, size), size == YagiSize.SHORT, properties));
    }

    public static Item yagiItem(YagiSize size) {
        return size == YagiSize.LONG ? YAGI_LONG_ITEM.get() : YAGI_ITEM.get();
    }

    private static DeferredItem<CollinearItem> collinearItem(String name, CollinearStyle style) {
        return ITEMS.registerItem(name, properties -> new CollinearItem(COLLINEAR.get(), style, properties));
    }

    public static Item collinearItem(CollinearStyle style) {
        return switch (style) {
            case TUBE -> COLLINEAR_ITEM.get();
            case DIPOLES -> COLLINEAR_DIPOLES_ITEM.get();
            case WHIP -> COLLINEAR_WHIP_ITEM.get();
        };
    }
}

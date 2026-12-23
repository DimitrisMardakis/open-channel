package dev.openchannel.registry;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.item.HandheldRadioItem;
import dev.openchannel.item.PatchCableItem;
import dev.openchannel.item.TestCableItem;
import dev.openchannel.rack.modules.LandlineRack;
import dev.openchannel.rack.modules.LinkTester;
import dev.openchannel.rack.modules.AntennaTunerModule;
import dev.openchannel.rack.modules.Combiner;
import dev.openchannel.rack.modules.Diplexer;
import dev.openchannel.rack.modules.Duplexer;
import dev.openchannel.rack.modules.Receiver;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.ModuleSize;
import dev.openchannel.rack.RackModuleItem;
import dev.openchannel.rack.modules.Transmitter;
import dev.openchannel.rack.modules.RobotVoice;
import dev.openchannel.rack.modules.Scrambler;
import dev.openchannel.rack.modules.Cipher;
import dev.openchannel.rack.modules.AudioRange;
import dev.openchannel.rack.modules.Rsa;
import dev.openchannel.rack.modules.Interceptor;
import dev.openchannel.rack.modules.FullBlockRack;
import dev.openchannel.signal.AntennaMatch;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.List;

public final class ModItems {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(OpenChannel.MOD_ID);

    public static final DeferredItem<HandheldRadioItem> HANDHELD_RADIO = ITEMS.registerItem("handheld_radio",
            HandheldRadioItem::new,
            new Item.Properties().stacksTo(1));

    public static final DeferredItem<TestCableItem> TEST_CABLE_THIN = ITEMS.registerItem("test_cable_thin",
            properties -> new TestCableItem(properties, LatticeCable.THIN));
    public static final DeferredItem<TestCableItem> TEST_CABLE_SHIELDED = ITEMS.registerItem("test_cable_shielded",
            properties -> new TestCableItem(properties, LatticeCable.SHIELDED));
    public static final DeferredItem<TestCableItem> TEST_CABLE_HARDLINE = ITEMS.registerItem("test_cable_hardline",
            properties -> new TestCableItem(properties, LatticeCable.HARDLINE));
    public static final DeferredItem<PatchCableItem> PATCH_CABLE = ITEMS.registerItem("patch_cable",
            PatchCableItem::new);
    public static final DeferredItem<dev.openchannel.item.RsaKeyCardItem> RSA_KEY_CARD =
            ITEMS.registerItem("rsa_key_card", dev.openchannel.item.RsaKeyCardItem::new,
                    new Item.Properties().stacksTo(1));

    public static final List<DeferredItem<RackModuleItem>> RACK_MODULES = new ArrayList<>();

    public static final DeferredItem<RackModuleItem> QUARTER_MODULE = module("quarter_module", ModuleSize.QUARTER);
    public static final DeferredItem<RackModuleItem> HALF_MODULE = module("half_module", ModuleSize.HALF);
    public static final DeferredItem<RackModuleItem> FULL_MODULE = module("full_module", ModuleSize.FULL);
    public static final DeferredItem<RackModuleItem> ROBOT_VOICE =
            module("robot_voice", ModuleSize.QUARTER, RobotVoice.behaviour());
    public static final DeferredItem<RackModuleItem> SCRAMBLER =
            module("scrambler", ModuleSize.QUARTER, Scrambler.behaviour());
    public static final DeferredItem<RackModuleItem> CIPHER =
            module("cipher", ModuleSize.HALF, Cipher.behaviour());
    public static final DeferredItem<RackModuleItem> RSA =
            module("rsa", ModuleSize.HALF, Rsa.behaviour());
    public static final DeferredItem<RackModuleItem> INTERCEPTOR =
            module("interceptor", ModuleSize.HALF, Interceptor.behaviour());
    public static final DeferredItem<RackModuleItem> COMPANDER =
            module("compander", ModuleSize.HALF, AudioRange.behaviour(0.10, 20.0));
    public static final DeferredItem<RackModuleItem> NOISE_BLANKER =
            module("noise_blanker", ModuleSize.HALF, AudioRange.behaviour(0.20, 30.0));
    public static final DeferredItem<RackModuleItem> DSP =
            module("dsp", ModuleSize.HALF, AudioRange.behaviour(0.50, 50.0));
    public static final DeferredItem<RackModuleItem> LANDLINE_RACK =
            module("landline_rack", ModuleSize.FULL, LandlineRack.behaviour());
    public static final DeferredItem<RackModuleItem> TRANSMITTER =
            module("transmitter", ModuleSize.HALF, Transmitter.behaviour());
    public static final DeferredItem<RackModuleItem> RECEIVER =
            module("receiver", ModuleSize.HALF, Receiver.behaviour());
    public static final DeferredItem<RackModuleItem> DIPLEXER =
            module("diplexer", ModuleSize.HALF, Diplexer.behaviour());
    public static final DeferredItem<RackModuleItem> DUPLEXER =
            module("duplexer", ModuleSize.FULL, Duplexer.behaviour());
    public static final DeferredItem<RackModuleItem> COMBINER =
            module("combiner", ModuleSize.FULL, Combiner.behaviour());
    public static final DeferredItem<RackModuleItem> WIDE_MATCH =
            module("wide_match", ModuleSize.HALF, AntennaTunerModule.matchBehaviour(AntennaMatch.WIDE, 8f));
    public static final DeferredItem<RackModuleItem> HIGH_Q_MATCH =
            module("high_q_match", ModuleSize.HALF, AntennaTunerModule.matchBehaviour(AntennaMatch.HIGH_Q, 4.6f));
    public static final DeferredItem<RackModuleItem> AUTO_TUNE_MOTOR =
            module("auto_tune_motor", ModuleSize.HALF, AntennaTunerModule.behaviour());
    public static final DeferredItem<RackModuleItem> FULL_BLOCK_RACK =
            module("full_block_rack", ModuleSize.HALF, FullBlockRack.behaviour());

    public static final DeferredItem<RackModuleItem> LINK_TESTER =
            module("link_tester", ModuleSize.HALF, LinkTester.behaviour());

    private static DeferredItem<RackModuleItem> module(String name, ModuleSize size) {
        return module(name, size, ModuleBehaviour.NONE);
    }

    private static DeferredItem<RackModuleItem> module(String name, ModuleSize size, ModuleBehaviour behaviour) {
        DeferredItem<RackModuleItem> item = ITEMS.registerItem(name,
                properties -> new RackModuleItem(properties, size, behaviour));
        RACK_MODULES.add(item);
        return item;
    }

    private ModItems() {}

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }
}

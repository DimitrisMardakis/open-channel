package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.Modulation;
import dev.openchannel.rack.BayState;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.ModuleChain;
import dev.openchannel.rack.ModuleConfig;
import dev.openchannel.rack.ModuleSize;
import dev.openchannel.rack.RackSignal;
import dev.openchannel.rack.RackBays;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RackModuleTests {
    private static final BlockPos RACK = new BlockPos(1, 2, 1);

    private static RackBlockEntity rack(GameTestHelper helper) {
        helper.setBlock(RACK, ModBlocks.EQUIPMENT_RACK.get());
        return (RackBlockEntity) helper.getBlockEntity(RACK);
    }

    private static ItemStack quarter() {
        return new ItemStack(ModItems.QUARTER_MODULE.get());
    }

    private static ItemStack half() {
        return new ItemStack(ModItems.HALF_MODULE.get());
    }

    private static ItemStack full() {
        return new ItemStack(ModItems.FULL_MODULE.get());
    }

    @GameTest(template = "empty")
    public static void aFullBlockRackSplitsOneSignalToFourSockets(GameTestHelper helper) {
        RackSignal input = RackSignal.of(Frequency.ofHundredths(100), Modulation.AM, 5.0);
        boolean[] emitted = new boolean[4];
        ModItems.FULL_BLOCK_RACK.get().behaviour().process(0, input, ModuleConfig.EMPTY,
                (port, signal) -> emitted[port] = signal == input);
        check(helper, ModItems.FULL_BLOCK_RACK.get().size() == ModuleSize.FULL,
                "the full-block rack takes the whole rack");
        check(helper, emitted[0] && emitted[1] && emitted[2] && emitted[3],
                "one input reaches all four sockets");
        helper.succeed();
    }

    private static void bays(GameTestHelper helper, BayState... expected) {
        BlockState state = helper.getBlockState(RACK);
        BayState[] actual = new BayState[RackBays.COUNT];
        for (int bay = 0; bay < RackBays.COUNT; bay++) actual[bay] = state.getValue(RackBlock.BAYS.get(bay));
        check(helper, Arrays.equals(actual, expected),
                "bays " + Arrays.toString(expected) + " but were " + Arrays.toString(actual));
    }

    @GameTest(template = "empty")
    public static void theClickedHeightPicksTheBayCountingFromTheTop(GameTestHelper helper) {
        check(helper, RackBays.atHeight(0.95) == 0, "the top of the rack is bay 0");
        check(helper, RackBays.atHeight(0.6) == 1, "just above the middle is bay 1");
        check(helper, RackBays.atHeight(0.4) == 2, "just below the middle is bay 2");
        check(helper, RackBays.atHeight(0.05) == 3, "the bottom of the rack is bay 3");
        check(helper, RackBays.atHeight(1.0) == 0 && RackBays.atHeight(0.0) == 3, "the edges stay in the rack");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aQuarterModuleFillsOnlyTheBayItWasPutIn(GameTestHelper helper) {
        RackBlockEntity rack = rack(helper);
        check(helper, rack.insert(0, quarter()), "a quarter goes into an empty bay");
        bays(helper, BayState.QUARTER, BayState.EMPTY, BayState.EMPTY, BayState.EMPTY);
        check(helper, !rack.insert(0, quarter()), "a filled bay takes nothing more");
        check(helper, rack.insert(3, quarter()), "another bay is still free");
        bays(helper, BayState.QUARTER, BayState.EMPTY, BayState.EMPTY, BayState.QUARTER);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aHalfModuleCoversTheBayBelowAndShiftsUpAtTheBottom(GameTestHelper helper) {
        RackBlockEntity rack = rack(helper);
        check(helper, rack.insert(3, half()), "a half clicked at the bottom bay goes in");
        bays(helper, BayState.EMPTY, BayState.EMPTY, BayState.HALF, BayState.COVERED);
        check(helper, !rack.insert(1, half()), "a half cannot overlap another module");
        check(helper, rack.insert(0, half()), "the top half of the rack is still free");
        bays(helper, BayState.HALF, BayState.COVERED, BayState.HALF, BayState.COVERED);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aFullModuleNeedsTheWholeRack(GameTestHelper helper) {
        RackBlockEntity rack = rack(helper);
        rack.insert(2, quarter());
        check(helper, !rack.insert(0, full()), "a full module is refused while any bay is used");
        rack.removeAt(2);
        check(helper, rack.insert(2, full()), "a full module fits an empty rack from any bay");
        bays(helper, BayState.FULL, BayState.COVERED, BayState.COVERED, BayState.COVERED);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void removingAtACoveredBayTakesOutTheWholeModule(GameTestHelper helper) {
        RackBlockEntity rack = rack(helper);
        rack.insert(1, half());
        rack.insert(3, quarter());
        ItemStack taken = rack.removeAt(2);
        check(helper, taken.is(ModItems.HALF_MODULE.get()), "the half covering bay 2 comes out");
        bays(helper, BayState.EMPTY, BayState.EMPTY, BayState.EMPTY, BayState.QUARTER);
        check(helper, rack.removeAt(0).isEmpty(), "an empty bay gives nothing back");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void breakingTheRackDropsItsModules(GameTestHelper helper) {
        RackBlockEntity rack = rack(helper);
        rack.insert(0, half());
        rack.insert(2, quarter());
        helper.setBlock(RACK, Blocks.AIR);
        helper.succeedWhen(() -> {
            long dropped = helper.getEntities(EntityType.ITEM).stream()
                    .map(ItemEntity::getItem)
                    .filter(stack -> stack.is(ModItems.HALF_MODULE.get()) || stack.is(ModItems.QUARTER_MODULE.get()))
                    .count();
            check(helper, dropped == 2, "both modules drop, saw " + dropped);
        });
    }

    private static final RackSignal SIGNAL = RackSignal.of(Frequency.ofHundredths(14600), Modulation.FM, 10.0);

    private static ModuleChain.Step step(ModuleBehaviour behaviour) {
        return new ModuleChain.Step(behaviour, new ModuleConfig(behaviour.defaults()));
    }

    @GameTest(template = "empty")
    public static void modulesWithoutFunctionsPassTheSignalOnUnchanged(GameTestHelper helper) {
        RackBlockEntity rack = rack(helper);
        rack.insert(0, half());
        rack.insert(2, quarter());
        ModuleChain chain = rack.chain();
        check(helper, chain.steps().size() == 2, "both installed modules are in the chain");
        check(helper, !chain.programmed(), "the test modules have no functions");
        check(helper, SIGNAL.equals(chain.run(SIGNAL)), "the signal comes out as it went in");
        short[] pcm = {1, -2, 3};
        check(helper, chain.runAudio(pcm, new ArrayList<>()) == pcm, "audio is left alone");
        check(helper, SIGNAL.equals(ModuleChain.EMPTY.run(SIGNAL)), "an empty rack passes the signal on");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void functionsRunInOrderAndCanBlockTheSignal(GameTestHelper helper) {
        ModuleBehaviour amp = ModuleBehaviour.builder().signal((in, config) -> in.plusDb(6)).build();
        ModuleBehaviour gate = ModuleBehaviour.builder()
                .signal((in, config) -> in.marginDb() > 12 ? in : null).build();
        RackSignal amped = new ModuleChain(List.of(step(amp), step(ModuleBehaviour.NONE), step(gate))).run(SIGNAL);
        check(helper, amped != null && amped.marginDb() == 16.0, "amplified then let through, got " + amped);
        check(helper, new ModuleChain(List.of(step(gate), step(amp))).run(SIGNAL) == null,
                "the gate blocks before the amplifier can help");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aModuleItemsOwnDataOverridesItsDefaults(GameTestHelper helper) {
        CompoundTag defaults = new CompoundTag();
        defaults.putDouble("gain", 3.0);
        defaults.putInt("taps", 4);
        ItemStack stack = quarter();
        CompoundTag own = new CompoundTag();
        own.putDouble("gain", 9.0);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(own));
        ModuleConfig config = ModuleConfig.of(stack, defaults);
        check(helper, config.getDouble("gain", 0) == 9.0, "the item's gain wins");
        check(helper, config.getInt("taps", 0) == 4, "unset values come from the defaults");
        check(helper, config.getDouble("missing", 1.5) == 1.5, "absent values fall back");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void audioFunctionsKeepTheirStateBetweenFrames(GameTestHelper helper) {
        ModuleBehaviour counter = ModuleBehaviour.builder().audio((pcm, config, state) -> {
            int frames = state.getInt("frames") + 1;
            state.putInt("frames", frames);
            for (int i = 0; i < pcm.length; i++) pcm[i] = (short) (pcm[i] * frames);
        }).build();
        ModuleChain chain = new ModuleChain(List.of(step(ModuleBehaviour.NONE), step(counter)));
        List<CompoundTag> states = new ArrayList<>();
        short[] input = {10, -10};
        short[] first = chain.runAudio(input, states);
        short[] second = chain.runAudio(input, states);
        check(helper, first[0] == 10 && second[0] == 20 && second[1] == -20, "the second frame sees the first's state");
        check(helper, input[0] == 10, "the caller's frame is not changed in place");
        helper.succeed();
    }
}

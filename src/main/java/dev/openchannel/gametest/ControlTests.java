package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.MainframeBlock;
import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.network.ControlPayload;
import dev.openchannel.rack.Control;
import dev.openchannel.rack.ControlAction;
import dev.openchannel.rack.Controls;
import dev.openchannel.rack.Display;
import dev.openchannel.rack.Cabling;
import dev.openchannel.rack.Gauge;
import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.ModuleConfig;
import dev.openchannel.rack.Port;
import dev.openchannel.rack.RackBays;
import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.RackModuleItem;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.modules.RobotVoice;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModItems;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ControlTests {
    private static final BlockPos RACK = new BlockPos(1, 2, 1);
    private static final int BAY = 2;
    private static final double SOCKET_HALF = 0.9;
    private static final int PITCH = 0;
    private static final int MIX = 1;

    private static RackBlockEntity robotRack(GameTestHelper helper, Direction facing) {
        BlockState state = ModBlocks.EQUIPMENT_RACK.get().defaultBlockState().setValue(RackBlock.FACING, facing);
        helper.setBlock(RACK, state);
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(RACK);
        check(helper, rack.insert(BAY, new ItemStack(ModItems.ROBOT_VOICE.get())), "the robot voice fits");
        return rack;
    }

    private static BlockHitResult hit(GameTestHelper helper, Direction facing, double u, double v) {
        BlockPos at = helper.absolutePos(RACK);
        return new BlockHitResult(RackFace.point(at, facing, u, RackBays.PIXELS * BAY + v, 0), facing, at, false);
    }

    private static Controls.Place placeAt(GameTestHelper helper, BlockHitResult hit) {
        return Controls.at(helper.getLevel(), hit.getBlockPos(), hit.getDirection(), hit.getLocation());
    }

    private static Controls.Place place(GameTestHelper helper, int control) {
        return new Controls.Place(helper.absolutePos(RACK), BAY, control);
    }

    private static Control control(int index) {
        return ModItems.ROBOT_VOICE.get().behaviour().controls().get(index);
    }

    @GameTest(template = "empty")
    public static void aClickOnAControlReachesItAndAClickNextToItDoesNot(GameTestHelper helper) {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            robotRack(helper, facing);
            for (int index : new int[]{PITCH, MIX}) {
                Control knob = control(index);
                Controls.Place found = placeAt(helper, hit(helper, facing, knob.u(), knob.v()));
                check(helper, place(helper, index).equals(found), knob.name() + " facing " + facing + ": " + found);
                double past = knob.u() + (index == PITCH ? -1 : 1) * (knob.kind().reach() + 0.1);
                check(helper, placeAt(helper, hit(helper, facing, past, knob.v())) == null, "nothing beside " + knob.name());
            }
            BlockHitResult onKnob = hit(helper, facing, control(PITCH).u(), control(PITCH).v());
            check(helper, Controls.at(helper.getLevel(), onKnob.getBlockPos(), facing.getOpposite(),
                    onKnob.getLocation()) == null, "the back of the rack has no controls");
            helper.setBlock(RACK, net.minecraft.world.level.block.Blocks.AIR);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void sneakClickingAControlLeavesTheModuleIn(GameTestHelper helper) {
        RackBlockEntity rack = robotRack(helper, Direction.NORTH);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setShiftKeyDown(true);
        Control knob = control(PITCH);
        InteractionResult onKnob = helper.getBlockState(RACK).useWithoutItem(helper.getLevel(), player,
                hit(helper, Direction.NORTH, knob.u(), knob.v()));
        check(helper, onKnob.consumesAction(), "the control takes the click");
        check(helper, rack.moduleAt(BAY).is(ModItems.ROBOT_VOICE.get()), "and the module stays");
        helper.getBlockState(RACK).useWithoutItem(helper.getLevel(), player, hit(helper, Direction.NORTH, 8, 3.7));
        check(helper, rack.moduleAt(BAY).isEmpty(), "the bare panel still takes it out");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void nothingOverlapsOnTheFrontOfAnyModule(GameTestHelper helper) {
        for (var item : ModItems.RACK_MODULES) {
            RackModuleItem module = item.get();
            ModuleBehaviour behaviour = module.behaviour();
            float tall = RackBays.PIXELS * module.size().bays();
            List<Control> controls = behaviour.controls();
            for (int i = 0; i < controls.size(); i++) {
                Control one = controls.get(i);
                float half = one.kind().half(), wide = half + one.kind().stretch();
                String name = item.getId() + " " + one.name();
                check(helper, one.u() - wide >= Port.FACE_LEFT && one.u() + wide <= Port.FACE_RIGHT
                        && one.v() - half >= 0 && one.v() + half <= tall, name + " fits on the panel");
                for (int j = i + 1; j < controls.size(); j++) {
                    Control other = controls.get(j);
                    check(helper, Math.max(one.distanceTo(other.u(), other.v()), other.distanceTo(one.u(), one.v()))
                                    >= half + other.kind().half(),
                            name + " is clear of " + other.name());
                }
            }
            for (Lamp lamp : behaviour.lamps()) {
                clear(helper, item.getId() + " lamp " + lamp.name(), behaviour, tall, lamp.u(), lamp.v(), Lamp.HALF, Lamp.HALF);
            }
            for (Display display : behaviour.displays()) {
                clear(helper, item.getId() + " display", behaviour, tall, display.u(), display.v(),
                        display.size().width() / 2, display.size().height() / 2);
            }
            for (Gauge gauge : behaviour.gauges()) {
                clear(helper, item.getId() + " gauge " + gauge.name(), behaviour, tall, gauge.u(), gauge.v(),
                        Gauge.WIDTH / 2, Gauge.HEIGHT / 2);
            }
            shownApart(helper, item.getId().toString(), behaviour);
        }
        helper.succeed();
    }

    private record Shown(String name, float u, float v, float halfWidth, float halfHeight) {}

    private static void shownApart(GameTestHelper helper, String module, ModuleBehaviour behaviour) {
        List<Shown> all = new ArrayList<>();
        for (Lamp lamp : behaviour.lamps()) all.add(new Shown("lamp " + lamp.name(), lamp.u(), lamp.v(), Lamp.HALF, Lamp.HALF));
        for (Gauge gauge : behaviour.gauges()) {
            all.add(new Shown("gauge " + gauge.name(), gauge.u(), gauge.v(), Gauge.WIDTH / 2, Gauge.HEIGHT / 2));
        }
        for (Display display : behaviour.displays()) {
            all.add(new Shown("display", display.u(), display.v(), display.size().width() / 2, display.size().height() / 2));
        }
        for (int i = 0; i < all.size(); i++) {
            for (Shown other : all.subList(i + 1, all.size())) {
                Shown one = all.get(i);
                check(helper, Math.abs(one.u() - other.u()) >= one.halfWidth() + other.halfWidth()
                                || Math.abs(one.v() - other.v()) >= one.halfHeight() + other.halfHeight(),
                        module + " " + one.name() + " is clear of " + other.name());
            }
        }
    }

    @GameTest(template = "empty")
    public static void everySocketIsReachedFromBehindAndNowhereElse(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(RACK);
        for (var item : ModItems.RACK_MODULES) {
            RackModuleItem module = item.get();
            float tall = RackBays.PIXELS * module.size().bays();
            List<Port> ports = module.behaviour().ports();
            for (Port port : ports) {
                String name = item.getId() + " socket " + port.name();
                check(helper, port.u() - SOCKET_HALF >= Port.FACE_LEFT && port.u() + SOCKET_HALF <= Port.FACE_RIGHT
                        && port.v() - SOCKET_HALF >= 0 && port.v() + SOCKET_HALF <= tall, name + " fits on the module");
                for (Port other : ports) {
                    check(helper, other == port || port.distanceTo(other.u(), other.v()) >= 2 * Port.REACH,
                            name + " is clear of " + other.name());
                }
            }
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                helper.setBlock(RACK, ModBlocks.EQUIPMENT_RACK.get().defaultBlockState().setValue(RackBlock.FACING, facing));
                RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(RACK);
                check(helper, rack.insert(0, new ItemStack(module)), item.getId() + " fits");
                for (int i = 0; i < ports.size(); i++) {
                    for (Direction side : Direction.Plane.HORIZONTAL) {
                        Cabling.Plug found = Cabling.plugAt(helper.getLevel(), at, side,
                                RackFace.portPoint(at, side, 0, ports.get(i), 0));
                        Cabling.Plug wanted = side == facing.getOpposite()
                                ? new Cabling.ModulePort(new ModuleNode.Id(at, 0), i) : null;
                        check(helper, java.util.Objects.equals(wanted, found), item.getId() + " " + ports.get(i).name()
                                + " facing " + facing + " from " + side + ": " + found);
                    }
                }
                helper.setBlock(RACK, net.minecraft.world.level.block.Blocks.AIR);
            }
        }
        helper.succeed();
    }

    private static void clear(GameTestHelper helper, String name, ModuleBehaviour behaviour, float tall, float u, float v,
                              float halfWidth, float halfHeight) {
        check(helper, u - halfWidth >= Port.FACE_LEFT && u + halfWidth <= Port.FACE_RIGHT && v - halfHeight >= 0
                && v + halfHeight <= tall, name + " fits on the panel");
        for (Control control : behaviour.controls()) {
            double away = Math.hypot(Math.max(0, Math.abs(control.u() - u) - halfWidth - control.kind().stretch()),
                    Math.max(0, Math.abs(control.v() - v) - halfHeight));
            check(helper, away >= control.kind().half(), name + " is clear of " + control.name() + ": " + away);
        }
    }

    @GameTest(template = "empty")
    public static void aKnobTurnsInStepsAndStopsAtBothEnds(GameTestHelper helper) {
        ItemStack stack = new ItemStack(ModItems.ROBOT_VOICE.get());
        Control pitch = control(PITCH);
        double start = Controls.valueOf(stack, pitch);
        check(helper, start == pitch.start(), "it starts where the module starts: " + start);
        check(helper, Controls.change(stack, pitch, 3) && Controls.valueOf(stack, pitch) == start + 3 * pitch.step(),
                "three steps up: " + Controls.valueOf(stack, pitch));
        check(helper, Controls.change(stack, pitch, -3) && Controls.valueOf(stack, pitch) == start, "and back down");
        check(helper, Controls.change(stack, pitch, Integer.MAX_VALUE) && Controls.valueOf(stack, pitch) == pitch.max(),
                "it stops at the top: " + Controls.valueOf(stack, pitch));
        check(helper, !Controls.change(stack, pitch, 1), "and doesn't move past it");
        check(helper, Controls.change(stack, pitch, Integer.MIN_VALUE) && Controls.valueOf(stack, pitch) == pitch.min(),
                "it stops at the bottom: " + Controls.valueOf(stack, pitch));
        check(helper, Controls.valueOf(stack, control(MIX)) == control(MIX).start(), "the other knob never moved");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aSwitchFlipsAndAButtonOnlyRunsItsAction(GameTestHelper helper) {
        ItemStack stack = new ItemStack(ModItems.ROBOT_VOICE.get());
        ModuleBehaviour panel = ModuleBehaviour.builder()
                .toggle("lock", "Lock", 5, 5, true)
                .button("Check", 9, 5, press -> press.bay() == BAY)
                .build();
        Control lock = panel.controls().getFirst(), check = panel.controls().getLast();
        check(helper, panel.defaults().getBoolean("lock") && Controls.isOn(stack, lock), "it starts on");
        check(helper, Controls.change(stack, lock, 1) && !Controls.isOn(stack, lock), "one press turns it off");
        check(helper, Controls.change(stack, lock, -1) && Controls.isOn(stack, lock), "the next one on again");
        ItemStack before = stack.copy();
        check(helper, !Controls.change(stack, check, 1) && ItemStack.isSameItemSameComponents(before, stack),
                "a button keeps no value");
        RackBlockEntity rack = robotRack(helper, Direction.NORTH);
        check(helper, check.action().press(new ControlAction.Press(rack, BAY, null)), "it runs its action");
        check(helper, RackBays.COUNT * Controls.MOST <= 256, "every press fits in a block event");
        check(helper, rack.triggerEvent(1, RackBays.COUNT * Controls.MOST - 1) && !rack.triggerEvent(2, 0),
                "the rack passes a press on to the players near it");
        check(helper, panel.controlAt(5, 5) == lock && panel.controlAt(9, 5) == check && panel.controlAt(7, 5) == null,
                "each is found where it sits");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aTurnedKnobReachesTheSoundAndStaysWithTheModule(GameTestHelper helper) {
        BlockPos mainframe = new BlockPos(1, 2, 2);
        helper.setBlock(mainframe, ModBlocks.MAINFRAME.get());
        RackBlockEntity rack = robotRack(helper, Direction.NORTH);
        check(helper, Controls.use(helper.getLevel(), place(helper, PITCH), 4, null), "the knob turns");
        double turned = control(PITCH).start() + 4 * control(PITCH).step();
        UUID site = MainframeBlock.siteIdAt(helper.getLevel().dimension(), helper.absolutePos(mainframe));
        RackModuleStore store = RackModuleStore.of(helper.getLevel());
        check(helper, store.modulesAt(helper.absolutePos(RACK)).stream().anyMatch(installed ->
                Controls.valueOf(installed.stack(), control(PITCH)) == turned), "the site knows about it");
        check(helper, store.circuits().get(site) != null, "the rack is on the site");
        CompoundTag saved = rack.saveWithoutMetadata(helper.getLevel().registryAccess());
        RackBlockEntity loaded = new RackBlockEntity(rack.getBlockPos(), rack.getBlockState());
        loaded.loadWithComponents(saved, helper.getLevel().registryAccess());
        check(helper, Controls.valueOf(loaded.moduleAt(BAY), control(PITCH)) == turned, "it survives a save and load");
        ItemStack taken = rack.removeAt(BAY);
        double heard = ModuleConfig.of(taken, ModItems.ROBOT_VOICE.get().behaviour().defaults())
                .getDouble(RobotVoice.HZ, 0);
        check(helper, heard == turned, "and the sound uses it, also after taking the module out: " + heard);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aMadeUpControlPacketChangesNothing(GameTestHelper helper) {
        RackBlockEntity rack = robotRack(helper, Direction.NORTH);
        BlockPos at = helper.absolutePos(RACK);
        ItemStack before = rack.moduleAt(BAY).copy();
        List<Controls.Place> wrong = List.of(new Controls.Place(at, -1, 0), new Controls.Place(at, 99, 0),
                new Controls.Place(at, 0, 0), new Controls.Place(at, BAY, -1), new Controls.Place(at, BAY, 99),
                new Controls.Place(at.above(), BAY, 0));
        for (Controls.Place place : wrong) {
            check(helper, !Controls.use(helper.getLevel(), place, 1, null), "nothing to turn at " + place);
        }
        check(helper, !Controls.use(helper.getLevel(), place(helper, PITCH), 0, null), "no steps is no turn");
        check(helper, ItemStack.isSameItemSameComponents(before, rack.moduleAt(BAY)), "the module is untouched");
        var buffer = Unpooled.buffer();
        ControlPayload sent = new ControlPayload(place(helper, MIX), -7);
        ControlPayload.STREAM_CODEC.encode(buffer, sent);
        check(helper, sent.equals(ControlPayload.STREAM_CODEC.decode(buffer)), "turning back survives the trip");
        helper.succeed();
    }
}

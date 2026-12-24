package dev.openchannel.gametest;

import com.mojang.authlib.GameProfile;
import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaBaseBlockEntity;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.network.LabelPayload;
import dev.openchannel.network.ReadoutPayload;
import dev.openchannel.rack.Cabling;
import dev.openchannel.rack.Control;
import dev.openchannel.rack.Controls;
import dev.openchannel.rack.Display;
import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.Surplus;
import dev.openchannel.rack.modules.LandlineRack;
import dev.openchannel.rack.modules.ModuleRadio;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.Frequency;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.Feeder;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LandlinePanelTests {
    private static final BlockPos FOOT = new BlockPos(0, 1, 0);
    private static final BlockPos CABLE = new BlockPos(1, 1, 0);
    private static final BlockPos CABINET = new BlockPos(2, 1, 0);
    private static final BlockPos RACK = new BlockPos(2, 2, 0);
    private static final BlockPos LINE = new BlockPos(1, 2, 0);
    private static final BlockPos STATION = new BlockPos(3, 1, 0);
    private static final Frequency FM = Frequency.ofHundredths(9835);
    private static final int MAST = 4;

    private LandlinePanelTests() {}

    private static void site(GameTestHelper helper) {
        helper.setBlock(FOOT, ModBlocks.ANTENNA_BASE.get());
        for (int i = 1; i <= MAST; i++) {
            helper.setBlock(FOOT.above(i), ModBlocks.TEST_LATTICE.get().defaultBlockState()
                    .setValue(TestLatticeBlock.CABLE, LatticeCable.HARDLINE));
        }
        helper.setBlock(CABLE, ModBlocks.SHIELDED_LANDLINE.get());
        Checks.mainframe(helper, CABINET);
        helper.setBlock(RACK, ModBlocks.EQUIPMENT_RACK.get());
        Checks.landlineRack(helper, LINE);
    }

    private static RackBlockEntity rack(GameTestHelper helper) {
        return (RackBlockEntity) helper.getBlockEntity(LINE);
    }

    private static Controls.Place place(GameTestHelper helper, String name) {
        List<Control> controls = LandlineRack.behaviour().controls();
        for (int i = 0; i < controls.size(); i++) {
            if (controls.get(i).name().equals(name)) return new Controls.Place(helper.absolutePos(LINE), 0, i);
        }
        throw new IllegalArgumentException(name);
    }

    private static boolean use(GameTestHelper helper, String name, Player player) {
        return Controls.use(helper.getLevel(), place(helper, name), 1, player);
    }

    private static boolean write(GameTestHelper helper, String text, Player player) {
        return Controls.write(helper.getLevel(), place(helper, "Name"), text, player);
    }

    private static Player player(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setUUID(UUID.randomUUID());
        return player;
    }

    private static boolean lit(RackBlockEntity rack, String name) {
        Lamp lamp = LandlineRack.behaviour().lamps().stream().filter(one -> one.name().equals(name)).findFirst().orElseThrow();
        return lamp.lit(rack.moduleAt(0), rack.statusOf(0));
    }

    private static String name(GameTestHelper helper) {
        AntennaStore.Snapshot tower = AntennaStore.of(helper.getLevel()).snapshotOf(helper.absolutePos(FOOT));
        return tower == null ? null : tower.name();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void theDisplayAndTheLampsFollowTheTower(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            RackBlockEntity rack = rack(helper);
            rack.refreshPanels();
            List<Component> first = rack.readoutOf(0);
            check(helper, Lamp.working(rack.statusOf(0)) && !lit(rack, "Fault") && !lit(rack, "Send")
                    && !lit(rack, "Receive") && !lit(rack, "Ping"), "connected with no radio, nothing is lit");
            check(helper, first.size() == 4 && first.getFirst().getString().isEmpty()
                    && first.get(1).equals(Component.translatable("screen.openchannel.landline_rack_tower", Integer.toString(MAST),
                    Component.translatable(Feeder.HARDLINE.translationKey()))), "the first page has the tower: " + first);
            check(helper, use(helper, "Page", null) && !rack.readoutOf(0).equals(first), "PAGE turns it");
            check(helper, use(helper, "Page", null) && rack.readoutOf(0).equals(first), "and back to the first");

            check(helper, ((RackBlockEntity) helper.getBlockEntity(RACK)).insert(0,
                    new ItemStack(ModItems.TRANSMITTER.get())), "a transmitter fits");
            ModuleRadio.stateOf((RackBlockEntity) helper.getBlockEntity(RACK), 0).setFrequency(FM);
            Checks.feedLandlineRack(helper, RACK, LINE);
            rack.refreshPanels();
            check(helper, lit(rack, "Send") && !lit(rack, "Receive"), "a transmitter lights SEND");
            check(helper, lit(rack, "Fault") && rack.readoutOf(0).get(1).getString().equals(
                    Component.translatable("dipole.openchannel.missing").getString()),
                    "FM without a dipole is a fault, and the display says so: " + rack.readoutOf(0));

            helper.setBlock(CABLE, Blocks.AIR);
            helper.runAfterDelay(5, () -> {
                rack.refreshPanels();
                check(helper, lit(rack, "Fault") && !lit(rack, "Send") && rack.readoutOf(0).size() == 2,
                        "with no antenna only the reason is left: " + rack.readoutOf(0));
                helper.succeed();
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aNameTypedOnTheLabelGoesToTheTower(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            Player owner = player(helper), stranger = player(helper);
            RackBlockEntity rack = rack(helper);
            check(helper, write(helper, "  Hill\u00a7ctop\n ", owner) && "Hillctop".equals(name(helper)),
                    "it is saved without codes and line breaks: " + name(helper));
            check(helper, rack.readoutOf(0).getFirst().getString().equals("Hillctop"), "and shown at once");
            check(helper, write(helper, "x".repeat(60), owner) && name(helper).length() == LandlineRack.NAME_LIMIT,
                    "a long one is cut");
            check(helper, write(helper, "Hilltop", stranger), "while it is open anybody can write");
            check(helper, use(helper, "Lock", owner) && LandlineRack.locked(rack.moduleAt(0)), "the owner locks it");
            check(helper, !write(helper, "Mine", stranger) && "Hilltop".equals(name(helper)), "now a stranger can't");
            check(helper, write(helper, "Ridge", owner) && "Ridge".equals(name(helper)), "but the owner can");
            check(helper, !Controls.write(helper.getLevel(), place(helper, "Page"), "x", owner), "a button takes no text");
            check(helper, !use(helper, "Name", owner), "and the label is not a button");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void aLabelWithNoAntennaTakesNoName(GameTestHelper helper) {
        RackBlockEntity rack = Checks.landlineRack(helper, LINE);
        check(helper, LandlineRack.bound(rack.moduleAt(0)) == null, "no antenna");
        check(helper, !write(helper, "Hilltop", player(helper)), "so there is nothing to name");
        Control label = LandlineRack.behaviour().controls().getFirst();
        check(helper, label.kind() == Control.Kind.LABEL, "the label comes first");
        for (float u : new float[]{label.u() - 5.9f, label.u(), label.u() + 5.9f}) {
            check(helper, LandlineRack.behaviour().controlAt(u, label.v()) == label, "it can be clicked from end to end: " + u);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void thePanelHasPaperAndTheSurplusSizes(GameTestHelper helper) {
        var panel = LandlineRack.behaviour();
        check(helper, panel.displays().size() == 1 && panel.displays().getFirst().size() == Display.Size.PAPER,
                "the tower is on paper, not on a screen");
        check(helper, panel.lamps().stream().allMatch(lamp -> lamp.size() == Surplus.SIZE), "small lamps");
        for (Control control : panel.controls()) {
            boolean label = control.kind() == Control.Kind.LABEL;
            check(helper, control.size() == (label ? 1f : Surplus.SIZE), control.name() + " has the right size: " + control.size());
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void onlyTheOwnerLocksItAndAnswerStartsOff(GameTestHelper helper) {
        RackBlockEntity rack = Checks.landlineRack(helper, LINE);
        Player owner = player(helper), stranger = player(helper);
        check(helper, !LandlineRack.answers(rack.moduleAt(0)), "ANSWER starts off");
        check(helper, use(helper, "Answer", stranger) && LandlineRack.answers(rack.moduleAt(0)), "anybody can flip it while it is open");
        check(helper, use(helper, "Lock", owner) && owner.getUUID().equals(LandlineRack.owner(rack.moduleAt(0))),
                "who locks one that has no owner owns it");
        check(helper, !use(helper, "Lock", stranger) && LandlineRack.locked(rack.moduleAt(0)), "a stranger can't unlock it");
        check(helper, !use(helper, "Answer", stranger) && LandlineRack.answers(rack.moduleAt(0)), "nor flip ANSWER");
        check(helper, use(helper, "Answer", owner) && !LandlineRack.answers(rack.moduleAt(0)), "the owner can");
        check(helper, use(helper, "Page", stranger), "PAGE is for everybody");
        check(helper, !use(helper, "Lock", null), "and nobody flips nothing");
        ItemStack taken = rack.removeAt(0);
        LandlineRack.placedBy(taken, stranger.getUUID());
        check(helper, owner.getUUID().equals(LandlineRack.owner(taken)), "a locked one keeps its owner when it moves");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aNameTagSharesALandlineRack(GameTestHelper helper) {
        RackBlockEntity rack = Checks.landlineRack(helper, LINE);
        Player owner = player(helper), stranger = player(helper);
        GameProfile friend = new GameProfile(UUID.randomUUID(), "Radio_Friend");
        check(helper, said(shared(helper, owner, friend), "nobodys"), "one without an owner can't be shared");
        LandlineRack.placedBy(rack.moduleAt(0), owner.getUUID());
        check(helper, said(shared(helper, stranger, friend), "not_yours"), "a stranger can't share it");
        check(helper, said(shared(helper, owner, null), "nobody"), "nor can it go to somebody who isn't there");
        check(helper, said(shared(helper, owner, new GameProfile(owner.getUUID(), "Me")), "yourself"), "or to its owner");
        check(helper, LandlineRack.trusted(rack.moduleAt(0)).isEmpty(), "none of that shared it");
        check(helper, said(shared(helper, owner, friend), "shared")
                && LandlineRack.belongsTo(rack.moduleAt(0), friend.getId()), "the owner shares it");
        check(helper, said(shared(helper, friend.getId(), friend), "not_yours"), "the friend can't pass it on");
        check(helper, use(helper, "Lock", owner) && LandlineRack.mayChange(rack.moduleAt(0), friend.getId())
                && !LandlineRack.mayChange(rack.moduleAt(0), stranger.getUUID()), "and may change it while it is locked");
        check(helper, said(shared(helper, owner, null), "stopped")
                && !LandlineRack.belongsTo(rack.moduleAt(0), friend.getId()), "it can be taken back while they are away");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aNameTagOnTheFrontIsKeptAndNeedsAName(GameTestHelper helper) {
        RackBlockEntity rack = Checks.landlineRack(helper, LINE);
        Player owner = player(helper);
        LandlineRack.placedBy(rack.moduleAt(0), owner.getUUID());
        BlockPos at = helper.absolutePos(LINE);
        Direction front = helper.getBlockState(LINE).getValue(RackBlock.FACING);
        ItemStack tag = new ItemStack(net.minecraft.world.item.Items.NAME_TAG);
        for (String name : new String[]{null, "Nobody_Here"}) {
            if (name != null) tag.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal(name));
            owner.setItemInHand(InteractionHand.MAIN_HAND, tag);
            for (Direction side : List.of(front, front.getOpposite())) {
                var done = helper.getBlockState(LINE).useItemOn(tag, helper.getLevel(), owner, InteractionHand.MAIN_HAND,
                        new BlockHitResult(RackFace.point(at, side, 1.2, 9, 0), side, at, false));
                check(helper, done.consumesAction() == (side == front), "only the front takes a name tag: " + done);
            }
        }
        check(helper, tag.getCount() == 1 && LandlineRack.trusted(rack.moduleAt(0)).isEmpty(), "the tag stays, nobody was added");
        helper.succeed();
    }

    private static Component shared(GameTestHelper helper, Player by, GameProfile online) {
        return shared(helper, by.getUUID(), online);
    }

    private static Component shared(GameTestHelper helper, UUID by, GameProfile online) {
        return LandlineRack.share(helper.getLevel(), helper.absolutePos(LINE), 0, by, "radio_friend", online);
    }

    private static boolean said(Component message, String key) {
        return message.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text
                && text.getKey().equals("message.openchannel.share_" + key);
    }

    @GameTest(template = "empty")
    public static void whoPutsItInOwnsItAndABareClickOpensNothing(GameTestHelper helper) {
        helper.setBlock(LINE, ModBlocks.EQUIPMENT_RACK.get().defaultBlockState().setValue(RackBlock.FACING, Direction.NORTH));
        BlockPos at = helper.absolutePos(LINE);
        BlockHitResult bare = new BlockHitResult(RackFace.point(at, Direction.NORTH, 1.2, 9, 0), Direction.NORTH, at, false);
        for (Player player : List.of(player(helper), player(helper))) {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.LANDLINE_RACK.get()));
            helper.getBlockState(LINE).useItemOn(player.getMainHandItem(), helper.getLevel(), player, InteractionHand.MAIN_HAND, bare);
            RackBlockEntity rack = rack(helper);
            check(helper, player.getUUID().equals(LandlineRack.owner(rack.moduleAt(0))), "who puts it in owns it");
            check(helper, Controls.at(helper.getLevel(), at, Direction.NORTH, bare.getLocation()) == null, "this is bare panel");
            check(helper, helper.getBlockState(LINE).useWithoutItem(helper.getLevel(), player, bare) == InteractionResult.PASS,
                    "a click on it opens nothing");
            player.setShiftKeyDown(true);
            helper.getBlockState(LINE).useWithoutItem(helper.getLevel(), player, bare);
            check(helper, rack.moduleAt(0).isEmpty(), "and sneaking takes it out");
        }
        helper.succeed();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void theTestSocketTakesNoRadioCable(GameTestHelper helper) {
        site(helper);
        helper.setBlock(STATION, ModBlocks.STATION.get());
        helper.runAfterDelay(10, () -> {
            check(helper, ((RackBlockEntity) helper.getBlockEntity(RACK)).insert(0,
                    new ItemStack(ModItems.TRANSMITTER.get())), "a transmitter fits");
            Cabling.ModulePort test = Checks.port(helper, LINE, 0, "Test");
            for (Cabling.Plug other : List.of(Checks.port(helper, RACK, 0, "RF"), Checks.port(helper, RACK, 0, "Audio"),
                    new Cabling.Station(helper.absolutePos(STATION)))) {
                Cabling.Result one = Cabling.connect(helper.getLevel(), test, other);
                Cabling.Result two = Cabling.connect(helper.getLevel(), other, test);
                check(helper, one == Cabling.Result.TEST_SOCKET && two == one, other + ": " + one + ", " + two);
            }
            check(helper, Cabling.layCoax(helper.getLevel(), test, new Cabling.Base(helper.absolutePos(FOOT)), Feeder.THIN, 64)
                    == Cabling.Result.COAX_SIDES, "and no coax");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void checkMeasuresTheTowerAgain(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            AntennaStore store = AntennaStore.of(helper.getLevel());
            BlockPos foot = helper.absolutePos(FOOT);
            store.measure(foot, 77, Feeder.THIN, ((AntennaBaseBlockEntity) helper.getBlockEntity(FOOT)).cabled());
            check(helper, store.snapshotOf(foot).mastBlocks() == 77, "a wrong height");
            helper.setBlock(FOOT.above(MAST), Blocks.AIR);
            check(helper, use(helper, "Check", player(helper)), "CHECK is for everybody");
            check(helper, store.snapshotOf(foot).mastBlocks() == MAST - 1, "is put right: " + store.snapshotOf(foot).mastBlocks());
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void theDisplayReachesThePlayersAndIsNeverSaved(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            var registries = helper.getLevel().registryAccess();
            RackBlockEntity rack = rack(helper);
            write(helper, "Hilltop", player(helper));
            RackBlockEntity seen = new RackBlockEntity(rack.getBlockPos(), rack.getBlockState());
            seen.loadCustomOnly(rack.getUpdateTag(registries), registries);
            check(helper, seen.readoutOf(0).equals(rack.readoutOf(0)) && seen.readoutOf(0).size() == 4,
                    "a player who arrives later reads the same: " + seen.readoutOf(0));
            check(helper, !rack.saveWithoutMetadata(registries).contains("readouts"), "but it is not saved");

            ReadoutPayload sent = new ReadoutPayload(rack.getBlockPos(), 0, rack.readoutOf(0));
            RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries);
            ReadoutPayload.STREAM_CODEC.encode(buffer, sent);
            check(helper, ReadoutPayload.STREAM_CODEC.decode(buffer).equals(sent), "an update survives the trip");
            LabelPayload typed = new LabelPayload(place(helper, "Name"), "Hilltop");
            var name = Unpooled.buffer();
            LabelPayload.STREAM_CODEC.encode(name, typed);
            check(helper, LabelPayload.STREAM_CODEC.decode(name).equals(typed), "and so does a name");
            seen.showReadout(99, sent.lines());
            seen.showReadout(-1, sent.lines());
            helper.setBlock(CABINET, Blocks.AIR);
            helper.runAfterDelay(5, () -> {
                rack.refreshPanels();
                check(helper, rack.statusOf(0) == 0 && rack.readoutOf(0).isEmpty(), "without power it is dark");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty")
    public static void aTowerThatHadBlockedFrequenciesCarriesThemAgain(GameTestHelper helper) {
        AntennaStore store = new AntennaStore();
        store.remember(new BlockPos(100, 70, 100), "Ridge", null, 24, Feeder.NONE, null, false);
        CompoundTag saved = store.save(new CompoundTag(), null);
        CompoundTag tower = saved.getList("antennas", Tag.TAG_COMPOUND).getCompound(0);
        Frequency airband = Frequency.ofHundredths(12150);
        tower.putIntArray("blocked", new int[]{airband.hundredths()});
        tower.putBoolean("everything", false);
        AntennaStore back = AntennaStore.load(saved, null);
        check(helper, back.antennas(helper.getLevel()).getFirst().passes(airband), "the old list is gone");
        check(helper, !back.save(new CompoundTag(), null).toString().contains("blocked"), "also from the save");
        helper.succeed();
    }
}

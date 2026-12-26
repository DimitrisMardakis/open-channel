package dev.openchannel.item;

import dev.openchannel.block.CableAnchorBlock;
import dev.openchannel.block.RackBlock;
import dev.openchannel.rack.Cabling;
import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.circuit.Wire;
import dev.openchannel.rack.modules.LandlineRack;
import dev.openchannel.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public class PatchCableItem extends Item {
    private static final String TAG_PLUG = "plug";
    private static final String TAG_OVER = "over";

    public PatchCableItem(Properties properties) {
        super(properties);
    }

    @Nullable
    public static Cabling.Plug pending(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return null;
        var tag = data.copyTag();
        return tag.contains(TAG_PLUG) ? Cabling.read(tag.getCompound(TAG_PLUG)) : null;
    }

    private static void setPending(ItemStack stack, @Nullable Cabling.Plug plug) {
        if (plug == null) {
            stack.remove(DataComponents.CUSTOM_DATA);
            return;
        }
        var tag = new CompoundTag();
        tag.put(TAG_PLUG, Cabling.write(plug));
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    @Nullable
    private static Cabling.Plug firstEnd(ServerLevel level, ItemStack stack) {
        Cabling.Plug first = pending(stack);
        if (first == null || Cabling.exists(level, first)) return first;
        setPending(stack, null);
        return null;
    }

    public static List<BlockPos> over(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return List.of();
        return Arrays.stream(data.copyTag().getLongArray(TAG_OVER)).mapToObj(BlockPos::of).toList();
    }

    private static void setOver(ItemStack stack, List<BlockPos> over) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack,
                tag -> tag.putLongArray(TAG_OVER, over.stream().map(BlockPos::asLong).toList()));
    }

    public static ItemStack of(Wire wire) {
        if (wire.isCoax()) return TestCableItem.of(wire.coax()).copyWithCount(LandlineRack.coaxCables(wire));
        return wire.isLandline() ? ItemStack.EMPTY : new ItemStack(ModItems.PATCH_CABLE.get());
    }

    private static boolean isAnchor(Level level, BlockPos at) {
        return level.getBlockState(at).getBlock() instanceof CableAnchorBlock;
    }

    private InteractionResult useOnAnchor(Level level, BlockPos anchor, @Nullable Player player, ItemStack held) {
        if (!(level instanceof ServerLevel server) || player == null) return InteractionResult.SUCCESS;
        if (firstEnd(server, held) == null) {
            tell(player, Component.translatable("message.openchannel.cable_anchor_first"));
            return InteractionResult.CONSUME;
        }
        if (player.isShiftKeyDown()) {
            setPending(held, null);
            tell(player, Component.translatable("message.openchannel.cable_same_plug"));
            return InteractionResult.CONSUME;
        }
        List<BlockPos> over = new ArrayList<>(over(held));
        boolean off = over.remove(anchor);
        if (!off) over.add(anchor.immutable());
        setOver(held, over);
        level.playSound(null, anchor, off ? SoundEvents.CHAIN_BREAK : SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS,
                0.6f, 1.5f);
        tell(player, Component.translatable(off ? "message.openchannel.cable_off_anchor"
                : "message.openchannel.cable_over_anchor", over.size()));
        return InteractionResult.CONSUME;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (isAnchor(context.getLevel(), context.getClickedPos())) {
            return useOnAnchor(context.getLevel(), context.getClickedPos(), context.getPlayer(), context.getItemInHand());
        }
        Cabling.Plug target = Cabling.plugAt(context.getLevel(), context.getClickedPos(), context.getClickedFace(),
                context.getClickLocation());
        Player player = context.getPlayer();
        if (target == null) {
            if (player != null && !context.getLevel().isClientSide && context.getLevel()
                    .getBlockState(context.getClickedPos()).getBlock() instanceof dev.openchannel.station.StationBlock) {
                tell(player, Component.translatable("message.openchannel.cable_port_behind_station"));
            } else if (player != null && !context.getLevel().isClientSide
                    && context.getLevel().getBlockState(context.getClickedPos()).getBlock() instanceof RackBlock) {
                Direction sockets = RackFace.socketSide(context.getLevel().getBlockState(context.getClickedPos())
                        .getValue(RackBlock.FACING));
                tell(player, Component.translatable(context.getClickedFace() == sockets
                        ? "message.openchannel.cable_no_port" : "message.openchannel.cable_port_behind"));
            }
            return InteractionResult.PASS;
        }
        if (!(context.getLevel() instanceof ServerLevel level) || player == null) return InteractionResult.SUCCESS;
        ItemStack held = context.getItemInHand();
        if (player.isShiftKeyDown()) {
            ItemStack back = unplug(level, target);
            int removed = back.getCount();
            if (removed > 0 && !player.getAbilities().instabuild) {
                player.getInventory().add(back);
                if (!back.isEmpty()) player.drop(back, false);
            }
            tell(player, Component.translatable(removed > 0 ? "message.openchannel.cable_unplugged"
                    : "message.openchannel.cable_nothing_plugged", removed));
            if (removed > 0) {
                level.playSound(null, context.getClickedPos(), SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 0.6f, 1.6f);
            }
            setPending(held, null);
            return InteractionResult.CONSUME;
        }
        Cabling.Plug first = firstEnd(level, held);
        if (first == null) {
            setPending(held, target);
            tell(player, Component.translatable("message.openchannel.cable_started", Cabling.describe(level, target)));
            return InteractionResult.CONSUME;
        }
        List<BlockPos> over = over(held).stream().filter(at -> isAnchor(level, at)).toList();
        boolean free = player.getAbilities().instabuild;
        int cables = free ? Integer.MAX_VALUE : carried(player, held);
        Cabling.Result result = connect(level, first, over, target, cables);
        if (result == Cabling.Result.DONE) {
            setPending(held, null);
            if (!free) use(player, held, cost(first, over, target));
            level.playSound(null, context.getClickedPos(), SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.6f, 1.4f);
            tell(player, Component.translatable("message.openchannel.cable_connected", Cabling.describe(level, first),
                    Cabling.describe(level, target)));
            return InteractionResult.CONSUME;
        }
        if (result == Cabling.Result.COAX_NOT_ENOUGH) {
            tell(player, Component.translatable("message.openchannel.cable_coax_not_enough", cost(first, over, target),
                    cables));
            return InteractionResult.CONSUME;
        }
        if (result == Cabling.Result.SAME_PLUG) setPending(held, null);
        tell(player, Component.translatable("message.openchannel.cable_" + result.name().toLowerCase(Locale.ROOT),
                mostBlocks()));
        return InteractionResult.CONSUME;
    }

    private int carried(Player player, ItemStack held) {
        int count = held.getCount();
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack != held && stack.is(this)) count += stack.getCount();
        }
        return count;
    }

    private void use(Player player, ItemStack held, int cables) {
        int left = cables - Math.min(cables, held.getCount());
        held.shrink(cables - left);
        for (int slot = 0; slot < player.getInventory().getContainerSize() && left > 0; slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack == held || !stack.is(this)) continue;
            int taken = Math.min(left, stack.getCount());
            stack.shrink(taken);
            left -= taken;
        }
    }

    protected Cabling.Result connect(ServerLevel level, Cabling.Plug first, List<BlockPos> over, Cabling.Plug second,
                                     int cables) {
        return Cabling.connect(level, first, over, second);
    }

    protected int cost(Cabling.Plug first, List<BlockPos> over, Cabling.Plug second) {
        return 1;
    }

    protected ItemStack unplug(ServerLevel level, Cabling.Plug plug) {
        return new ItemStack(this, Cabling.unplug(level, plug));
    }

    protected int mostBlocks() {
        return dev.openchannel.config.OpenChannelConfig.patchCableBlocks();
    }

    protected List<String> hints() {
        return List.of("cable_ports", "cable_ends", "cable_anchors", "cable_unplug");
    }

    private static void tell(Player player, Component message) {
        player.displayClientMessage(message, true);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        for (String key : pending(stack) == null ? hints() : List.of("cable_pending", "cable_anchors")) {
            lines.add(Component.translatable("tooltip.openchannel." + key).withStyle(net.minecraft.ChatFormatting.GRAY));
        }
    }
}

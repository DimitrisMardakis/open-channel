package dev.openchannel.item;

import dev.openchannel.rack.Cabling;
import net.minecraft.core.component.DataComponents;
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
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

public class PatchCableItem extends Item {
    private static final String TAG_PLUG = "plug";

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
        var tag = new net.minecraft.nbt.CompoundTag();
        tag.put(TAG_PLUG, Cabling.write(plug));
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Cabling.Plug target = Cabling.plugAt(context.getLevel(), context.getClickedPos(), context.getClickedFace(),
                context.getClickLocation());
        Player player = context.getPlayer();
        if (target == null) {
            if (player != null && !context.getLevel().isClientSide
                    && context.getLevel().getBlockEntity(context.getClickedPos())
                    instanceof dev.openchannel.block.RackBlockEntity) {
                tell(player, Component.translatable("message.openchannel.cable_no_port"));
            }
            return InteractionResult.PASS;
        }
        if (!(context.getLevel() instanceof ServerLevel level) || player == null) return InteractionResult.SUCCESS;
        ItemStack held = context.getItemInHand();
        if (player.isShiftKeyDown()) {
            int removed = Cabling.unplug(level, target);
            if (removed > 0 && !player.getAbilities().instabuild) {
                ItemStack back = new ItemStack(this, removed);
                if (!player.getInventory().add(back)) player.drop(back, false);
            }
            tell(player, Component.translatable(removed > 0 ? "message.openchannel.cable_unplugged"
                    : "message.openchannel.cable_nothing_plugged", removed));
            if (removed > 0) {
                level.playSound(null, context.getClickedPos(), SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 0.6f, 1.6f);
            }
            setPending(held, null);
            return InteractionResult.CONSUME;
        }
        Cabling.Plug first = pending(held);
        if (first == null) {
            setPending(held, target);
            tell(player, Component.translatable("message.openchannel.cable_started", Cabling.describe(level, target)));
            return InteractionResult.CONSUME;
        }
        Cabling.Result result = Cabling.connect(level, first, target);
        if (result == Cabling.Result.DONE) {
            setPending(held, null);
            if (!player.getAbilities().instabuild) held.shrink(1);
            level.playSound(null, context.getClickedPos(), SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.6f, 1.4f);
            tell(player, Component.translatable("message.openchannel.cable_connected", Cabling.describe(level, first),
                    Cabling.describe(level, target)));
            return InteractionResult.CONSUME;
        }
        if (result == Cabling.Result.SAME_PLUG) setPending(held, null);
        tell(player, Component.translatable("message.openchannel.cable_" + result.name().toLowerCase(Locale.ROOT)));
        return InteractionResult.CONSUME;
    }

    private static void tell(Player player, Component message) {
        player.displayClientMessage(message, true);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        Cabling.Plug plug = pending(stack);
        lines.add(Component.translatable(plug == null ? "tooltip.openchannel.cable_hint"
                : "tooltip.openchannel.cable_pending").withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}

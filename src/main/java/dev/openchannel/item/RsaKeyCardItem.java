package dev.openchannel.item;

import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.RackBays;
import dev.openchannel.rack.modules.Rsa;
import dev.openchannel.registry.ModDataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.UUID;

public final class RsaKeyCardItem extends Item {
    public RsaKeyCardItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (!(context.getLevel().getBlockEntity(context.getClickedPos()) instanceof RackBlockEntity rack)) {
            return InteractionResult.PASS;
        }
        BlockPos at = context.getClickedPos();
        int bay = RackBays.atHeight(context.getClickLocation().y - at.getY());
        int start = rack.moduleCovering(bay);
        if (start < 0 || !Rsa.isRsa(rack.moduleAt(start))) return InteractionResult.PASS;
        if (!context.getLevel().isClientSide) Rsa.pair(rack, start, context.getItemInHand());
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }

    public static boolean hasKey(ItemStack stack) {
        return stack.has(ModDataComponents.RSA_KEY.get());
    }

    public static UUID keyOf(ItemStack stack) {
        return stack.get(ModDataComponents.RSA_KEY.get());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        UUID key = keyOf(stack);
        tooltip.add(Component.translatable(key == null
                ? "tooltip.openchannel.rsa_key_none" : "tooltip.openchannel.rsa_key",
                key == null ? "" : key.toString().replace("-", "").substring(0, 8).toUpperCase(java.util.Locale.ROOT))
                .withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}

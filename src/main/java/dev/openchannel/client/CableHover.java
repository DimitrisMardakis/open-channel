package dev.openchannel.client;

import dev.openchannel.item.PatchCableItem;
import dev.openchannel.rack.Cabling;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

public final class CableHover {
    @Nullable
    private static Cabling.Plug shown;

    private CableHover() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> tick());
    }

    private static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        Player player = minecraft.player;
        Cabling.Plug looking = null;
        if (player != null && minecraft.level != null && holdingCable(player)
                && minecraft.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            looking = Cabling.plugAt(minecraft.level, hit.getBlockPos(), hit.getDirection(), hit.getLocation());
        }
        if (Objects.equals(looking, shown)) return;
        shown = looking;
        if (looking != null && player != null) {
            player.displayClientMessage(Component.translatable("message.openchannel.cable_hover",
                    Cabling.describe(minecraft.level, looking)), true);
        }
    }

    private static boolean holdingCable(Player player) {
        return player.getMainHandItem().getItem() instanceof PatchCableItem
                || player.getOffhandItem().getItem() instanceof PatchCableItem;
    }
}

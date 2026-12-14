package com.betterwhips.client.mixin;

import com.betterwhips.relay.RelayItem;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import net.minecraft.client.gui.Gui;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Gui.class)
public abstract class RelayHotbarMixin {
    @WrapOperation(method="renderHotbar",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/player/Player;getOffhandItem()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack relay$display(Player player,Operation<ItemStack> original){
        return RelayItem.held(player)?ItemStack.EMPTY:original.call(player);
    }
}

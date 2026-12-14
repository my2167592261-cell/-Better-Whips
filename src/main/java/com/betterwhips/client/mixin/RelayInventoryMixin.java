package com.betterwhips.client.mixin;

import com.betterwhips.relay.RelayItem;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Inventory.class)
public abstract class RelayInventoryMixin {
    @WrapOperation(method="tick",at=@At(value="INVOKE",target="Lnet/minecraft/world/item/ItemStack;onInventoryTick(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;II)V",remap=false))
    private void relay$tick(ItemStack stack,Level level,Player owner,int slot,int selected,Operation<Void> original){
        if(stack==owner.getOffhandItem()&&RelayItem.held(owner))return;
        original.call(stack,level,owner,slot,selected);
    }
}

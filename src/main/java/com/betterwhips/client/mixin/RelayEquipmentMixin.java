package com.betterwhips.client.mixin;

import com.betterwhips.relay.*;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class RelayEquipmentMixin {

    @WrapOperation(method="collectEquipmentChanges",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/LivingEntity;getItemBySlot(Lnet/minecraft/world/entity/EquipmentSlot;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack relay$equipment(LivingEntity e,EquipmentSlot slot,Operation<ItemStack> original){
        if(slot==EquipmentSlot.OFFHAND&&RelayItem.held(e))return ItemStack.EMPTY;
        return original.call(e,slot);
    }
    @Inject(method="push(Lnet/minecraft/world/entity/Entity;)V",at=@At("HEAD"),cancellable=true)
    private void relay$phase(Entity other,CallbackInfo ci){
        if(RelayDomain.separated((LivingEntity)(Object)this,other))ci.cancel();
    }
}

package com.betterwhips.client.mixin;

import com.betterwhips.relay.RelayItem;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(InventoryScreen.class)
abstract class RelayPortraitMixin {
    @WrapMethod(method="renderEntityInInventoryFollowsMouse(Lnet/minecraft/client/gui/GuiGraphics;IIIFFLnet/minecraft/world/entity/LivingEntity;)V")
    private static void relay$portrait(GuiGraphics graphics,int x,int y,int size,float mx,float my,LivingEntity entity,Operation<Void> original){
        boolean clip=RelayItem.held(entity)&&size==30;
        if(clip)graphics.enableScissor(x-25,y-68,x+24,y+1);
        try{original.call(graphics,x,y,size,mx,my,entity);}
        finally{if(clip)graphics.disableScissor();}
    }
}

package com.betterwhips.client.mixin;

import com.betterwhips.client.RelayClient;
import com.betterwhips.registry.ModEffects;
import com.betterwhips.relay.RelayItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.EffectRenderingInventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EffectRenderingInventoryScreen.class)
abstract class RelayEffectLabelMixin {
    @Inject(method="getEffectName",at=@At("HEAD"),cancellable=true,require=1)
    private void relay$name(MobEffectInstance instance,CallbackInfoReturnable<Component> ci){
        if(instance.getEffect()==ModEffects.TRIBUTE.get()&&RelayClient.stolen!=null){
            var p=Minecraft.getInstance().player;
            boolean active=RelayItem.held(p)&&!p.isSpectator();
            ci.setReturnValue(Component.translatable(active?"relay.better_whips.tribute":"relay.better_whips.suspended",RelayClient.stolen));
        }
    }
}

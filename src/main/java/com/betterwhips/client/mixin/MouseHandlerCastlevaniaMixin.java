package com.betterwhips.client.mixin;

import com.betterwhips.client.CastlevaniaWhipClient;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerCastlevaniaMixin {
    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;

    @Inject(method="turnPlayer",at=@At("HEAD"),cancellable=true,require=1)
    private void betterWhips$freeWhipMouse(CallbackInfo ci){
        if(CastlevaniaWhipClient.consumeMouse(accumulatedDX,accumulatedDY)){
            accumulatedDX=0;accumulatedDY=0;ci.cancel();
        }
    }
}

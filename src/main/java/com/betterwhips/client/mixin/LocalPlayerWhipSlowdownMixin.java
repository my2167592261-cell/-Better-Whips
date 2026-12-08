package com.betterwhips.client.mixin;

import com.betterwhips.client.WhipInput;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerWhipSlowdownMixin {
    @Redirect(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;isUsingItem()Z", ordinal = 0),
            slice = @Slice(from = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/player/Input;tick(ZF)V")), require = 1)
    private boolean betterWhips$nativeSlowdown(LocalPlayer player) {
        return player.isUsingItem() || WhipInput.shouldSlowForWhip(player);
    }

    @Redirect(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;isUsingItem()Z", ordinal = 1),
            slice = @Slice(from = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/player/Input;tick(ZF)V")), require = 0)
    private boolean betterWhips$nativeSprintKey(LocalPlayer player) {
        return player.isUsingItem() || WhipInput.shouldSlowForWhip(player);
    }

    @Redirect(method = "canStartSprinting", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;isUsingItem()Z"), require = 0)
    private boolean betterWhips$nativeSprintStart(LocalPlayer player) {
        return player.isUsingItem() || WhipInput.shouldSlowForWhip(player);
    }
}

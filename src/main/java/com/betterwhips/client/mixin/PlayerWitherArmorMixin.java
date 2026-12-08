package com.betterwhips.client.mixin;

import com.betterwhips.item.WitherWhipProtection;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayDeque;
import java.util.Deque;

@Mixin(Player.class)
public abstract class PlayerWitherArmorMixin implements WitherWhipProtection.DamageScope {
    @Unique private final Deque<WitherWhipProtection.DamageFrame> betterWhips$damageFrames = new ArrayDeque<>();

    @Inject(method = "actuallyHurt", at = @At("HEAD"), require = 1)
    private void betterWhips$beginDamage(DamageSource source, float amount, CallbackInfo ci) {
        Player self = (Player)(Object)this;
        betterWhips$damageFrames.push(new WitherWhipProtection.DamageFrame(source,
                WitherWhipProtection.applies(self, source) ? amount : 0.0F));
    }

    @Inject(method = "actuallyHurt", at = @At("RETURN"), require = 1)
    private void betterWhips$endDamage(DamageSource source, float amount, CallbackInfo ci) {
        if (!betterWhips$damageFrames.isEmpty()) betterWhips$damageFrames.pop();
    }

    @Override
    public float betterWhips$capWitherDamage(DamageSource source, float amount) {
        WitherWhipProtection.DamageFrame frame = betterWhips$damageFrames.peek();
        return frame != null && frame.source() == source
                ? WitherWhipProtection.cap(frame.raw(), amount) : amount;
    }

}

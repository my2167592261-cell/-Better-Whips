package com.betterwhips.client.mixin;

import com.betterwhips.item.WitherWhipProtection;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityWitherArmorMixin {
    // Vanilla armor, Resistance and protection enchantments have already been applied.
    // Absorption hearts have not yet been consumed.
    @Inject(method = "getDamageAfterMagicAbsorb", at = @At("RETURN"), cancellable = true, require = 1)
    private void betterWhips$applyWitherArmor(DamageSource source, float amount, CallbackInfoReturnable<Float> cir) {
        if ((Object)this instanceof WitherWhipProtection.DamageScope scope) {
            float normal = cir.getReturnValueF();
            float capped = scope.betterWhips$capWitherDamage(source, normal);
            if (capped < normal) cir.setReturnValue(capped);
        }
    }
}

package com.betterwhips.client.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Saves and restores the vanilla lastHurt threshold for scoped Terraria hits. */
@Mixin(LivingEntity.class)
public interface LivingEntityHurtStateAccessor {
    @Accessor("lastHurt")
    float betterWhips$getLastHurt();

    @Accessor("lastHurt")
    void betterWhips$setLastHurt(float value);
}

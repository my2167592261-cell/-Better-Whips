package com.betterwhips.summon;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** Register once during common setup. Implement only the capabilities supplied by the other mod. */
public interface SummonAdapter {
    default SummonIdentity identifyDamage(DamageSource source) { return null; }
    default SummonIdentity identifyEntity(Entity entity) { return null; }
    default Entity parent(Entity entity) { return null; }
    default boolean commandCandidate(Entity entity) { return false; }
    default boolean command(ServerPlayer owner, Entity summon, LivingEntity target) { return false; }
}

package com.betterwhips.terraria;

import net.minecraftforge.entity.PartEntity;
import com.betterwhips.item.WhipEntityTargeting;
import net.minecraft.world.entity.Entity;
import com.betterwhips.client.mixin.LivingEntityHurtStateAccessor;
import com.betterwhips.registry.ModDamageTypes;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

public final class TerrariaWhipDamage {
    public static final float DARK_HARVEST_PENETRATION_LOSS = 0.10F;
    public static final float POSSESSION_PENETRATION_LOSS = 0.05F;
    private TerrariaWhipDamage() {}

    public static float penetrationLoss(TerrariaWhipMotion.Kind kind) {
        return TerrariaWhipDefinition.get(kind).penetrationLoss();
    }

    public static float penetrationMultiplier(TerrariaWhipMotion.Kind kind, int successfulHits) {
        return Math.max(0.0F, 1.0F - penetrationLoss(kind) * Math.max(0, successfulHits));
    }

    public static boolean hurtWithoutNewImmunity(Entity target, DamageSource source, float amount) {
        LivingEntity victim = WhipEntityTargeting.livingParent(target);
        if (amount <= 0.0F || !target.isAlive()) return false;
        if (victim == null) return WhipEntityTargeting.hurtContact(target, source, amount);
        int previousFrames = victim.invulnerableTime;
        LivingEntityHurtStateAccessor state = (LivingEntityHurtStateAccessor) victim;
        float previousLastHurt = state.betterWhips$getLastHurt();
        try {

            victim.invulnerableTime = 0;
            return WhipEntityTargeting.hurtContact(target, source, amount);
        } finally {
            victim.invulnerableTime = previousFrames;
            state.betterWhips$setLastHurt(previousLastHurt);
        }
    }

    public static boolean hurtSummonIgnoringIFrames(LivingEntity victim, DamageSource source, float amount) {
        if (!source.is(ModDamageTypes.TERRARIA_SUMMON_MARK)) {
            throw new IllegalArgumentException("Expected Better Whips Terraria summon damage source");
        }
        if (amount <= 0.0F || !victim.isAlive()) return false;

        Entity target = victim;
        if (WhipEntityTargeting.partsOnly(victim)) {
            target = null;
            Entity origin = source.getDirectEntity() != null ? source.getDirectEntity() : source.getEntity();
            double nearest = Double.POSITIVE_INFINITY;
            for (PartEntity<?> part : victim.getParts()) {
                if (part == null || !part.isAlive() || !part.isPickable()) continue;
                double distance = part.getBoundingBox().getCenter().distanceToSqr(origin == null ? victim.position() : origin.position());
                if (distance < nearest) { nearest = distance; target = part; }
            }
            if (target == null) return false;
        }
        int previousFrames = victim.invulnerableTime;
        LivingEntityHurtStateAccessor state = (LivingEntityHurtStateAccessor) victim;
        float previousLastHurt = state.betterWhips$getLastHurt();
        try {

            if (!source.is(DamageTypeTags.BYPASSES_COOLDOWN)) {
                victim.invulnerableTime = 0;
            }
            return WhipEntityTargeting.hurtContact(target, source, amount);
        } finally {
            victim.invulnerableTime = previousFrames;
            state.betterWhips$setLastHurt(previousLastHurt);
        }
    }
}

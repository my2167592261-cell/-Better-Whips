package com.betterwhips.terraria;

import com.betterwhips.item.WhipEntityTargeting;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;

public final class TerrariaWhipTargeting {
    public static final TagKey<EntityType<?>> WALL_PHASING_TARGETS = TagKey.create(
            Registries.ENTITY_TYPE, new ResourceLocation("better_whips", "wall_phasing_targets"));

    private TerrariaWhipTargeting() {}

    public static boolean canAttackThroughBlocks(Entity target) {
        if (target == null) return false;

        Entity creature = WhipEntityTargeting.logicalParent(target);
        return creature instanceof LivingEntity
                && (creature.noPhysics || creature.getType().is(WALL_PHASING_TARGETS));
    }
}

package com.betterwhips.terraria;

import com.betterwhips.registry.ModEffects;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/** A normal synced effect: native HUD countdown and automatic attribute cleanup. */
public final class HarvestTimeEffect extends MobEffect {
    public static final int DURATION_TICKS = 3 * 20;
    public static final double ATTACK_SPEED_BONUS = 0.35D;

    public HarvestTimeEffect() {
        super(MobEffectCategory.BENEFICIAL, 0x713C9D);
        addAttributeModifier(Attributes.ATTACK_SPEED, "f02d430e-6826-42c1-a157-7c20ceffbe29",
                ATTACK_SPEED_BONUS, AttributeModifier.Operation.MULTIPLY_TOTAL);
    }

    public static void refresh(LivingEntity player) {
        // Same effect/amplifier refreshes the timer; it never stacks modifiers.
        player.addEffect(new MobEffectInstance(ModEffects.HARVEST_TIME.get(),
                DURATION_TICKS, 0, false, false, true));
    }
}

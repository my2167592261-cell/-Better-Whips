package com.betterwhips.item;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;

/** Multiplicative mitigation: halve the damage remaining after other mitigation. */
public final class WitherWhipProtection {
    private WitherWhipProtection() {}

    public static boolean applies(Player player, DamageSource source) {
        return !player.level().isClientSide && WitherWhipItem.armorActive(player)
                && (source.is(DamageTypeTags.IS_PROJECTILE) || source.getDirectEntity() instanceof Projectile);
    }

    public static float cap(float original, float afterOtherMitigation) {
        if (!(original > 0.0F) || !Float.isFinite(original)) return afterOtherMitigation;
        return afterOtherMitigation * 0.5F;
    }

    public record DamageFrame(DamageSource source, float raw) {}

    public interface DamageScope {
        float betterWhips$capWitherDamage(DamageSource source, float amount);
    }
}

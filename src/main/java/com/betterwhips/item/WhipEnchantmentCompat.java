package com.betterwhips.item;

import com.betterwhips.config.WhipDamageConfig;
import com.betterwhips.castlevania.CastlevaniaWhipItem;
import com.betterwhips.castlevania.CastlevaniaWhipKind;
import com.betterwhips.terraria.TerrariaWhipItem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;

public final class WhipEnchantmentCompat {
    private WhipEnchantmentCompat() {}

    public static boolean enchantmentsEnabled(ItemStack weapon) {
        return WhipDamageConfig.whipsEnchantable() && weapon.getItem() instanceof WhipItem
                && !(weapon.getItem() instanceof TerrariaWhipItem);
    }

    public static float physicalDamage(Player owner, ItemStack weapon, float damage) {
        if (damage <= 0.0F || weapon.isEmpty() || weapon.getItem() instanceof TerrariaWhipItem) return damage;
        return (float) WhipHandUtil.externalCombatAttribute(owner, weapon, Attributes.ATTACK_DAMAGE, damage, 1.0D);
    }

    public static float modifyDamage(ServerLevel level, ItemStack weapon, LivingEntity target,
                              DamageSource source, float damage) {
        if (source.getEntity() instanceof Player player && !(weapon.getItem() instanceof SeaRippleWhipItem)) {
            damage = physicalDamage(player, weapon, damage);
        }
        return damage + (enchantmentsEnabled(weapon) ? EnchantmentHelper.getDamageBonus(weapon, target.getMobType()) : 0.0F);
    }

    public static float modifyKnockback(ServerLevel level, ItemStack weapon, LivingEntity target,
                                 DamageSource source, float knockback) {
        if (source.getEntity() instanceof Player player) {
            knockback = (float) WhipHandUtil.externalCombatAttribute(player, weapon, Attributes.ATTACK_KNOCKBACK, knockback, 0.0D);
        }
        return knockback + (enchantmentsEnabled(weapon) ? weapon.getEnchantmentLevel(Enchantments.KNOCKBACK) : 0);
    }

    public static void doPostAttackEffectsWithItemSource(ServerLevel level, LivingEntity target,
                                                   DamageSource source, ItemStack weapon) {
        Entity attacker = source.getEntity();
        if (attacker instanceof LivingEntity living) {
            EnchantmentHelper.doPostHurtEffects(target, living);
            int fireAspect = 0;
            if (enchantmentsEnabled(weapon)) {
                EnchantmentHelper.getEnchantments(weapon).forEach((enchantment, enchantmentLevel) ->
                        enchantment.doPostAttack(living, target, enchantmentLevel));
                fireAspect = weapon.getEnchantmentLevel(Enchantments.FIRE_ASPECT);
            }
            if (weapon.getItem() instanceof CastlevaniaWhipItem item && item.kind() == CastlevaniaWhipKind.FLAME) {
                fireAspect = Math.max(2, fireAspect);
            }
            if (fireAspect > 0 && target.isAlive()) target.setSecondsOnFire(fireAspect * 4);
        }
    }
}

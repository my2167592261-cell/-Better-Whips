package com.betterwhips.item;

import com.betterwhips.summon.SummonFramework;
import com.betterwhips.terraria.TerrariaWhipItem;
import net.minecraft.stats.Stats;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.living.LootingLevelEvent;

public final class WhipAttackCompat {
    private WhipAttackCompat() {}
    private record HitContext(Player owner, Entity target, ItemStack weapon) {}
    private static final ThreadLocal<HitContext> ACTIVE = new ThreadLocal<>();
    private static final ThreadLocal<AttackEntityEvent> CUSTOM_EVENT = new ThreadLocal<>();

    public static boolean isWhipAttackEvent(AttackEntityEvent event) {
        return CUSTOM_EVENT.get() == event;
    }

    public static ItemStack activeWeapon(Player player) {
        HitContext context = ACTIVE.get();
        return context != null && context.owner() == player ? context.weapon() : ItemStack.EMPTY;
    }

    public static void onLooting(LootingLevelEvent event) {
        HitContext context = ACTIVE.get();
        if (context == null || event.getDamageSource() == null
                || event.getDamageSource().getEntity() != context.owner()
                || WhipEntityTargeting.livingParent(context.target()) != event.getEntity()) return;
        int looting = WhipEnchantmentCompat.enchantmentsEnabled(context.weapon())
                ? context.weapon().getEnchantmentLevel(Enchantments.MOB_LOOTING) : 0;
        event.setLootingLevel(looting);
    }

    private static void restoreContext(HitContext context) {
        if (context == null) ACTIVE.remove();
        else ACTIVE.set(context);
    }

    @FunctionalInterface
    public interface DamageAttempt {
        boolean hurt(float damage);
    }

    public static boolean canAttack(Player owner, Entity target, ItemStack weapon) {
        if (owner.level().isClientSide || weapon.isEmpty() || !(weapon.getItem() instanceof WhipItem)
                || !WhipEntityTargeting.canContact(owner, target) || SummonFramework.isFriendly(owner, target)) return false;
        target = WhipEntityTargeting.attackTarget(target);
        AttackEntityEvent event = new AttackEntityEvent(owner, target);
        AttackEntityEvent previousEvent = CUSTOM_EVENT.get();
        HitContext previousContext = ACTIVE.get();
        CUSTOM_EVENT.set(event);
        ACTIVE.set(new HitContext(owner, target, weapon));
        try {
            return !MinecraftForge.EVENT_BUS.post(event) && !weapon.getItem().onLeftClickEntity(weapon, owner, target);
        } finally {
            if (previousEvent == null) CUSTOM_EVENT.remove();
            else CUSTOM_EVENT.set(previousEvent);
            restoreContext(previousContext);
        }
    }

    public static boolean hurt(Player owner, Entity target, ItemStack weapon, DamageSource source, float damage) {
        return hurt(owner, target, weapon, damage, amount -> WhipEntityTargeting.hurtContact(target, source, amount));
    }

    public static boolean hurt(Player owner, Entity target, ItemStack weapon, float damage, DamageAttempt attempt) {
        return Float.isFinite(damage) && damage > 0.0F && canAttack(owner, target, weapon)
                && hurtAccepted(owner, target, weapon, damage, attempt);
    }

    public static boolean hurtAccepted(Player owner, Entity target, ItemStack weapon, float damage, DamageAttempt attempt) {
        if (!Float.isFinite(damage) || damage <= 0.0F || !WhipEntityTargeting.canContact(owner, target)
                || SummonFramework.isFriendly(owner, target)) return false;
        LivingEntity victim = WhipEntityTargeting.livingParent(target);
        target = WhipEntityTargeting.attackTarget(target);
        HitContext previousContext = ACTIVE.get();
        ACTIVE.set(new HitContext(owner, target, weapon));
        try {
            if (!(weapon.getItem() instanceof TerrariaWhipItem)) {
                var critical = ForgeHooks.getCriticalHit(owner, target, false, 1.0F);
                if (critical != null) damage *= critical.getDamageModifier();
            }
            if (!Float.isFinite(damage) || damage <= 0.0F) return false;
            float healthBefore = victim == null ? 0.0F : victim.getHealth();
            if (victim == null) {
                if (target instanceof net.minecraft.world.entity.decoration.HangingEntity hanging) {
                    if (!owner.level().mayInteract(owner, hanging.getPos())) return false;
                } else if (target.skipAttackInteraction(owner)) return false;
            }
            if (!attempt.hurt(damage)) return false;
            if (victim != null) {
                float lost = Math.max(0.0F, healthBefore - victim.getHealth());
                owner.setLastHurtMob(victim);
                weapon.getItem().hurtEnemy(weapon, victim, owner);
                if (lost > 0.0F) owner.awardStat(Stats.DAMAGE_DEALT, Math.round(lost * 10.0F));
            }
            return true;
        } finally {
            restoreContext(previousContext);
        }
    }
}

package com.betterwhips.item;

import com.betterwhips.summon.SummonFramework;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.PartEntity;

import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.UUID;

public final class WhipEntityTargeting {
    public static final double CROSSHAIR_ALL_TARGETS_ANGLE_DEGREES = 15.0D;
    private static final double CROSSHAIR_ALL_TARGETS_COS = Math.cos(Math.toRadians(CROSSHAIR_ALL_TARGETS_ANGLE_DEGREES));

    private WhipEntityTargeting() {}

    public static boolean partsOnly(Entity entity) {
        return !entity.isPickable() && hasAttackableParts(entity);
    }

    public static Entity attackTarget(Entity hit) {
        if (!(hit instanceof PartEntity<?> part)) return hit;
        Entity root = logicalParent(hit);
        if (!(root instanceof LivingEntity) || !root.isMultipartEntity() || !root.isPickable()
                || !root.isAttackable() || fixture(root) || !part.is(root)) return hit;
        PartEntity<?>[] parts = root.getParts();
        if (parts != null) {
            for (PartEntity<?> registered : parts) if (part == registered) return root;
        }
        return hit;
    }

    public static boolean hurtContact(Entity hit, DamageSource source, float amount) {
        Entity receiver = attackTarget(hit);
        if (receiver != hit && (!hit.isAlive() || hit.isRemoved() || !hit.isPickable()
                || hit.isInvulnerableTo(source) || receiver.isRemoved() || !receiver.isAlive()
                || receiver.isSpectator() || receiver.level() != hit.level())) return false;
        return receiver.hurt(source, amount);
    }

    public static boolean aimedAtMultipartBox(Player owner, Entity target, Vec3 aim) {
        if (!logicalParent(target).isMultipartEntity() || !target.isPickable()) return false;
        Vec3 eye = owner.getEyePosition();
        AABB box = target.getBoundingBox();
        if (box.contains(eye)) return true;
        double reach = eye.distanceTo(box.getCenter()) + box.getSize() * 2 + 1;
        return box.clip(eye, eye.add(aim.normalize().scale(reach))).isPresent();
    }

    public static boolean fixture(Entity entity) {
        return entity instanceof HangingEntity || entity instanceof ArmorStand || entity instanceof Interaction
                || entity instanceof Boat || entity instanceof AbstractMinecart;
    }

    private static boolean direct(Player owner, Entity target) {
        if (owner == null || owner.isPassengerOfSameVehicle(target) || !target.isPickable()) return false;
        Vec3 eye = owner.getEyePosition();
        AABB box = target.getBoundingBox();
        if (box.contains(eye)) return false;
        double range = eye.distanceTo(box.getCenter()) + box.getSize() * 2 + 1;
        Vec3 end = eye.add(owner.getLookAngle().scale(range));
        Vec3 at = box.clip(eye, end).orElse(null);
        if (at == null) return false;
        Level level = owner.level();
        if (level.clip(new ClipContext(eye, at, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, owner))
                .getType() != HitResult.Type.MISS) return false;
        for (Entity other : level.getEntities(owner, new AABB(eye, at).inflate(.001),
                e -> e != target && e.isAlive() && !e.isSpectator() && e.isPickable())) {
            if (logicalParent(other) == target) continue;
            AABB bounds = other.getBoundingBox();
            if (bounds.contains(eye) || bounds.clip(eye, at).isPresent()) return false;
        }
        return true;
    }

    public static boolean protectedSupport(Level level, BlockPos pos) {
        AABB area = new AABB(pos).inflate(.075);
        return !level.getEntities((Entity)null, area,
                e -> e.isAlive() && (e instanceof HangingEntity || e instanceof ArmorStand)).isEmpty();
    }

    public static boolean canContact(Player owner, Entity entity) {
        if (entity == null || entity == owner || entity.isRemoved() || entity.isSpectator() || !entity.isAlive()) {
            return false;
        }

        if (fixture(entity) && !direct(owner, entity)) return false;
        if (entity instanceof PartEntity<?> part) {
            Entity parent = logicalParent(part);
            return (!fixture(parent) || direct(owner, parent)) && parent != owner && parent.isAlive() && !parent.isRemoved() && !parent.isSpectator() && part.isPickable();
        }
        if (entity instanceof LivingEntity) {
            return true;
        }

        return entity.isPickable() && entity.isAttackable();
    }

    public static List<Entity> query(ServerLevel level, Player owner, AABB bounds) {
        List<Entity> snapshot = snapshot(level, owner, bounds);
        if (snapshot.isEmpty()) {
            return List.of();
        }
        List<Entity> result = new ArrayList<>(snapshot.size());
        for (Entity entity : snapshot) {
            if (canContact(owner, entity) && (entity instanceof PartEntity<?> || !partsOnly(entity))) {
                result.add(entity);
            }
        }
        return result;
    }

    public static boolean hasAttackableParts(Entity entity) {
        if (!entity.isMultipartEntity()) return false;
        PartEntity<?>[] parts = entity.getParts();
        if (parts == null) return false;
        for (PartEntity<?> part : parts) {
            if (part != null && part.isAlive() && !part.isRemoved() && part.isPickable()) return true;
        }
        return false;
    }

    private static List<Entity> snapshot(ServerLevel level, Player owner, AABB bounds) {
        for (int attempt = 0; attempt < 3; ++attempt) {
            try {
                return List.copyOf(level.getEntities(owner, bounds, entity -> true));
            } catch (ConcurrentModificationException ignored) {
            }
        }
        return List.of();
    }

    public static boolean mayDamageAtContact(Player owner, Entity target, Vec3 contact) {
        if (owner == null || target == null) {
            return false;
        }
        if (isHostileType(target)) {
            return true;
        }
        if (contact == null || !Double.isFinite(contact.x + contact.y + contact.z)) {
            return false;
        }

        Vec3 fromEye = contact.subtract(owner.getEyePosition());
        double lengthSqr = fromEye.lengthSqr();
        if (!(lengthSqr > 1.0E-8D) || !Double.isFinite(lengthSqr)) {
            return true;
        }
        Vec3 look = owner.getLookAngle();
        double lookLengthSqr = look.lengthSqr();
        if (!(lookLengthSqr > 1.0E-8D) || !Double.isFinite(lookLengthSqr)) {
            return false;
        }
        double dot = fromEye.dot(look) / Math.sqrt(lengthSqr * lookLengthSqr);
        return Double.isFinite(dot) && (dot >= CROSSHAIR_ALL_TARGETS_COS || aimedAtMultipartBox(owner, target, look));
    }

    public static boolean isHostileType(Entity entity) {
        Entity root = logicalParent(entity);
        return root instanceof Enemy || root.getType().getCategory() == MobCategory.MONSTER;
    }

    public static UUID contactKey(Entity entity) {
        Entity root = logicalParent(entity);
        return root.getUUID();
    }

    public static Entity logicalParent(Entity entity) {
        Entity root = entity;
        for (int depth = 0; depth < 16 && root instanceof PartEntity<?> part && part.getParent() != null && part.getParent() != root; depth++) {
            root = part.getParent();
        }
        return root;
    }

    public static LivingEntity livingParent(Entity entity) {
        Entity parent = logicalParent(entity);
        return parent instanceof LivingEntity living ? living : null;
    }

    public static boolean hurtNonLiving(ServerLevel level, Player owner, Entity target,
                                        DamageSource source, ItemStack weapon, float damageAmount) {
        if (damageAmount <= 0.0F || !canContact(owner, target) || SummonFramework.isFriendly(owner, target)) {
            return false;
        }

        LivingEntity livingParent = livingParent(target);
        float finalDamage = damageAmount;
        if (livingParent != null) {
            finalDamage = WhipEnchantmentCompat.modifyDamage(level, weapon, livingParent, source, damageAmount);
        }
        if (livingParent == null && !(weapon.getItem() instanceof SeaRippleWhipItem)) {
            finalDamage = WhipEnchantmentCompat.physicalDamage(owner, weapon, damageAmount);
        }
        if (finalDamage <= 0.0F) {
            return false;
        }

        boolean damaged = WhipAttackCompat.hurt(owner, target, weapon, source, finalDamage);
        if (damaged && livingParent != null) {
            WhipEnchantmentCompat.doPostAttackEffectsWithItemSource(level, livingParent, source, weapon);

        }
        return damaged;
    }
}

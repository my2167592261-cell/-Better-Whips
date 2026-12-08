package com.betterwhips.summon;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import java.lang.reflect.Method;
import java.util.UUID;

/** Optional bridge for Confluence's virtual (non-Minecraft-Entity) minions. */
public final class ConfluenceSummonAdapter implements SummonAdapter {
    private static final String ROOT = "org.confluence.mod.common.summoner.";
    private static final ClassValue<Access> ACCESS = new ClassValue<>() {
        @Override protected Access computeValue(Class<?> type) {
            return new Access(method(type, "getAttachmentEntity"), method(type, "getOwner"), method(type, "getUuid"),
                    named(type, ROOT + "minion.Minion"));
        }
    };
    private record Access(Method attachment, Method owner, Method uuid, boolean minion) {}

    @Override public SummonIdentity identifyDamage(DamageSource source) {
        if (!named(source.getClass(), ROOT + "attachmentEntity.AttachmentEntityDamageSource")) return null;
        Object attachment = invoke(ACCESS.get(source.getClass()).attachment(), source);
        return identity(attachment);
    }

    public static SummonIdentity identity(Object attachment) {
        if (attachment == null) return null;
        Player owner = owner(attachment);
        if (owner == null) return null;
        if (attachment instanceof SummonCarrier carrier) {
            SummonIdentity inherited = carrier.betterWhips$summonIdentity();
            if (inherited != null && owner.getUUID().equals(inherited.owner())) return inherited;
        }
        Access access = ACCESS.get(attachment.getClass());
        if (!access.minion()) return null; // Excludes player weapons such as virtual Zenith.
        Object uuid = invoke(access.uuid(), attachment);
        return uuid instanceof UUID id ? new SummonIdentity(owner.getUUID(), id) : null;
    }

    public static Player owner(Object attachment) {
        if (attachment == null) return null;
        Object owner = invoke(ACCESS.get(attachment.getClass()).owner(), attachment);
        return owner instanceof Player player ? player : null;
    }

    /** Some minions retain an existing target before consulting TargetCache. */
    public static LivingEntity preferMinionTarget(Object minion, LivingEntity current) {
        if (current == null) return null; // Preserve preparation / inactive phases.
        Player owner = owner(minion);
        LivingEntity preferred = owner == null ? null : SummonFramework.preferredTarget(owner);
        if (preferred == null || preferred == current) return current;
        TargetAccess access = TARGET_ACCESS.get(minion.getClass());
        Object range = invoke(access.range(), minion);
        Object cache = invoke(access.cache(), minion);
        if (!(range instanceof Number number) || cache == null
                || preferred.getBoundingBox().getCenter().distanceToSqr(owner.getBoundingBox().getCenter())
                > number.doubleValue() * number.doubleValue()) return current;
        CacheAccess methods = CACHE_ACCESS.get(cache.getClass());
        return Boolean.TRUE.equals(invoke(methods.acquire(), cache, preferred))
                && Boolean.TRUE.equals(invoke(methods.visible(), cache, owner, preferred)) ? preferred : current;
    }
    private record TargetAccess(Method range, Method cache) {}
    private record CacheAccess(Method acquire, Method visible) {}
    private static final ClassValue<TargetAccess> TARGET_ACCESS = new ClassValue<>() {
        @Override protected TargetAccess computeValue(Class<?> type) {
            return new TargetAccess(method(type, "getSearchDistance"), method(type, "getTargetCache"));
        }
    };
    private static final ClassValue<CacheAccess> CACHE_ACCESS = new ClassValue<>() {
        @Override protected CacheAccess computeValue(Class<?> type) {
            return new CacheAccess(method(type, "canAcquire", LivingEntity.class),
                    method(type, "isVisibility", LivingEntity.class, LivingEntity.class));
        }
    };

    private static boolean named(Class<?> type, String name) {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) if (c.getName().equals(name)) return true;
        return false;
    }
    private static Method method(Class<?> type, String name, Class<?>... parameters) {
        try { return type.getMethod(name, parameters); } catch (NoSuchMethodException ignored) { return null; }
    }
    private static Object invoke(Method method, Object target, Object... args) {
        if (method == null) return null;
        try { return method.invoke(target, args); }
        catch (ReflectiveOperationException | LinkageError ignored) { return null; }
    }
}

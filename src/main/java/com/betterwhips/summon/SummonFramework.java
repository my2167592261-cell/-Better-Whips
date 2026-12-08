package com.betterwhips.summon;

import com.betterwhips.registry.ModDamageTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.entity.PartEntity;

import java.util.*;
import java.lang.reflect.Method;

/** Server-side ownership, attack attribution and focus service. No client or optional-mod classes. */
public final class SummonFramework {
    public static final TagKey<DamageType> SUMMON_ATTACKS = TagKey.create(Registries.DAMAGE_TYPE,
            new ResourceLocation("better_whips", "summon_attacks"));
    public static final TagKey<EntityType<?>> SUMMON_ENTITIES = TagKey.create(Registries.ENTITY_TYPE,
            new ResourceLocation("better_whips", "summon_entities"));
    private static final Map<ResourceLocation, SummonAdapter> REGISTERED = new LinkedHashMap<>();
    private static volatile List<SummonAdapter> adapters = List.of(new ConfluenceSummonAdapter());
    private static final ClassValue<List<Method>> OWNER_GETTERS = new ClassValue<>() {
        @Override protected List<Method> computeValue(Class<?> type) {
            List<Method> methods = new ArrayList<>();
            for (String name : List.of("getOwnerUUID", "getOwnerUuid", "getOwnerId", "getOwner", "getSummonerUUID", "getSummonerUuid", "getSummonerId", "getSummoner")) {
                try {
                    Method method = type.getMethod(name);
                    Class<?> result = method.getReturnType();
                    if (result == UUID.class || Entity.class.isAssignableFrom(result)) methods.add(method);
                } catch (ReflectiveOperationException | SecurityException | LinkageError ignored) {}
            }
            return List.copyOf(methods);
        }
    };
    private static final Map<UUID, Focus> FOCUS = new HashMap<>();
    private record Focus(ServerLevel level, UUID target, long expires) {}
    public record Hit(SummonIdentity identity, Entity direct) {}

    private SummonFramework() {}

    public static synchronized void register(ResourceLocation id, SummonAdapter adapter) {
        Objects.requireNonNull(id); Objects.requireNonNull(adapter);
        if (REGISTERED.putIfAbsent(id, adapter) != null)
            throw new IllegalArgumentException("Duplicate summon adapter: " + id);
        List<SummonAdapter> next = new ArrayList<>(REGISTERED.values());
        next.add(new ConfluenceSummonAdapter());
        adapters = List.copyOf(next);
    }

    public static Hit identify(DamageSource source) {
        if (ModDamageTypes.isTerrariaSummon(source)) return null;
        SummonIdentity identity = source instanceof SummonCarrier carrier ? carrier.betterWhips$summonIdentity() : null;
        for (SummonAdapter adapter : adapters) {
            if (identity != null) break;
            identity = adapter.identifyDamage(source);
        }
        if (identity == null) identity = identify(source.getDirectEntity());
        if (identity == null) identity = identify(source.getEntity());
        // An explicitly tagged attack can omit the summon. Keep one conservative
        // owner budget; never assign a fresh budget to each projectile.
        if (identity == null && source.is(SUMMON_ATTACKS) && source.getEntity() instanceof Player owner)
            identity = new SummonIdentity(owner.getUUID(), owner.getUUID());
        if (identity == null) return null;
        Entity direct = source.getDirectEntity() != null ? source.getDirectEntity() : source.getEntity();
        return new Hit(identity, direct);
    }

    public static SummonIdentity identify(Entity start) {
        Set<Entity> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        Entity current = start;
        Entity summon = null;
        for (int depth = 0; current != null && depth < 16 && seen.add(current); depth++) {
            if (current instanceof Player player)
                return summon == null ? null : new SummonIdentity(player.getUUID(), summon.getUUID());
            if (current instanceof SummonCarrier carrier && carrier.betterWhips$summonIdentity() != null)
                return carrier.betterWhips$summonIdentity();
            for (SummonAdapter adapter : adapters) {
                SummonIdentity identity = adapter.identifyEntity(current);
                if (identity != null) return identity;
            }
            Entity parent = null;
            if (current instanceof PartEntity<?> part) {
                parent = part.getParent();
            } else {
                // Living ownership can represent a minion; a plain player arrow
                // cannot. Non-living minions opt in via a tag or adapter.
                if (summon == null && (current instanceof LivingEntity && (current instanceof OwnableEntity || current instanceof TraceableEntity
                        || !OWNER_GETTERS.get(current.getClass()).isEmpty()) || current.getType().is(SUMMON_ENTITIES))) summon = current;
                for (SummonAdapter adapter : adapters) {
                    parent = adapter.parent(current);
                    if (parent != null) break;
                }
                if (parent == null && current instanceof OwnableEntity owned) {
                    parent = owned.getOwner();
                    if (parent == null && owned.getOwnerUUID() != null && current.level() instanceof ServerLevel level) {
                        parent = level.getEntity(owned.getOwnerUUID());
                        if (parent == null) parent = level.getServer().getPlayerList().getPlayer(owned.getOwnerUUID());
                    }
                }
                if (parent == null && current instanceof TraceableEntity traceable) parent = traceable.getOwner();
                UUID ownerId = current instanceof OwnableEntity owned ? owned.getOwnerUUID() : null;
                if (parent == null && (current instanceof LivingEntity || current.getType().is(SUMMON_ENTITIES))) {
                    for (Method getter : OWNER_GETTERS.get(current.getClass())) {
                        try {
                            Object value = getter.invoke(current);
                            if (value instanceof Entity entity && entity != current) { parent = entity; break; }
                            if (value instanceof UUID uuid && !uuid.equals(current.getUUID())) ownerId = uuid;
                        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {}
                    }
                }
                if (parent == null && ownerId != null && !ownerId.equals(current.getUUID())) {
                    if (current.level() instanceof ServerLevel level) {
                        parent = level.getEntity(ownerId);
                        if (parent == null) parent = level.getServer().getPlayerList().getPlayer(ownerId);
                    }
                    if (parent == null && summon != null) return new SummonIdentity(ownerId, summon.getUUID());
                }
            }
            current = parent;
        }
        return null;
    }

    public static void commandOnHit(Player owner, LivingEntity target) {
        if (!(owner instanceof ServerPlayer player) || !canFocus(player, target)) return;
        long expires = player.serverLevel().getGameTime() + 80;
        Focus previous = FOCUS.get(player.getUUID());
        if (previous != null && previous.level() == player.serverLevel() && previous.target().equals(target.getUUID())
                && previous.expires() >= expires) return;
        focus(player, target, expires);
    }

    public static boolean samePlayerSide(Player owner, Player target) {
        return Objects.equals(owner.getTeam(), target.getTeam()) || owner.isAlliedTo(target) || target.isAlliedTo(owner);
    }

    public static boolean friendlyOwner(Player owner, UUID id) {
        if (id == null) return false;
        if (id.equals(owner.getUUID())) return true;
        if (owner.level() instanceof ServerLevel level) {
            ServerPlayer other = level.getServer().getPlayerList().getPlayer(id);
            return other != null && samePlayerSide(owner, other);
        }
        return false;
    }

    public static boolean isFriendly(Player owner, Entity target) {
        if (owner == null || target == null) return true;
        target = com.betterwhips.item.WhipEntityTargeting.logicalParent(target);
        if (owner == target || owner.isAlliedTo(target) || target.isAlliedTo(owner)) return true;
        if (target instanceof Player player) return samePlayerSide(owner, player);
        SummonIdentity identity = identify(target);
        if (identity != null && friendlyOwner(owner, identity.owner())) return true;
        return target instanceof OwnableEntity owned && friendlyOwner(owner, owned.getOwnerUUID());
    }

    public static void focus(ServerPlayer owner, LivingEntity target, long expires) {
        if (!canFocus(owner, target)) return;
        FOCUS.put(owner.getUUID(), new Focus(owner.serverLevel(), target.getUUID(), expires));
        for (Entity entity : owner.serverLevel().getEntities(owner, owner.getBoundingBox().inflate(64), SummonFramework::commandCandidate)) {
            if (entity == target) continue;
            SummonIdentity identity = identify(entity);
            if (identity == null || !owner.getUUID().equals(identity.owner())) continue;
            boolean handled = false;
            for (SummonAdapter adapter : adapters) {
                if (adapter.command(owner, entity, target)) { handled = true; break; }
            }
            if (!handled && entity instanceof TamableAnimal pet && pet.isOrderedToSit()) continue;
            if (!handled && entity instanceof Mob mob && mob.canAttack(target) && !mob.isAlliedTo(target)
                    && mob.getTarget() != target) mob.setTarget(target);
        }
    }

    private static boolean commandCandidate(Entity entity) {
        if (!entity.isAlive()) return false;
        if (entity instanceof Mob || entity instanceof SummonCarrier || entity.getType().is(SUMMON_ENTITIES)) return true;
        for (SummonAdapter adapter : adapters) if (adapter.commandCandidate(entity)) return true;
        return false;
    }

    public static LivingEntity preferredTarget(Player owner) {
        if (!(owner.level() instanceof ServerLevel level)) return null;
        Focus focus = FOCUS.get(owner.getUUID());
        if (focus == null) return null;
        Entity entity = level == focus.level() ? level.getEntity(focus.target()) : null;
        if (level.getGameTime() >= focus.expires() || !(entity instanceof LivingEntity target) || !canFocus(owner, target)) {
            FOCUS.remove(owner.getUUID());
            return null;
        }
        return target;
    }

    public static boolean canFocus(Player owner, LivingEntity target) {
        return target != null && target.isAlive() && canAffect(owner, target);
    }

    public static boolean canAffect(Player owner, LivingEntity target) {
        if (owner == null || target == null || !owner.isAlive() || target == owner
                || owner.level() != target.level() || !target.isAlive() || target.isSpectator() || owner.isSpectator()) return false;
        return !isFriendly(owner, target);
    }

    public static void prune(net.minecraft.server.MinecraftServer server) {
        FOCUS.entrySet().removeIf(entry -> {
            Focus focus = entry.getValue();
            ServerPlayer owner = server.getPlayerList().getPlayer(entry.getKey());
            Entity target = focus.level().getEntity(focus.target());
            return owner == null || owner.serverLevel() != focus.level() || focus.level().getGameTime() >= focus.expires()
                    || !(target instanceof LivingEntity living) || !canFocus(owner, living);
        });
    }

    public static void clear() { FOCUS.clear(); }
}

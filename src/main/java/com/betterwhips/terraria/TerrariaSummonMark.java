package com.betterwhips.terraria;

import com.betterwhips.summon.SummonFramework;
import com.betterwhips.summon.SummonIdentity;
import com.betterwhips.network.TerrariaWhipNetwork;
import com.betterwhips.registry.ModDamageTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.Set;
import java.util.HashSet;

/** Generic, owner-scoped Terraria whip marks. All state and damage is decided server-side. */
public final class TerrariaSummonMark {
    public static final int DURATION_TICKS = 80;
    public static final int DAMAGE_WINDOW_TICKS = 10;
    private record MarkKey(ResourceKey<Level> dimension, UUID victim, UUID owner) {}
    private record OwnerKey(ResourceKey<Level> dimension, UUID owner) {}
    private record DamageHit(long tick, float amount) {}
    private record PendingBonus(MarkKey mark, Entity direct, float amount) {}
    private record PendingProc(MarkKey mark, SummonMarkType type, LivingEntity victim, Vec3 origin,
                               SummonIdentity summon, Entity direct) {}

    private static final class DamageBudget {
        final ArrayDeque<DamageHit> hits = new ArrayDeque<>();
        float used(long now) {
            while (!hits.isEmpty() && now - hits.peekFirst().tick() >= DAMAGE_WINDOW_TICKS)
                hits.removeFirst();
            float sum = 0.0F;
            for (DamageHit hit : hits) sum += hit.amount();
            return sum;
        }
        void record(long now, float amount) { hits.addLast(new DamageHit(now, amount)); }
    }

    private static final class Mark {
        final Map<UUID, DamageBudget> budgets = new HashMap<>();
        long expires;
        long order;
        float extraDamage;
        SummonMarkType type;
        boolean armed;
        boolean omen() { return armed && type.visual() == SummonMarkType.Visual.OMEN; }
        boolean darkEnergy() { return type.visual() == SummonMarkType.Visual.DARK_ENERGY; }

    }

    private static final Map<MarkKey, Mark> MARKS = new HashMap<>();
    private static final List<PendingBonus> PENDING_BONUSES = new ArrayList<>();
    private static final List<PendingProc> PENDING_PROCS = new ArrayList<>();
    private static long nextOrder;
    private static int serverTicks;
    // Prevent the extra damage source from ever triggering another extra damage application.
    private static boolean applyingBonus;

    private TerrariaSummonMark() {}

    public static void mark(ServerLevel level, Player owner, LivingEntity victim, TerrariaWhipMotion.Kind kind) {
        mark(level, owner, victim, TerrariaWhipDefinition.get(kind).mark());
    }

    /** New marks plug into the same owner isolation, budget, expiry and deferred proc pipeline. */
    public static void mark(ServerLevel level, Player owner, LivingEntity victim, SummonMarkType type) {
        if (type == null || owner == null || owner.level() != level || victim == null
                || !SummonFramework.canFocus(owner, victim))
            return;
        MarkKey key = new MarkKey(level.dimension(), victim.getUUID(), owner.getUUID());
        long now = level.getGameTime();
        // Reapplication refreshes the tag but does not reset pet damage windows.
        Mark mark = MARKS.computeIfAbsent(key, ignored -> new Mark());
        mark.expires = now + type.durationTicks();
        mark.order = ++nextOrder;
        mark.type = type;
        mark.armed = true;
        mark.extraDamage = (float) type.damage();
        TerrariaWhipNetwork.broadcastSummonMark(level, owner.getUUID(), victim, type.durationTicks(), mark.omen(), mark.darkEnergy());
        refreshFocus(level, owner.getUUID());
    }

    public static void onDamage(LivingDamageEvent event) {
        if (applyingBonus || event.getAmount() <= 0.0F) return;
        LivingEntity victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel level)
                || ModDamageTypes.isTerrariaSummon(event.getSource())) return;
        SummonFramework.Hit hit = SummonFramework.identify(event.getSource());
        if (hit == null) return;
        MarkKey key = new MarkKey(level.dimension(), victim.getUUID(), hit.identity().owner());
        Mark mark = MARKS.get(key);
        long now = level.getGameTime();
        if (mark == null || now >= mark.expires) return;

        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(hit.identity().owner());
        if (owner == null || owner.serverLevel() != level || !SummonFramework.canAffect(owner, victim)) return;
        // Reserve a one-shot enhancement now, so simultaneous hits cannot consume it twice.
        if (mark.armed) {
            PENDING_PROCS.add(new PendingProc(key, mark.type, victim, victim.getBoundingBox().getCenter(),
                    hit.identity(), hit.direct()));
            if (mark.type.consumeOnHit()) {
                mark.armed = false;
                TerrariaWhipNetwork.broadcastSummonMark(level, key.owner(), victim,
                        (int) Math.max(1, mark.expires - now), mark.omen(), mark.darkEnergy());
            }
        }

        // Trigger the visual on a real pet hit. Do not invent a duration when
        // another mod has removed immunity frames: use the actual remaining time.
        TerrariaWhipNetwork.broadcastSummonMarkTrigger(level, victim,
                Math.max(0, victim.invulnerableTime));

        if (mark.extraDamage <= 0.0F) return;
        DamageBudget budget = mark.budgets.computeIfAbsent(hit.identity().summon(), ignored -> new DamageBudget());
        float remaining = Math.max(0.0F, mark.extraDamage - budget.used(now));
        if (remaining <= 0.0001F) return;

        // Reserve the budget immediately so multiple pet hits on one tick cannot
        // overbook it. Apply once the current hurt() has finished, avoiding nested
        // actuallyHurt / lastHurt corruption and damage-event recursion.
        budget.record(now, remaining);
        PENDING_BONUSES.add(new PendingBonus(key, hit.direct(), remaining));
    }

    private static void flushBonuses(TickEvent.ServerTickEvent event) {
        if (PENDING_BONUSES.isEmpty()) return;
        List<PendingBonus> ready = new ArrayList<>(PENDING_BONUSES);
        PENDING_BONUSES.clear();
        for (PendingBonus bonus : ready) {
            ServerLevel level = event.getServer().getLevel(bonus.mark().dimension());
            if (level == null) continue;
            Entity target = level.getEntity(bonus.mark().victim());
            ServerPlayer owner = event.getServer().getPlayerList().getPlayer(bonus.mark().owner());
            if (!(target instanceof LivingEntity victim) || !victim.isAlive()
                    || owner == null || owner.serverLevel() != level || !SummonFramework.canAffect(owner, victim)) continue;
            try {
                applyingBonus = true;
                // Bonus damage must not reset pet-created immunity either.
                TerrariaWhipDamage.hurtSummonIgnoringIFrames(victim,
                        ModDamageTypes.terrariaSummonMark(bonus.direct(), owner), bonus.amount());
            } finally {
                applyingBonus = false;
            }
        }
    }

    private static void flushProcs(TickEvent.ServerTickEvent event) {
        if (PENDING_PROCS.isEmpty()) return;
        List<PendingProc> ready = new ArrayList<>(PENDING_PROCS);
        PENDING_PROCS.clear();
        for (PendingProc proc : ready) {
            ServerLevel level = event.getServer().getLevel(proc.mark().dimension());
            ServerPlayer owner = event.getServer().getPlayerList().getPlayer(proc.mark().owner());
            if (level == null || owner == null || owner.serverLevel() != level
                    || !SummonFramework.canAffect(owner, proc.victim())) continue;
            try {
                applyingBonus = true;
                proc.type().onSummonHit().accept(new SummonMarkType.Hit(level, owner, proc.victim(), proc.origin(),
                        proc.summon(), proc.direct()));
            } finally {
                applyingBonus = false;
            }
        }
    }

    private static void refreshFocus(ServerLevel level, UUID ownerId) {
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(ownerId);
        if (owner == null || owner.serverLevel() != level) return;
        LivingEntity nearest = null;
        Mark selected = null;
        double distance = Double.POSITIVE_INFINITY;
        for (var entry : MARKS.entrySet()) {
            MarkKey key = entry.getKey();
            Mark mark = entry.getValue();
            if (!key.owner().equals(ownerId) || !key.dimension().equals(level.dimension())
                    || level.getGameTime() >= mark.expires) continue;
            if (!(level.getEntity(key.victim()) instanceof LivingEntity target) || !SummonFramework.canFocus(owner, target)) continue;
            double nextDistance = owner.distanceToSqr(target);
            if (nextDistance < distance || nextDistance == distance && (selected == null || mark.order > selected.order)) {
                distance = nextDistance; nearest = target; selected = mark;
            }
        }
        if (nearest != null) SummonFramework.focus(owner, nearest, selected.expires);
    }

    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        
        flushBonuses(event);
        try {
            applyingBonus = true;
            SummonEffects.tick(SummonEffects.Phase.BEFORE_PROCS, event.getServer());
        } finally {
            applyingBonus = false;
        }
        flushProcs(event);
        try {
            applyingBonus = true;
            SummonEffects.tick(SummonEffects.Phase.AFTER_PROCS, event.getServer());
        } finally {
            applyingBonus = false;
        }
        if (++serverTicks % 5 != 0) return;
        SummonFramework.prune(event.getServer());
        Set<OwnerKey> owners = new HashSet<>();
        for (var iterator = MARKS.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            MarkKey key = entry.getKey();
            Mark mark = entry.getValue();
            ServerLevel level = event.getServer().getLevel(key.dimension());
            Entity entity = level == null ? null : level.getEntity(key.victim());
            if (!(entity instanceof LivingEntity victim) || !victim.isAlive()
                    || level.getGameTime() >= mark.expires) {
                if (entity instanceof LivingEntity victim && level != null)
                    TerrariaWhipNetwork.broadcastSummonMark(level, key.owner(), victim, 0, false);
                iterator.remove();
                continue;
            }
            owners.add(new OwnerKey(key.dimension(), key.owner()));
            mark.budgets.values().removeIf(budget -> { budget.used(level.getGameTime()); return budget.hits.isEmpty(); });
            if (serverTicks % 20 == 0)
                TerrariaWhipNetwork.broadcastSummonMark(level, key.owner(), victim,
                        (int) Math.max(1, mark.expires - level.getGameTime()), mark.omen(), mark.darkEnergy());
        }
        for (OwnerKey owner : owners) {
            ServerLevel level = event.getServer().getLevel(owner.dimension());
            if (level != null) refreshFocus(level, owner.owner());
        }
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        MARKS.clear();
        PENDING_BONUSES.clear();
        PENDING_PROCS.clear();
        SummonFramework.clear();
        SummonEffects.clear();
        serverTicks = 0;
        nextOrder = 0;
        applyingBonus = false;
    }
}

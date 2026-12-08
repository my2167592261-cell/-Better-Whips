package com.betterwhips.terraria;

import com.betterwhips.summon.SummonIdentity;
import com.betterwhips.summon.SummonFramework;
import com.betterwhips.config.WhipDamageConfig;
import com.betterwhips.item.WhipEntityTargeting;
import com.betterwhips.item.WhipFriendlySupport;
import com.betterwhips.network.TerrariaWhipNetwork;
import com.betterwhips.registry.ModDamageTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** One server-authoritative moving head per trigger. Arrivals, not launches,
 * cause damage; the same head then continues from that target to the next. */
public final class DarkHarvestReaping {
    public static final double RANGE = 25.0D;
    public static final int MAX_TARGETS = 3;
    private static final List<Chain> ACTIVE = new ArrayList<>();
    private static int nextId;

    private static final class Chain {
        final int id = ++nextId;
        final ResourceKey<Level> dimension;
        final UUID owner;
        final LivingEntity marked;
        final Entity direct;
        final Vec3 origin;
        final Set<UUID> visited = new HashSet<>();
        final long seed;
        Vec3 position;
        UUID target;
        int hits, hopAge, age;

        Chain(ServerLevel level,Player owner,LivingEntity marked,Vec3 origin,Entity direct) {
            dimension=level.dimension();this.owner=owner.getUUID();this.marked=marked;
            this.origin=origin;this.direct=direct;position=origin;seed=level.random.nextLong();
            visited.add(marked.getUUID());
        }
    }

    private DarkHarvestReaping() {}

    public static void activate(ServerLevel level, Player owner, LivingEntity marked,
                                 Vec3 origin, Entity direct) {
        Chain chain=new Chain(level,owner,marked,origin,direct);
        if(selectNext(level,owner,chain))ACTIVE.add(chain);
    }

    private static boolean eligible(ServerLevel level,Player owner,Chain chain,LivingEntity target) {
        return target!=chain.marked && target!=owner && target.isAlive()
                && !target.isSpectator() && !target.isInvulnerable() && !(target instanceof ArmorStand)
                && chain.origin.distanceToSqr(target.getBoundingBox().getCenter())<=RANGE*RANGE
                && !WhipFriendlySupport.classify(level,owner,target).friendly()
                && sameFaction(chain.marked,target);
    }

    private static boolean selectNext(ServerLevel level,Player owner,Chain chain) {
        if(chain.hits>=MAX_TARGETS)return false;
        LivingEntity next=null;
        double nearest=Double.POSITIVE_INFINITY;
        // Preserve the original 25-block search sphere. Only the hop origin
        // advances; this never expands into a 75-block multi-hop attack.
        for(LivingEntity candidate:level.getEntitiesOfClass(LivingEntity.class,
                new AABB(chain.origin,chain.origin).inflate(RANGE),
                target->!chain.visited.contains(target.getUUID())&&eligible(level,owner,chain,target))){
            double distance=chain.position.distanceToSqr(candidate.getBoundingBox().getCenter());
            if(distance<nearest || (distance==nearest && next!=null && candidate.getId()<next.getId())){
                next=candidate;nearest=distance;
            }
        }
        if(next==null)return false;
        chain.target=next.getUUID();chain.visited.add(chain.target);chain.hopAge=0;
        TerrariaWhipNetwork.broadcastDarkHarvestReap(level,chain.id,next.getId(),chain.position,
                next.getBoundingBox().getCenter(),chain.seed);
        return true;
    }

    /** Called under TerrariaSummonMark's recursion guard, before new triggers
     * are queued into ACTIVE. At most one target is hurt per chain per tick. */
    public static void tick(TickEvent.ServerTickEvent event) { tick(event.getServer()); }

    public static void tick(net.minecraft.server.MinecraftServer server) {
        for(Iterator<Chain> iterator=ACTIVE.iterator();iterator.hasNext();){
            Chain chain=iterator.next();
            ServerLevel level=server.getLevel(chain.dimension);
            ServerPlayer owner=server.getPlayerList().getPlayer(chain.owner);
            if(level==null || owner==null || owner.serverLevel()!=level
                    || ++chain.age>DarkHarvestReapMotion.MAX_CHAIN_TICKS){
                if(level!=null)stop(level,chain);
                iterator.remove();continue;
            }
            Entity raw=level.getEntity(chain.target);
            if(!(raw instanceof LivingEntity target) || !eligible(level,owner,chain,target)){
                if(!selectNext(level,owner,chain)){stop(level,chain);iterator.remove();}
                continue;
            }
            Vec3 center=target.getBoundingBox().getCenter();
            chain.hopAge++;
            chain.position=DarkHarvestReapMotion.advance(chain.position,center);
            if(DarkHarvestReapMotion.arrived(chain.position,center)){
                Vec3 motion=target.getDeltaMovement();
                if(TerrariaWhipDamage.hurtSummonIgnoringIFrames(target,
                        ModDamageTypes.terrariaSummonMark(chain.direct,owner),(float)WhipDamageConfig.darkHarvestReapDamage())){
                    target.setDeltaMovement(motion);target.hurtMarked=true;chain.hits++;
                    // An authoritative impact is distinct from stopping a chain.
                    // Clients burst these six glyphs, then start the next relay.
                    TerrariaWhipNetwork.broadcastDarkHarvestReap(level,chain.id,
                            DarkHarvestReapMotion.IMPACT_EVENT,center,center,chain.seed);
                }
                if(!selectNext(level,owner,chain)){stop(level,chain);iterator.remove();}
            }else if(chain.hopAge>=DarkHarvestReapMotion.MAX_HOP_TICKS){
                stop(level,chain);iterator.remove();
            }
        }
    }

    private static void stop(ServerLevel level,Chain chain){
        TerrariaWhipNetwork.broadcastDarkHarvestReap(level,chain.id,-1,chain.position,chain.position,chain.seed);
    }

    public static void clear(){ACTIVE.clear();nextId=0;}

    /** Explicit teams/owners take precedence over the unteamed mob fallback. */
    static boolean sameFaction(LivingEntity first, LivingEntity second) {
        if (first.getTeam() != null || second.getTeam() != null)
            return first.getTeam() != null && first.getTeam().equals(second.getTeam());
        SummonIdentity firstIdentity = SummonFramework.identify(first);
        SummonIdentity secondIdentity = SummonFramework.identify(second);
        UUID firstOwner = firstIdentity == null ? null : firstIdentity.owner();
        UUID secondOwner = secondIdentity == null ? null : secondIdentity.owner();
        if (firstOwner != null || secondOwner != null)
            return firstOwner != null && firstOwner.equals(secondOwner);
        if (first instanceof Player || second instanceof Player)
            return first instanceof Player && second instanceof Player;
        return WhipEntityTargeting.isHostileType(first) == WhipEntityTargeting.isHostileType(second);
    }
}

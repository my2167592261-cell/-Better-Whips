package com.betterwhips.terraria;

import com.betterwhips.summon.SummonFramework;
import com.betterwhips.config.WhipDamageConfig;
import com.betterwhips.network.TerrariaWhipNetwork;
import com.betterwhips.registry.ModDamageTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/** Three sequential one-block phantasmal spheres on a consumed Possession omen.
 * All spawning, steering, collisions, and configured summon damage are server authoritative.
 * The client has only texture billboards and a predictive light trail.
 */
public final class PossessionOmenEffect {
    public static final int PHANTOM_COUNT = 3;
    private static final int SPAWN_SEPARATION_TICKS = 8;
    private static final int FIRE_DELAY_TICKS = 6;
    private static final int MAX_BOLT_TICKS = 50;
    private static final List<Sequence> SEQUENCES = new ArrayList<>();
    private static final List<Phantom> PHANTOMS = new ArrayList<>();
    private static final List<Bolt> BOLTS = new ArrayList<>();
    private static int nextId;

    private static final class Sequence {
        final ResourceKey<Level> dimension;
        final UUID owner, victim;
        long nextSpawn;
        int index;
        Sequence(ServerLevel level, UUID owner, UUID victim) {
            dimension=level.dimension(); this.owner=owner; this.victim=victim;
            nextSpawn=level.getGameTime()+1L;
        }
    }

    private static final class Phantom {
        final ResourceKey<Level> dimension;
        final UUID owner, victim;
        final Vec3 position;
        final int id;
        final long fireAt;
        Phantom(Sequence sequence, Vec3 position, int id, long fireAt) {
            dimension=sequence.dimension; owner=sequence.owner; victim=sequence.victim;
            this.position=position; this.id=id; this.fireAt=fireAt;
        }
    }

    private static final class Bolt {
        final ResourceKey<Level> dimension;
        final UUID owner, victim;
        final int id;
        Vec3 position, direction;
        int age;
        Bolt(Phantom from, Vec3 position, Vec3 direction) {
            dimension=from.dimension; owner=from.owner; victim=from.victim; id=from.id;
            this.position=position; this.direction=direction;
        }
    }

    private PossessionOmenEffect() {}

    public static void activate(ServerLevel level, UUID owner, LivingEntity victim) {
        // An omen is consumed at most once by TerrariaSummonMark. Never build an
        // uncontrolled queue if a command or another mod produces many triggers.
        if (!victim.isAlive() || SEQUENCES.size() >= 128) return;
        SEQUENCES.add(new Sequence(level, owner, victim.getUUID()));
    }

    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        tick(event.getServer());
    }

    public static void tick(net.minecraft.server.MinecraftServer server) {
        for (Iterator<Sequence> it=SEQUENCES.iterator(); it.hasNext();) {
            Sequence sequence=it.next();
            ServerLevel level=server.getLevel(sequence.dimension);
            if (level == null) {it.remove();continue;}
            if (level.getGameTime()<sequence.nextSpawn) continue;
            LivingEntity victim=target(level,sequence.victim);
            ServerPlayer owner=server.getPlayerList().getPlayer(sequence.owner);
            if (victim == null || owner == null || owner.serverLevel()!=level || !SummonFramework.canAffect(owner,victim)) {it.remove();continue;}
            Vec3 position=choosePosition(level,victim,sequence.index);
            // No valid open space in a sealed room: skip instead of placing a
            // sprite *inside* solid blocks or force-loading distant chunks.
            if(position!=null){
                Phantom phantom=new Phantom(sequence,position,++nextId,level.getGameTime()+FIRE_DELAY_TICKS);
                PHANTOMS.add(phantom);
                TerrariaWhipNetwork.broadcastOmenPhantom(level,phantom.id,victim.getId(),position);
            }
            sequence.index++;
            sequence.nextSpawn+=SPAWN_SEPARATION_TICKS;
            if (sequence.index>=PHANTOM_COUNT)it.remove();
        }
        for (Iterator<Phantom> it=PHANTOMS.iterator(); it.hasNext();) {
            Phantom phantom=it.next();
            ServerLevel level=server.getLevel(phantom.dimension);
            if (level == null) {it.remove();continue;}
            if (level.getGameTime()<phantom.fireAt) continue;
            it.remove();
            LivingEntity victim=target(level,phantom.victim);
            ServerPlayer owner=server.getPlayerList().getPlayer(phantom.owner);
            if (victim==null||owner==null||owner.serverLevel()!=level||!SummonFramework.canAffect(owner,victim))continue;
            Vec3 destination=center(victim);
            Vec3 direction=OmenHomingMotion.launch(phantom.id,phantom.position,destination);
            Bolt bolt=new Bolt(phantom,phantom.position,direction);
            BOLTS.add(bolt);
            TerrariaWhipNetwork.broadcastOmenBolt(level,phantom.id,victim.getId(),phantom.position,direction);
        }
        for (Iterator<Bolt> it=BOLTS.iterator(); it.hasNext();) {
            Bolt bolt=it.next();
            ServerLevel level=server.getLevel(bolt.dimension);
            if(level==null){it.remove();continue;}
            LivingEntity victim=target(level,bolt.victim);
            ServerPlayer owner=server.getPlayerList().getPlayer(bolt.owner);
            if(victim==null||owner==null||owner.serverLevel()!=level||!SummonFramework.canAffect(owner,victim)||bolt.age++>=MAX_BOLT_TICKS){
                TerrariaWhipNetwork.broadcastOmenBoltImpact(level,bolt.id,bolt.position);
                it.remove();continue;
            }
            Vec3 desired=center(victim).subtract(bolt.position);
            bolt.direction=OmenHomingMotion.steer(bolt.direction,desired,bolt.age);
            double speed=OmenHomingMotion.speed(bolt.age,desired.length());
            Vec3 next=bolt.position.add(bolt.direction.scale(speed));
            Vec3 hit=victim.getBoundingBox().inflate(0.28D).clip(bolt.position,next).orElse(null);
            if (victim.getBoundingBox().inflate(0.28D).contains(next)) hit=next;
            HitResult block=level.clip(new ClipContext(bolt.position,next,
                    ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,owner));
            boolean obstructed=block.getType()!=HitResult.Type.MISS
                    && (hit==null||block.getLocation().distanceToSqr(bolt.position)<hit.distanceToSqr(bolt.position));
            if(obstructed){
                TerrariaWhipNetwork.broadcastOmenBoltImpact(level,bolt.id,block.getLocation());
                it.remove();continue;
            }
            if(hit!=null){
                TerrariaWhipDamage.hurtSummonIgnoringIFrames(victim,
                        ModDamageTypes.terrariaSummonMark(owner,owner),(float)WhipDamageConfig.possessionOmenDamage());
                TerrariaWhipNetwork.broadcastOmenBoltImpact(level,bolt.id,hit);
                it.remove();continue;
            }
            bolt.position=next;
        }
    }

    private static LivingEntity target(ServerLevel level,UUID id) {
        Entity entity=level.getEntity(id);
        return entity instanceof LivingEntity living&&living.isAlive()?living:null;
    }

    private static Vec3 center(LivingEntity target) {
        return target.getBoundingBox().getCenter();
    }

    /** Horizontal spread 4-12 blocks; avoid solid volumes, fluids and preferably obstructed lines. */
    private static Vec3 choosePosition(ServerLevel level, LivingEntity target, int index) {
        Vec3 center=center(target);
        Vec3 fallback=null;
        for(int attempt=0;attempt<64;attempt++) {
            double angle=(index*2.0D*Math.PI/3.0D)+
                    (level.random.nextDouble()-0.5D)*1.65D+attempt*2.399963229728653D;
            double radius=4.0D+level.random.nextDouble()*8.0D;
            double y=center.y+(level.random.nextDouble()-0.5D)*4.0D;
            Vec3 position=new Vec3(center.x+Math.cos(angle)*radius,y,center.z+Math.sin(angle)*radius);
            BlockPos block=BlockPos.containing(position);
            if(!level.hasChunkAt(block)||!level.getFluidState(block).isEmpty()
                    ||!level.noCollision((Entity)null,new AABB(position,position).inflate(0.52D)))continue;
            if(fallback==null)fallback=position;
            if(level.clip(new ClipContext(position,center,ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,target)).getType()==HitResult.Type.MISS)return position;
        }
        if(fallback!=null)return fallback;
        // If terrain completely encloses the target, prefer a safe pocket above it.
        // Keep a radius of >=4 where possible, rather than spawning inside walls.
        for(int offset=0;offset<12;offset++){
            double y=center.y+2.0D+offset;
            Vec3 candidate=center.add(4.5D, y-center.y, 0);
            BlockPos block=BlockPos.containing(candidate);
            if(level.hasChunkAt(block) && level.noCollision((Entity)null,
                    new AABB(candidate,candidate).inflate(0.52D)))return candidate;
        }
        return null;
    }

    public static void onServerStopped(ServerStoppedEvent event) { clear(); }

    public static void clear() {
        SEQUENCES.clear();PHANTOMS.clear();BOLTS.clear();nextId=0;
    }
}

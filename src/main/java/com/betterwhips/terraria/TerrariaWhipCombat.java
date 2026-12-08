package com.betterwhips.terraria;

import com.betterwhips.summon.SummonFramework;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;
import com.betterwhips.item.WhipEntityTargeting;
import com.betterwhips.item.WhipAttackCompat;
import com.betterwhips.item.WhipHandUtil;
import com.betterwhips.registry.ModSounds;
import com.betterwhips.registry.ModDamageTypes;
import net.minecraft.sounds.SoundSource;
import com.betterwhips.network.TerrariaWhipNetwork;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class TerrariaWhipCombat {
    private static final List<ActiveAttack> ACTIVE=new ArrayList<>();
    private static final Map<PendingKey,PendingAttack> PENDING=new HashMap<>();
    private static final Map<PendingKey,Long> NEXT_START=new HashMap<>();
    private record PendingKey(UUID owner,InteractionHand hand){}
    private record PendingAttack(long seed,long received){}
    private static final Logger LOGGER=LogUtils.getLogger();
    private static final Set<UUID> START_LOGGED=new HashSet<>();
    private static final Set<UUID> HIT_LOGGED=new HashSet<>();
    private static final Set<UUID> NO_HIT_LOGGED=new HashSet<>();
    private static final double HIT_RADIUS=.50;
    private static final int MIN_COLLISION_SUBSTEPS=8;
    private static final int MAX_COLLISION_SUBSTEPS=112;
    private static final double MAX_COLLISION_FRAME_STEP=0.30D;
    private static final class ActiveAttack {
        final UUID owner;
        final ServerLevel level;
        final TerrariaWhipMotion.Attack motion;
        final TerrariaWhipDefinition definition;
        final long started;
        final int durationTicks;
        final InteractionHand hand;
        final ItemStack weapon;
        final List<Set<UUID>> hit;
        final boolean[] cracked;
        final int[] penetrations;
        int nearContacts;
        int acceptedContacts;
        int blockedContacts;
        int damageHits;
        ActiveAttack(ServerPlayer player,TerrariaWhipMotion.Attack motion,InteractionHand hand,long started,int durationTicks,TerrariaWhipDefinition definition){
            this.definition=definition;
            this.owner=player.getUUID();this.level=player.serverLevel();this.motion=motion;this.hand=hand;this.started=started;
            this.weapon=player.getItemInHand(hand);
            this.durationTicks=durationTicks;
            this.hit=new ArrayList<>();this.cracked=new boolean[motion.count()];
            this.penetrations=new int[motion.count()];
            for(int i=0;i<motion.count();i++)this.hit.add(new HashSet<>());
        }
    }
    private TerrariaWhipCombat(){}
    public static void onServerStopped(ServerStoppedEvent event){
        ACTIVE.clear();PENDING.clear();NEXT_START.clear();START_LOGGED.clear();HIT_LOGGED.clear();NO_HIT_LOGGED.clear();
    }

    public static void tryStart(ServerPlayer player,InteractionHand hand,long seed){
        if(player==null||!player.isAlive()||player.isSpectator()||player.isUsingItem())return;
        if(!(player.getItemInHand(hand).getItem() instanceof TerrariaWhipItem item))return;
        if(WhipHandUtil.usableHand(player,item)!=hand)return;
        PendingKey key=new PendingKey(player.getUUID(),hand);
        if(player.serverLevel().getGameTime()<NEXT_START.getOrDefault(key,Long.MIN_VALUE)){
            PENDING.put(key,new PendingAttack(seed,player.serverLevel().getGameTime()));
            return;
        }
        startAccepted(player,hand,item,seed);
    }

    private static void startAccepted(ServerPlayer player,InteractionHand hand,TerrariaWhipItem item,long seed){
        PENDING.remove(new PendingKey(player.getUUID(),hand));
        int attackInterval=WhipHandUtil.attackPeriodTicks(player,item,1);
        long tick=player.level().getGameTime();
        NEXT_START.put(new PendingKey(player.getUUID(),hand),tick+attackInterval);
        WhipHandUtil.consumeAttackCooldown(player,hand,attackInterval);
        Vec3 aim=player.getLookAngle().normalize();
        TerrariaWhipMotion.Attack motion=TerrariaWhipMotion.begin(item.kind(),aim,seed);
        int durationTicks=TerrariaWhipTiming.durationTicks(item.kind(),attackInterval);
        // Never retain two Dark Harvest trajectories for the same hand.
        // A new attack replaces the old one, even if attack speed changes mid-swing.
        if(item.kind()==TerrariaWhipMotion.Kind.DARK_HARVEST){
            ACTIVE.removeIf(a->a.owner.equals(player.getUUID()) && a.hand==hand
                    && a.motion.kind==TerrariaWhipMotion.Kind.DARK_HARVEST);
        }
        ACTIVE.add(new ActiveAttack(player,motion,hand,tick,durationTicks,item.definition()));
        player.serverLevel().gameEvent(player,GameEvent.ITEM_INTERACT_FINISH,player.getEyePosition());
        player.serverLevel().playSound(null,player.getX(),player.getY()+1.0,player.getZ(),
                ModSounds.WHIP_SWING.get(),SoundSource.PLAYERS,0.85F,
                item.definition().swingPitch());
        if(START_LOGGED.add(player.getUUID()))LOGGER.info("Better Whips Terraria attack received by server");
        TerrariaWhipNetwork.broadcast(player.serverLevel(),player,item.kind(),hand,seed,tick,aim,durationTicks);
    }

    public static void onServerTick(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        Iterator<ActiveAttack> iterator=ACTIVE.iterator();
        while(iterator.hasNext()){
            ActiveAttack attack=iterator.next();
            ServerPlayer player=attack.level.getServer().getPlayerList().getPlayer(attack.owner);
            long age=attack.level.getGameTime()-attack.started;
            TerrariaWhipMotion.Kind kind=attack.motion.kind;
            double firstFrame=TerrariaWhipTiming.frame(kind,attack.durationTicks,age);
            double lastFrame=Math.min(TerrariaWhipTiming.totalFrames(kind)-0.001D,
                    TerrariaWhipTiming.frame(kind,attack.durationTicks,age+1.0D));
            if(player==null||!player.isAlive()||player.serverLevel()!=attack.level
                    ||!TerrariaWhipTiming.active(kind,attack.durationTicks,age)){
                if(player!=null&&age>=0&&firstFrame>=TerrariaWhipTiming.totalFrames(kind)&&attack.damageHits==0
                        &&START_LOGGED.contains(player.getUUID())&&NO_HIT_LOGGED.add(player.getUUID())){
                    LOGGER.info("Better Whips Terraria attack ended without damage: contacts={}, accepted={}, blocked={}",
                            attack.nearContacts,attack.acceptedContacts,attack.blockedContacts);
                }
                iterator.remove();continue;
            }
            Vec3 origin=TerrariaWhipGeometryAnchor.trajectoryOrigin(player,attack.hand,1.0F,
                    attack.motion.kind,attack.motion.aim);
            List<Entity> candidates=WhipEntityTargeting.query(attack.level,player,
                    new AABB(origin,origin).inflate(TerrariaWhipMotion.POSSESSION_REACH+2.0D));
            candidates = candidates.stream().filter(entity -> !SummonFramework.isFriendly(player, entity)).toList();
            for(int lash=0;lash<attack.motion.count();lash++){
                Set<UUID> attemptedThisTick=new HashSet<>();
                double lashStart=kind==TerrariaWhipMotion.Kind.POSSESSION
                        ?TerrariaWhipMotion.POSSESSION_STARTS[lash]:0;
                if(lastFrame<lashStart)continue;
                // Traverse all motion frames 0..27 even when the entire swing is
                // compressed into a single MC tick. Swept segments handle movement
                // between successive samples, not just at their endpoints.
                int substeps=Math.min(MAX_COLLISION_SUBSTEPS,Math.max(MIN_COLLISION_SUBSTEPS,
                        (int)Math.ceil((lastFrame-firstFrame)/MAX_COLLISION_FRAME_STEP)));
                double frameStep=(lastFrame-firstFrame)/substeps;
                Vec3[] previous=TerrariaWhipGeometryAnchor.sampleAttached(
                        attack.motion,lash,firstFrame,player,attack.hand,1.0F);
                for(int sample=1;sample<=substeps;sample++){
                    double t=firstFrame+sample*frameStep;
                    Vec3[] points=TerrariaWhipGeometryAnchor.sampleAttached(
                            attack.motion,lash,t,player,attack.hand,1.0F);
                    if(points.length<2)continue;
                    if(!attack.cracked[lash]){
                        double localTick=t-(attack.motion.kind==TerrariaWhipMotion.Kind.POSSESSION
                                ?TerrariaWhipMotion.POSSESSION_STARTS[lash]:0);
                        if(localTick>=18.0D){
                            playCrack(attack,player,lash,points[points.length-1]);
                        }
                    }
                    for(Entity entity:candidates){
                        UUID key=WhipEntityTargeting.contactKey(entity);
                        if(attack.hit.get(lash).contains(key)||attemptedThisTick.contains(key))continue;
                        LivingEntity living=WhipEntityTargeting.livingParent(entity);
                        AABB bounds=entity.getBoundingBox().inflate(HIT_RADIUS);
                        Vec3 contact=contact(points,bounds);
                        if(contact==null&&previous.length>1)contact=contactSwept(previous,points,bounds);
                        if(contact==null)continue;
                        attack.nearContacts++;
                        if(!allowedByOriginalAim(player,attack.motion.aim,entity,contact))continue;
                        if(!TerrariaWhipTargeting.canAttackThroughBlocks(entity)
                                &&attack.level.clip(new ClipContext(player.getEyePosition(),contact,
                                ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,player)).getType()!=HitResult.Type.MISS){
                            attack.blockedContacts++;
                            continue;
                        }
                        if (SummonFramework.isFriendly(player, entity)) continue;
                        attack.acceptedContacts++;
                        TerrariaWhipDefinition definition=attack.definition;
                        float damage=(float)definition.damage().getAsDouble();
                        // Each lash owns its successful-hit count. Failed or
                        // friendly contacts do not consume penetration damage.
                        damage*=definition.penetrationMultiplier(attack.penetrations[lash]);
                        if(damage<=0.0F)continue;
                        Vec3 velocityBefore=living==null?null:living.getDeltaMovement();
                        // Neither Terraria whip should create immunity frames that
                        // suppress the owner's next minion strike.
                        var weapon=attack.weapon;
                        if(!WhipAttackCompat.canAttack(player,entity,weapon)){
                            attack.hit.get(lash).add(key);
                            continue;
                        }
                        attemptedThisTick.add(key);
                        boolean hurt=WhipAttackCompat.hurtAccepted(player,entity,weapon,damage,
                                amount -> TerrariaWhipDamage.hurtWithoutNewImmunity(entity,
                                        ModDamageTypes.terrariaWhipSummon(player),amount));
                        if(hurt){
                            if(living!=null && entity==living){
                                living.setDeltaMovement(velocityBefore);
                                double knockback=WhipHandUtil.externalCombatAttribute(player,weapon,net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_KNOCKBACK,definition.knockback(),0.0D);
                                living.knockback(knockback,player.getX()-living.getX(),player.getZ()-living.getZ());
                                living.hurtMarked=true;
                            }
                            definition.onWhipHit().accept(new TerrariaWhipDefinition.WhipHit(attack.level,player,living,
                                    contact,impactDirection(points,contact,attack.motion.aim)));
                            attack.hit.get(lash).add(key);
                            attack.penetrations[lash]++;
                            attack.damageHits++;
                            if(living!=null){
                                EnchantmentHelper.doPostHurtEffects(living,player);
                                TerrariaSummonMark.mark(attack.level,player,living,definition.mark());
                            }
                            if(!attack.cracked[lash])playCrack(attack,player,lash,contact);
                            if(HIT_LOGGED.add(player.getUUID()))LOGGER.info("Better Whips Terraria lash hit a target on server");
                        }
                    }
                    previous=points;
                }
            }
        }
        // Retire/sample the outgoing whip *before* accepting a queued attack.
        // A pending auto-repeat must not delete the last server collision sweep.
        Iterator<Map.Entry<PendingKey,PendingAttack>> pendingIterator=PENDING.entrySet().iterator();
        while(pendingIterator.hasNext()){
            Map.Entry<PendingKey,PendingAttack> entry=pendingIterator.next();
            PendingKey key=entry.getKey();
            ServerPlayer player=event.getServer().getPlayerList().getPlayer(key.owner());
            PendingAttack request=entry.getValue();
            if(player==null||!player.isAlive()||player.isSpectator()||player.isUsingItem()||
                    !(player.getItemInHand(key.hand()).getItem() instanceof TerrariaWhipItem item)||
                    WhipHandUtil.usableHand(player,item)!=key.hand()||
                    player.serverLevel().getGameTime()-request.received()>10){
                pendingIterator.remove();
                continue;
            }
            if(player.serverLevel().getGameTime()>=NEXT_START.getOrDefault(key,Long.MIN_VALUE)){
                pendingIterator.remove();
                startAccepted(player,key.hand(),item,request.seed());
            }
        }
    }

    /** Tangent of the closest whip segment to the actual hit position. */
    private static Vec3 impactDirection(Vec3[] points,Vec3 contact,Vec3 fallback){
        double nearest=Double.POSITIVE_INFINITY;
        Vec3 direction=fallback;
        for(int i=0;i<points.length-1;i++){
            Vec3 start=points[i];
            Vec3 segment=points[i+1].subtract(start);
            double lengthSq=segment.lengthSqr();
            if(lengthSq<1.0E-8D)continue;
            double t=Math.max(0.0D,Math.min(1.0D,contact.subtract(start).dot(segment)/lengthSq));
            double distanceSq=contact.distanceToSqr(start.add(segment.scale(t)));
            if(distanceSq<nearest){
                nearest=distanceSq;
                direction=segment.scale(1.0D/Math.sqrt(lengthSq));
            }
        }
        return direction.lengthSqr()>1.0E-8D?direction.normalize():new Vec3(0.0D,1.0D,0.0D);
    }

    private static boolean allowedByOriginalAim(ServerPlayer player,Vec3 initialAim,Entity entity,Vec3 contact){
        if(WhipEntityTargeting.isHostileType(entity))return true;
        Vec3 from=contact.subtract(player.getEyePosition());
        if(from.lengthSqr()<1.0E-8D)return true;
        return from.normalize().dot(initialAim)>=Math.cos(Math.toRadians(15.0D));
    }

    private static void playCrack(ActiveAttack attack,ServerPlayer player,int lash,Vec3 contact){
        if(attack.cracked[lash])return;
        attack.cracked[lash]=true;
        float volume=attack.motion.kind==TerrariaWhipMotion.Kind.POSSESSION?0.65F:0.95F;
        attack.level.gameEvent(player,GameEvent.ITEM_INTERACT_FINISH,contact);
        attack.level.playSound(null,contact.x,contact.y,contact.z,ModSounds.WHIP_CRACK.get(),
                SoundSource.PLAYERS,volume,0.96F+attack.level.random.nextFloat()*0.08F);
    }

    private static Vec3 contactSwept(Vec3[] previous,Vec3[] points,AABB bounds){
        int n=Math.min(previous.length,points.length);
        for(int i=0;i<n;i++){
            if(bounds.contains(previous[i]))return previous[i];
            if(bounds.contains(points[i]))return points[i];
            var hit=bounds.clip(previous[i],points[i]);
            if(hit.isPresent())return hit.get();
        }
        return null;
    }

    private static Vec3 contact(Vec3[] points,AABB bounds){
        for(int i=0;i<points.length-1;i++) {
            Vec3 a=points[i],b=points[i+1];
            if(bounds.contains(a))return a;
            var hit=bounds.clip(a,b);
            if(hit.isPresent())return hit.get();
        }
        return null;
    }
}

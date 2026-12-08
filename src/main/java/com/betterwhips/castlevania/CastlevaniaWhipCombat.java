package com.betterwhips.castlevania;

import com.betterwhips.summon.SummonFramework;
import com.betterwhips.item.WhipEntityTargeting;
import com.betterwhips.item.WhipHandUtil;
import com.betterwhips.network.CastlevaniaWhipNetwork;
import com.betterwhips.network.ForgePacketBridge;
import com.betterwhips.registry.ModSounds;
import com.betterwhips.registry.ModDamageTypes;
import com.betterwhips.client.mixin.LivingEntityHurtStateAccessor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.util.Mth;
import com.betterwhips.config.WhipDamageConfig;
import com.betterwhips.village.WhipmasterVillage;
import net.minecraft.world.damagesource.DamageSource;
import com.betterwhips.item.WhipAttackCompat;
import com.betterwhips.item.WhipEnchantmentCompat;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import java.util.*;

public final class CastlevaniaWhipCombat {
    private record Attack(ServerLevel level, UUID owner, InteractionHand hand, CastlevaniaWhipKind kind, Vec3 aim, long started, Set<UUID> hit) {}
    private record Held(ServerLevel level,InteractionHand hand,CastlevaniaWhipMotion.State motion) {}
    private static final Map<UUID,Attack> ACTIVE=new HashMap<>();
    private static final Map<UUID,Held> STATES=new HashMap<>();
    private record Free(ServerLevel level,InteractionHand hand,CastlevaniaWhipKind kind,Vec3 axis,Vec3 force,long tick) {}
    private static final Map<UUID,Free> FREE=new HashMap<>();
    private static final Map<UUID,Map<UUID,Long>> FREE_HITS=new HashMap<>();
    private static final double FREE_MIN_SPEED=CastlevaniaWhipKind.FREE_MIN_SPEED;
    private static final Map<UUID,Long> LAST_ATTACK=new HashMap<>();
    private static final Map<UUID,Long> LAST_FREE_VIBRATION=new HashMap<>();

    // Villagers are real actors, not fake players. The player and NPC use the same
    // motion solver, attack frames, swept contact, damage values and sounds.
    private static final class NpcHeld {
        final Villager owner;
        final ServerLevel level;
        final CastlevaniaWhipMotion.State motion = new CastlevaniaWhipMotion.State(CastlevaniaWhipKind.LEATHER);
        Attack attack;
        long next = Long.MIN_VALUE;
        long retreatUntil = Long.MIN_VALUE;
        long lastRetreatPlan = Long.MIN_VALUE;
        Vec3 danger;
        LivingEntity tacticalTarget;
        boolean pursuing;
        long spaceUntil = Long.MIN_VALUE;
        // Four actual movement ticks after the eight-tick attack. This is an AI
        // decision interval, not a change to the weapon's attack-speed formula.
        static final int MIN_RETREAT_TICKS = 4;
        NpcHeld(Villager owner, ServerLevel level) { this.owner=owner; this.level=level; }
    }
    private static final Map<UUID,NpcHeld> NPC = new HashMap<>();
    private static final UUID NPC_SLOW = UUID.fromString("b64bb5f7-3fb1-4ec4-b8cf-d30b73f34339");
    private static void slowNpc(Villager v, boolean active) {
        var attr=v.getAttribute(Attributes.MOVEMENT_SPEED);
        if(attr==null)return;
        boolean slow=active&&WhipDamageConfig.slowWhileUsingWhip();
        if(slow&&attr.getModifier(NPC_SLOW)==null)
            attr.addTransientModifier(new AttributeModifier(NPC_SLOW,"Whip attack movement",-.8,AttributeModifier.Operation.MULTIPLY_TOTAL));
        else if(!slow&&attr.getModifier(NPC_SLOW)!=null)attr.removeModifier(NPC_SLOW);
        if(slow)v.setSprinting(false);
    }
    private static boolean npcWeapon(Villager v) {
        return v.getMainHandItem().getItem() instanceof CastlevaniaWhipItem item && item.kind()==CastlevaniaWhipKind.LEATHER;
    }
    public static boolean npcActive(Villager v) {
        NpcHeld h=NPC.get(v.getUUID());
        return h!=null&&h.owner==v&&h.attack!=null&&v.level().getGameTime()-h.attack.started<CastlevaniaWhipMotion.DURATION;
    }
    public static boolean npcRetreating(Villager v) {
        NpcHeld h=NPC.get(v.getUUID());
        return h!=null&&h.owner==v&&!npcActive(v)&&v.level().getGameTime()<h.retreatUntil;
    }
    // A committed swing must finish even if vanilla changes activity or equipment.
    public static void maintainNpcAttack(Villager v) {
        if(!npcActive(v))return;
        if(v.isSleeping())v.stopSleeping();
        if(v.getTradingPlayer() instanceof ServerPlayer player)player.closeContainer();
        if(!npcWeapon(v)) {
            v.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,new net.minecraft.world.item.ItemStack(com.betterwhips.registry.ModItems.CASTLEVANIA_LEATHER.get()));
            v.setDropChance(net.minecraft.world.entity.EquipmentSlot.MAINHAND,0F);
        }
        lockNpcAttackMovement(v);
    }
    /** Called both before and after vanilla mob AI to prevent panic's move control
     * from walking forward while our attack is facing the enemy. */
    public static void lockNpcAttackMovement(Villager v) {
        NpcHeld h=NPC.get(v.getUUID());
        if(h==null||h.owner!=v||!npcActive(v))return;
        v.getNavigation().stop();
        v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        v.getBrain().eraseMemory(MemoryModuleType.PATH);
        v.getMoveControl().setWantedPosition(v.getX(),v.getY(),v.getZ(),0.0);
        v.setSpeed(0.0F);
        v.xxa=0.0F;v.zza=0.0F;
        v.setJumping(false);
        v.setSprinting(false);
        faceNpc(v,h.attack.aim);
    }
    public static boolean npcNeedsSpace(Villager v) {
        NpcHeld h=NPC.get(v.getUUID());
        return h!=null&&h.owner==v&&v.level().getGameTime()<h.spaceUntil;
    }
    public static void planNpcMovement(Villager v, LivingEntity target, boolean pursue) {
        NpcHeld h=NPC.get(v.getUUID());
        if(h==null||h.owner!=v||npcActive(v))return;
        if(h.tacticalTarget!=target||h.pursuing!=pursue)h.lastRetreatPlan=Long.MIN_VALUE;
        h.tacticalTarget=target;h.pursuing=pursue;
        if(pursue)h.spaceUntil=Long.MIN_VALUE;
        applyNpcMovement(v);
    }
    /** Reassert tactical navigation after vanilla brain has run, not during swings. */
    public static void applyNpcMovement(Villager v) {
        NpcHeld h=NPC.get(v.getUUID());
        if(h==null||h.owner!=v||npcActive(v)||v.isSleeping()||v.isTrading())return;
        LivingEntity target=h.tacticalTarget;
        if(target!=null&&(!target.isAlive()||target.level()!=v.level())){h.tacticalTarget=null;target=null;}
        if(target==null&&!npcRetreating(v))return;
        slowNpc(v,false);
        long now=v.level().getGameTime();
        if(target!=null)h.danger=target.position();
        if(h.danger==null)return;
        if(h.pursuing&&target!=null) {
            Vec3 goal=target.position();
            v.getBrain().eraseMemory(MemoryModuleType.NEAREST_HOSTILE);
            v.getBrain().setMemory(MemoryModuleType.WALK_TARGET,new WalkTarget(goal,0.8F,2));
            var path=v.getNavigation().getPath();
            if(h.lastRetreatPlan==Long.MIN_VALUE||now-h.lastRetreatPlan>=4||v.getNavigation().isDone()||path==null
                    ||!path.getTarget().closerThan(target.blockPosition(),3.0)) {
                h.lastRetreatPlan=now;
                v.getNavigation().moveTo(target,0.8);
            }
            followTacticalPath(v);
            return;
        }
        Vec3 away=v.position().subtract(h.danger).multiply(1,0,1);
        var path=v.getNavigation().getPath();
        // A path replaced by panic/other vanilla behavior is only reusable if it leads away.
        if(h.lastRetreatPlan!=Long.MIN_VALUE&&now-h.lastRetreatPlan<4&&!v.getNavigation().isDone()&&path!=null
                &&Vec3.atBottomCenterOf(path.getTarget()).subtract(v.position()).multiply(1,0,1).dot(away)>0) {
            followTacticalPath(v);return;
        }
        h.lastRetreatPlan=now;
        // Prefer escape positions that clear the whole nearby group, not just the
        // selected opponent. The actual navigation still respects terrain.
        var nearby=h.level.getEntitiesOfClass(LivingEntity.class,v.getBoundingBox().inflate(12),
                e->e!=v&&e.isAlive()&&!e.isSpectator()&&((WhipEntityTargeting.isHostileType(e)
                        &&!v.isAlliedTo(e)&&!e.isAlliedTo(v))||WhipmasterVillage.isRetaliationTarget(v,e)));
        Vec3 escape=null;double best=-Double.MAX_VALUE;
        for(int attempt=0;attempt<4;attempt++) {
            Vec3 candidate=DefaultRandomPos.getPosAway(v,8,4,h.danger);
            if(candidate==null||candidate.subtract(v.position()).multiply(1,0,1).dot(away)<=0)continue;
            double clearance=candidate.distanceToSqr(h.danger);
            for(LivingEntity enemy:nearby)clearance=Math.min(clearance,candidate.distanceToSqr(enemy.position()));
            if(clearance>best){best=clearance;escape=candidate;}
        }
        if(escape==null||escape.subtract(v.position()).multiply(1,0,1).dot(away)<=0){
            v.getNavigation().stop();
            v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            followTacticalPath(v);
            if(away.lengthSqr()>1e-8)faceNpc(v,away);
            return;
        }
        v.getBrain().setMemory(MemoryModuleType.WALK_TARGET,new WalkTarget(escape,0.8F,0));
        v.getNavigation().moveTo(escape.x,escape.y,escape.z,0.8);
        followTacticalPath(v);
        faceNpc(v,escape.subtract(v.position()).multiply(1,0,1));
    }
    private static void followTacticalPath(Villager v) {
        var path=v.getNavigation().getPath();
        if(path==null||path.isDone()) {
            v.getMoveControl().setWantedPosition(v.getX(),v.getY(),v.getZ(),0);
            v.setSpeed(0);v.xxa=0;v.zza=0;return;
        }
        Vec3 next=path.getNextEntityPos(v);
        v.getMoveControl().setWantedPosition(next.x,next.y,next.z,0.8);
    }
    public static void stopNpc(Villager v) {
        NpcHeld h=NPC.get(v.getUUID());if(h!=null&&h.owner==v)NPC.remove(v.getUUID());
        slowNpc(v,false);
    }
    private static void faceNpc(Villager v,Vec3 aim) {
        float yaw=(float)Math.toDegrees(Math.atan2(-aim.x,aim.z));
        float pitch=(float)-Math.toDegrees(Math.atan2(aim.y,Math.hypot(aim.x,aim.z)));
        v.setYRot(yaw);v.setYHeadRot(yaw);v.setYBodyRot(yaw);v.setXRot(Mth.clamp(pitch,-90F,90F));
    }
    public static void startNpc(Villager v,LivingEntity target) {
        if(!(v.level() instanceof ServerLevel level)||!v.isAlive()||!npcWeapon(v)||!WhipmasterVillage.isWhipmaster(v))return;
        long now=level.getGameTime();
        NpcHeld h=NPC.computeIfAbsent(v.getUUID(),id->new NpcHeld(v,level));
        if(h.owner!=v||h.level!=level){h=new NpcHeld(v,level);NPC.put(v.getUUID(),h);}
        if(now<h.next||npcActive(v)||npcRetreating(v))return;
        Vec3 aim=target.getBoundingBox().getCenter().subtract(v.getEyePosition()).normalize();
        if(aim.lengthSqr()<1e-8)aim=v.getLookAngle().normalize();
        faceNpc(v,aim);
        // Identical unmodified attack speed as the player's weapon, including the
        // animation-duration floor. Villagers have no native attack-speed attribute.
        h.next=now+WhipHandUtil.attackPeriodForSpeed(CastlevaniaWhipKind.LEATHER.attackSpeed(),CastlevaniaWhipMotion.DURATION);
        h.attack=new Attack(level,v.getUUID(),InteractionHand.MAIN_HAND,CastlevaniaWhipKind.LEATHER,aim,now,new HashSet<>());
        h.retreatUntil=Math.max(h.next,now+CastlevaniaWhipMotion.DURATION+NpcHeld.MIN_RETREAT_TICKS);
        h.lastRetreatPlan=Long.MIN_VALUE;
        h.tacticalTarget=target;h.pursuing=false;
        h.spaceUntil=target.getMobType()==MobType.UNDEAD ? now+CastlevaniaWhipMotion.DURATION+20 : Long.MIN_VALUE;
        h.danger=target.position();
        // Brake the old escape velocity once when entering the attack. Do not
        // suppress subsequent knockback, gravity or other external forces.
        Vec3 velocity=v.getDeltaMovement();
        v.setDeltaMovement(0,velocity.y,0);
        slowNpc(v,true);
        lockNpcAttackMovement(v);
        level.gameEvent(v,GameEvent.ITEM_INTERACT_FINISH,v.getEyePosition());
        level.playSound(null,v.getX(),v.getY(),v.getZ(),ModSounds.WHIP_SWING.get(),SoundSource.NEUTRAL,.8F,1F);
        var packet=new CastlevaniaWhipNetwork.NpcStarted(v.getId(),now,aim.x,aim.y,aim.z);
        for(ServerPlayer viewer:level.players())if(viewer.distanceToSqr(v)<128*128)ForgePacketBridge.sendToPlayer(viewer,packet);
    }
    public static void holdNpc(Villager v) {
        if(v.level() instanceof ServerLevel level&&npcWeapon(v)) {
            NpcHeld h=NPC.get(v.getUUID());
            if(h==null||h.owner!=v||h.level!=level)NPC.put(v.getUUID(),new NpcHeld(v,level));
        }
    }
    private static void tickNpcs() {
        for(NpcHeld h:new ArrayList<>(NPC.values())) {
            Villager v=h.owner;long now=h.level.getGameTime();
            if(!v.isAlive()||v.isRemoved()||v.level()!=h.level||h.level.getEntity(v.getUUID())!=v||!WhipmasterVillage.isWhipmaster(v)) {stopNpc(v);continue;}
            if(npcActive(v))maintainNpcAttack(v);
            else if(!npcWeapon(v)||v.isSleeping()||v.isTrading()) {stopNpc(v);continue;}
            Attack a=h.attack;
            if(a!=null&&now-a.started>=CastlevaniaWhipMotion.DURATION){h.attack=null;a=null;}
            slowNpc(v,a!=null);
            if(a!=null)lockNpcAttackMovement(v);
            h.motion.tick(h.level,v,InteractionHand.MAIN_HAND,a==null?Vec3.directionFromRotation(0,v.getYRot()):a.aim,a==null?Long.MIN_VALUE:a.started,now,a==null?7:24);
            if(a!=null)processStrike(a,v,h.motion,now);
        }
    }
    private static void processStrike(Attack a,LivingEntity owner,CastlevaniaWhipMotion.State motion,long now) {
        long age=now-a.started;
        if(age>=3&&age<=6){var frames=motion.attackFrames();if(frames!=null&&frames.length>0)hit(a,owner,frames,false);}
        if(age==CastlevaniaWhipMotion.HIT_TICK){
            var pose=motion.sample(1);
            if(pose!=null){Vec3 tip=pose.points()[pose.points().length-1];a.level.gameEvent(owner,GameEvent.ITEM_INTERACT_FINISH,tip);a.level.playSound(null,tip.x,tip.y,tip.z,ModSounds.WHIP_CRACK.get(),owner instanceof ServerPlayer?SoundSource.PLAYERS:SoundSource.NEUTRAL,.9F,1F);}
        }
    }

    private static void broadcastFree(ServerPlayer player,Free f,boolean active){
        var m=new CastlevaniaWhipNetwork.FreeInput(f.hand==InteractionHand.OFF_HAND,active,f.axis.x,f.axis.y,f.axis.z,f.force.x,f.force.y,f.force.z);
        var packet=new CastlevaniaWhipNetwork.FreeState(player.getId(),m);
        for(ServerPlayer viewer:player.serverLevel().players())if(viewer!=player&&viewer.distanceToSqr(player)<128*128)ForgePacketBridge.sendToPlayer(viewer,packet);
    }
    private static void stopFree(ServerPlayer player){
        Free old=FREE.remove(player.getUUID());if(old!=null)broadcastFree(player,old,false);
    }
    public static void freeInput(ServerPlayer player,CastlevaniaWhipNetwork.FreeInput m){
        UUID id=player.getUUID();
        if(!m.active()){stopFree(player);return;}
        InteractionHand hand=m.offhand()?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND;
        if(!player.isAlive()||player.isSpectator()||player.isUsingItem()||!(player.getItemInHand(hand).getItem() instanceof CastlevaniaWhipItem item)||WhipHandUtil.usableHand(player,item)!=hand){stopFree(player);return;}
        Vec3 axis=new Vec3(m.ax(),m.ay(),m.az()),force=new Vec3(m.fx(),m.fy(),m.fz());
        double a=axis.lengthSqr(),b=force.lengthSqr();
        if(!Double.isFinite(a)||!Double.isFinite(b)||a<.25||a>4||b>4)return;
        long now=player.serverLevel().getGameTime();Free old=FREE.get(id);
        if(old!=null&&old.level==player.serverLevel()&&old.tick==now)return;
        Free f=new Free(player.serverLevel(),hand,item.kind(),axis.normalize(),b>1?force.normalize():force,now);
        FREE.put(id,f);ACTIVE.remove(id);broadcastFree(player,f,true);
    }

    private CastlevaniaWhipCombat() {}

    public static void start(ServerPlayer player,InteractionHand hand) {
        if(!player.isAlive()||player.isSpectator()||player.isUsingItem()||!(player.getItemInHand(hand).getItem() instanceof CastlevaniaWhipItem item)||WhipHandUtil.usableHand(player,item)!=hand)return;
        ServerLevel level=player.serverLevel();
        long now=level.getGameTime();
        if(FREE.containsKey(player.getUUID()))return;
        Long last=LAST_ATTACK.get(player.getUUID());if(last!=null&&now>=last&&now-last<WhipHandUtil.attackPeriodTicks(player,item,CastlevaniaWhipMotion.DURATION))return;
        Attack previous=ACTIVE.get(player.getUUID());
        if(previous!=null&&previous.level==level&&now-previous.started<CastlevaniaWhipMotion.DURATION)return;
        Vec3 aim=player.getLookAngle().normalize();
        LAST_ATTACK.put(player.getUUID(),now);
        ACTIVE.put(player.getUUID(),new Attack(level,player.getUUID(),hand,item.kind(),aim,now,new HashSet<>()));
        WhipHandUtil.consumeAttackCooldown(player,hand,WhipHandUtil.attackPeriodTicks(player,item,CastlevaniaWhipMotion.DURATION));
        level.gameEvent(player,GameEvent.ITEM_INTERACT_FINISH,player.getEyePosition());
        level.playSound(null,player.getX(),player.getY(),player.getZ(),ModSounds.WHIP_SWING.get(),SoundSource.PLAYERS,.8F,1F);
        var packet=new CastlevaniaWhipNetwork.Started(player.getId(),item.kind().ordinal(),hand==InteractionHand.OFF_HAND,now,aim.x,aim.y,aim.z);
        for(ServerPlayer viewer:level.players())if(viewer.distanceToSqr(player)<128*128)ForgePacketBridge.sendToPlayer(viewer,packet);
    }

    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if(event.phase!=TickEvent.Phase.END)return;
        Set<UUID> seen=new HashSet<>();
        for(ServerPlayer player:event.getServer().getPlayerList().getPlayers()) {
            UUID id=player.getUUID();ServerLevel level=player.serverLevel();long now=level.getGameTime();
            InteractionHand hand=null;
            for(InteractionHand h:InteractionHand.values())if(player.getItemInHand(h).getItem() instanceof CastlevaniaWhipItem item&&WhipHandUtil.usableHand(player,item)==h){hand=h;break;}
            if(hand==null||!player.isAlive()||player.isSpectator()){ACTIVE.remove(id);stopFree(player);continue;}
            CastlevaniaWhipItem item=(CastlevaniaWhipItem)player.getItemInHand(hand).getItem();
            Held state=STATES.get(id);
            if(state==null||state.level!=level||state.hand!=hand||state.motion.kind()!=item.kind()){
                state=new Held(level,hand,new CastlevaniaWhipMotion.State(item.kind()));STATES.put(id,state);
            }
            seen.add(id);
            Attack a=ACTIVE.get(id);
            if(a!=null&&(a.level!=level||a.hand!=hand||a.kind!=item.kind()||now-a.started>=CastlevaniaWhipMotion.DURATION)){ACTIVE.remove(id);a=null;}
            Free f=FREE.get(id);
            if(f!=null&&(f.level!=level||f.hand!=hand||f.kind!=item.kind()||now-f.tick>5||player.isUsingItem())){stopFree(player);f=null;}
            state.motion.tick(level,player,hand,a==null?player.getLookAngle():a.aim,a==null?Long.MIN_VALUE:a.started,now,a==null&&f==null?7:24,f==null?null:f.axis,f==null||now-f.tick>1?Vec3.ZERO:f.force);
            if(f!=null){
                var history=FREE_HITS.computeIfAbsent(id,k->new HashMap<>());history.entrySet().removeIf(e->now-e.getValue()>=10);
                Set<UUID> hits=new HashSet<>(history.keySet());
                Attack sweep=new Attack(level,id,hand,item.kind(),f.axis,now,hits);
                var frames=state.motion.frames();
                if(frames!=null&&state.motion.continuousFrames()){
                    freeVibration(player,frames,now);
                    hit(sweep,player,frames,true);
                }
                for(UUID key:hits)history.putIfAbsent(key,now);
            }
            if(a!=null)processStrike(a,player,state.motion,now);
        }
        tickNpcs();
        STATES.keySet().retainAll(seen);ACTIVE.keySet().retainAll(seen);FREE.keySet().retainAll(seen);FREE_HITS.keySet().retainAll(seen);LAST_ATTACK.keySet().retainAll(seen);LAST_FREE_VIBRATION.keySet().retainAll(seen);
    }

    private static void freeVibration(ServerPlayer player,CastlevaniaWhipMotion.Pose[] frames,long now){
        if(frames.length<2)return;
        Long last=LAST_FREE_VIBRATION.get(player.getUUID());
        if(last!=null&&now>=last&&now-last<10)return;
        int n=frames.length-1;
        int lo=Math.max(0,n-Math.max(1,n/3));
        Vec3[] current=frames[n].points(),previous=frames[lo].points();
        double rate=20.0*n/(n-lo),speed=0;
        Vec3 position=null;
        for(int i=Math.max(1,(current.length-1)/2);i<current.length;i++){
            double v=current[i].distanceTo(previous[i])*rate;
            if(Double.isFinite(v)&&v>speed){speed=v;position=current[i];}
        }
        if(position!=null&&speed>=FREE_MIN_SPEED){
            LAST_FREE_VIBRATION.put(player.getUUID(),now);
            player.serverLevel().gameEvent(player,GameEvent.ITEM_INTERACT_FINISH,position);
        }
    }

    private static void hit(Attack a,LivingEntity owner,CastlevaniaWhipMotion.Pose[] frames,boolean free) {
        if(frames.length==0)return;
        Vec3 root=frames[frames.length-1].points()[0];
        Set<UUID> hit=a.hit;
        ServerPlayer player=owner instanceof ServerPlayer p?p:null;
        AABB bounds=new AABB(root,root).inflate(a.kind.length+1.5);
        List<Entity> targets=player!=null?WhipEntityTargeting.query(a.level,player,bounds):List.copyOf(a.level.getEntities(owner,bounds,e->{
            Entity parent=WhipEntityTargeting.logicalParent(e);
            return e.isAlive()&&!e.isRemoved()&&e.isPickable()&&parent.isAlive()&&!parent.isSpectator()
                    &&((owner instanceof Villager v&&WhipmasterVillage.isRetaliationTarget(v,parent))
                    ||(WhipEntityTargeting.isHostileType(e)&&!owner.isAlliedTo(parent)&&!parent.isAlliedTo(owner)))
                    &&(e instanceof net.minecraftforge.entity.PartEntity<?>||!WhipEntityTargeting.hasAttackableParts(e));
        }));
        for(Entity target:targets) {
            var living=WhipEntityTargeting.livingParent(target);
            if(player!=null&&SummonFramework.isFriendly(player,target))continue;
            UUID key=WhipEntityTargeting.contactKey(target);
            if(hit.contains(key))continue;
            AABB box=target.getBoundingBox().inflate(.25);
            boolean done=false;
            for(int j=0;j<frames.length&&!done;j++){
                Vec3[] points=frames[j].points();
                Vec3[] previous=j==0?points:frames[j-1].points();
                for(int i=1;i<points.length;i++) {
                    if(free&&j==0)continue;
                    Vec3 contact=contact(box,points[i-1],points[i]);
                    boolean swept=false;
                    if(contact==null&&j>0){contact=contact(box,previous[i],points[i]);swept=contact!=null;}
                    if(contact==null||(player!=null&&!WhipEntityTargeting.mayDamageAtContact(player,target,contact)))continue;
                    if(free&&!fastContact(frames,j,i,contact,swept))continue;
                    if(a.level.clip(new ClipContext(owner.getEyePosition(),contact,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,owner)).getType()!=HitResult.Type.MISS)continue;
                    var weapon=owner.getItemInHand(a.hand);
                    DamageSource source=player!=null?player.damageSources().playerAttack(player):owner.damageSources().mobAttack(owner);
                    float damage=living==null ? (player==null?a.kind.damage():WhipEnchantmentCompat.physicalDamage(player,weapon,a.kind.damage()))
                            : WhipEnchantmentCompat.modifyDamage(a.level,weapon,living,source,a.kind.damage());
                    if(free)damage*=.5F;
                    Vec3 motionBefore=living==null?Vec3.ZERO:living.getDeltaMovement();
                    float knockback=living==null?0.0F:WhipEnchantmentCompat.modifyKnockback(a.level,weapon,living,source,0.4F);
                    if(free)knockback*=0.25F;
                    if(player!=null?WhipAttackCompat.hurt(player,target,weapon,damage,amount -> hurt(target,living,source,amount)):hurt(target,living,source,damage)){
                        hit.add(key);
                        if(living!=null)WhipEnchantmentCompat.doPostAttackEffectsWithItemSource(a.level,living,source,weapon);
                        if(living!=null&&living.isAlive()&&living.getMobType()==MobType.UNDEAD){
                            hurt(target,living,ModDamageTypes.castlevaniaWhipMagic(owner),a.kind.undeadDamage(living.getMaxHealth())*(free?.5F:1F));
                        }
                        if(living!=null){
                            living.setDeltaMovement(motionBefore);
                            if(knockback>0.0F)living.knockback(knockback,owner.getX()-living.getX(),owner.getZ()-living.getZ());
                            living.hurtMarked=true;
                        }
                    }
                    done=true;break;
                }
            }
        }
    }
    private static boolean fastContact(CastlevaniaWhipMotion.Pose[] frames,int j,int i,Vec3 contact,boolean swept){
        Vec3[] points=frames[j].points();
        Vec3 edge=points[i].subtract(points[i-1]);
        double u=swept?1:Math.max(0,Math.min(1,contact.subtract(points[i-1]).dot(edge)/Math.max(1e-12,edge.lengthSqr())));
        double dt=.05/(frames.length-1);
        Vec3 current=points[i-1].lerp(points[i],u);
        Vec3[] previous=frames[j-1].points();
        if(current.distanceToSqr(previous[i-1].lerp(previous[i],u))<FREE_MIN_SPEED*FREE_MIN_SPEED*dt*dt)return false;
        int lo=Math.max(0,j-4),hi=Math.min(frames.length-1,j+3);
        Vec3[] a=frames[lo].points(),b=frames[hi].points();
        double limit=FREE_MIN_SPEED*dt*(hi-lo);
        return b[i-1].lerp(b[i],u).distanceToSqr(a[i-1].lerp(a[i],u))>=limit*limit;
    }
    private static boolean hurt(Entity target,LivingEntity living,DamageSource source,float amount){
        if(living==null)return target.hurt(source,amount);
        int previousFrames=living.invulnerableTime;
        LivingEntityHurtStateAccessor state=(LivingEntityHurtStateAccessor)living;
        float previousLastHurt=state.betterWhips$getLastHurt();
        try{
            living.invulnerableTime=0;
            return target.hurt(source,amount);
        }finally{
            living.invulnerableTime=previousFrames;
            state.betterWhips$setLastHurt(previousLastHurt);
        }
    }
    private static Vec3 contact(AABB box,Vec3 a,Vec3 b){return box.contains(a)?a:box.clip(a,b).orElse(null);}

    public static void onServerStopped(ServerStoppedEvent event){for(var h:NPC.values())slowNpc(h.owner,false);NPC.clear();ACTIVE.clear();STATES.clear();FREE.clear();FREE_HITS.clear();LAST_ATTACK.clear();LAST_FREE_VIBRATION.clear();}
}

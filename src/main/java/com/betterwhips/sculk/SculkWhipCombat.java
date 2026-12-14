package com.betterwhips.sculk;

import com.betterwhips.item.WhipHandUtil;
import com.betterwhips.item.WhipAttackCompat;
import com.betterwhips.item.WhipEntityTargeting;
import com.betterwhips.item.WhipDamageDebug;
import com.betterwhips.item.WhipEnchantmentCompat;
import com.betterwhips.registry.ModItems;
import com.betterwhips.registry.ModSounds;
import com.betterwhips.network.ForgePacketBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.gameevent.*;
import net.minecraft.world.level.gameevent.vibrations.VibrationSystem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.PlayLevelSoundEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import java.util.*;

public final class SculkWhipCombat {
    private static final Map<UUID,State> STATES=new HashMap<>();
    private static final long NEVER=-1000000;
    private static final int ACTIVE=40, COOLDOWN=10;
    private static boolean emittingFeedback;
    private SculkWhipCombat(){}
    private static InteractionHand hand(ServerPlayer p) {return WhipHandUtil.usableHand(p,ModItems.SCULK_WHIP.get());}
    private static boolean valid(ServerPlayer p){return p.isAlive()&&!p.isSpectator()&&!p.isSleeping()&&hand(p)!=null;}
    private static State state(ServerPlayer p,InteractionHand hand){
        State s=STATES.get(p.getUUID());
        if(s==null||s.player!=p||s.level!=p.serverLevel()||s.hand!=hand||(hand==InteractionHand.MAIN_HAND&&s.slot!=p.getInventory().selected)){
            if(s!=null)s.remove();s=new State(p,hand);STATES.put(p.getUUID(),s);
        }s.stack=p.getItemInHand(hand);return s;
    }
    public static void attack(ServerPlayer p,InteractionHand hand,long seed){
        if(!valid(p)||hand(p)!=hand)return;
        State s=state(p,hand);long t=s.level.getGameTime();
        if(!SculkWhipDamage.canUse(p.experienceLevel))return;

        if(s.ready(t))s.start(t,seed);
        else if(!s.queued){s.queued=true;s.queuedSeed=seed;s.queueExpires=t+Math.max(40,WhipHandUtil.attackPeriodTicks(p,ModItems.SCULK_WHIP.get(),1)+5);}
    }

    public static void onWorldSound(PlayLevelSoundEvent event){
        if(emittingFeedback||event.isCanceled()||!(event.getLevel() instanceof ServerLevel level)||event.getSound()==null||event.getNewVolume()<=0)return;
        Vec3 at;Entity source=null;
        if(event instanceof PlayLevelSoundEvent.AtEntity e){source=e.getEntity();at=source.position();}
        else if(event instanceof PlayLevelSoundEvent.AtPosition e){at=e.getPosition();source=SculkWhipSoundOrigin.current();}
        else return;
        for(State s:STATES.values())if(s.level==level&&valid(s.player)&&hand(s.player)==s.hand&&SculkWhipSoundOrigin.isExternal(s.player,source)&&s.sourcePosition().distanceToSqr(at)<=64)s.queueSound(source,at);
    }
    public static void socket(ServerPlayer p,InteractionHand h,Vec3 offset,Vec3 axis){
        if(valid(p)&&hand(p)==h)state(p,h).motion.captureSocket(offset,axis,p.serverLevel().getGameTime());
    }
    public static void onVanillaAttack(AttackEntityEvent event){
        if(!WhipAttackCompat.isWhipAttackEvent(event)&&event.getEntity().getMainHandItem().is(ModItems.SCULK_WHIP.get()))event.setCanceled(true);
    }
    public static void onTick(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        var live=new HashSet<UUID>();
        for(ServerPlayer p:event.getServer().getPlayerList().getPlayers()){
            if(!valid(p))continue;live.add(p.getUUID());state(p,hand(p)).tick();
        }
        var it=STATES.entrySet().iterator();while(it.hasNext()){var e=it.next();if(!live.contains(e.getKey())){e.getValue().remove();it.remove();}}
    }
    public static void onStop(ServerStoppedEvent event){for(State s:STATES.values())s.remove();STATES.clear();}
    private static final class State implements VibrationSystem {
        final ServerPlayer player;final ServerLevel level;final InteractionHand hand;ItemStack stack;final int slot;final SculkWhipMotion motion;final SculkWhipSolver solver;
        final VibrationSystem.Data data=new VibrationSystem.Data();
        final VibrationSystem.User user;
        final DynamicGameEventListener<VibrationSystem.Listener> listener;
        long soundDue=NEVER, soundQueued=NEVER, nativeCandidate=NEVER;
        Entity pendingSoundSource, nativeSource;
        Vec3 pendingSoundPosition, nativePosition;
        final Set<UUID> hit=new HashSet<>();int attackLevel;boolean queued;double xpDamageTotal;int xpCharged;long pulse=NEVER,soundedAttack=NEVER,queuedSeed,queueExpires;
        State(ServerPlayer p,InteractionHand h){
            player=p;level=p.serverLevel();hand=h;stack=p.getItemInHand(h);slot=p.getInventory().selected;motion=new SculkWhipMotion(p,h);solver=motion.solver;

            user=new VibrationSystem.User(){
                final PositionSource position=new EntityPositionSource(player,player.getEyeHeight()-.35f);
                @Override public int getListenerRadius(){return 8;}
                @Override public PositionSource getPositionSource(){return position;}
                @Override public boolean requiresAdjacentChunksToBeTicking(){return true;}
                @Override public boolean canTriggerAvoidVibration(){return true;}
                @Override public boolean canReceiveVibration(ServerLevel l,BlockPos pos,GameEvent event,GameEvent.Context context){
                    if(!listening(l)||event==GameEvent.SCULK_SENSOR_TENDRILS_CLICKING
                            ||VibrationSystem.getGameEventFrequency(event)<=0
                            ||!SculkWhipSoundOrigin.isExternal(player,context.sourceEntity()))return false;
                    nativeCandidate=l.getGameTime();nativeSource=context.sourceEntity();
                    nativePosition=Vec3.atCenterOf(pos);
                    return true;
                }
                @Override public void onReceiveVibration(ServerLevel l,BlockPos pos,GameEvent event,Entity source,Entity owner,float distance){

                    if(listening(l)&&SculkWhipSoundOrigin.isExternal(player,source))
                        activate(source!=null?source:owner);
                }
            };
            listener=new DynamicGameEventListener<>(new VibrationSystem.Listener(this));
            listener.add(level);
        }
        private boolean listening(ServerLevel l){
            return l==level&&player.serverLevel()==level&&valid(player)&&SculkWhipCombat.hand(player)==hand
                    &&player.getItemInHand(hand)==stack;
        }
        @Override public VibrationSystem.Data getVibrationData(){return data;}
        @Override public VibrationSystem.User getVibrationUser(){return user;}
        boolean ready(long now){
            int period=WhipHandUtil.attackPeriodTicks(player,ModItems.SCULK_WHIP.get(),1);
            return now-motion.attack>=Math.max(period,(int)Math.ceil(motion.duration()))&&WhipHandUtil.attackReady(player,hand);
        }
        void start(long now,long seed){
            queued=false;
            if(!SculkWhipDamage.canUse(player.experienceLevel))return;
            attackLevel=player.experienceLevel;xpDamageTotal=0;xpCharged=0;
            motion.begin(player,hand,now);motion.muscleSeed=seed>=now-100&&seed<=now+100?seed:now;
            hit.clear();
            WhipHandUtil.consumeAttackCooldown(player,hand,WhipHandUtil.attackPeriodTicks(player,ModItems.SCULK_WHIP.get(),1));
            if(!motion.thrust)player.swing(hand,true);
        }
        void remove(){queued=false;listener.remove(level);}
        Vec3 sourcePosition(){return player.getEyePosition().add(0,-.35,0);}
        void queueSound(Entity source,Vec3 at){
            long now=level.getGameTime();
            if(now-pulse<ACTIVE+COOLDOWN||soundDue!=NEVER)return;
            pendingSoundSource=source;pendingSoundPosition=at;soundQueued=now;soundDue=now+1;
        }
        void clearSound(){soundDue=NEVER;soundQueued=NEVER;pendingSoundSource=null;pendingSoundPosition=null;}
        void tickSound(long now){
            if(soundDue==NEVER)return;
            if(now-pulse<ACTIVE+COOLDOWN){clearSound();return;}

            if(Math.abs(nativeCandidate-soundQueued)<=1&&nativePosition!=null&&pendingSoundPosition!=null
                    &&Objects.equals(nativeSource,pendingSoundSource)&&nativePosition.distanceToSqr(pendingSoundPosition)<=4){
                soundDue=Math.max(soundDue,soundQueued+10);
            }
            if(now>=soundDue){Entity source=pendingSoundSource;clearSound();activate(source);}
        }
        void activate(Entity source){
            long now=level.getGameTime();if(now-pulse<ACTIVE+COOLDOWN)return;
            pulse=now;clearSound();Vec3 at=sourcePosition();

            level.gameEvent(GameEvent.SCULK_SENSOR_TENDRILS_CLICKING,at,GameEvent.Context.of(source));
            feedback(at,SoundEvents.SCULK_CLICKING);
        }
        void feedback(Vec3 at,net.minecraft.sounds.SoundEvent sound){

            boolean previous=emittingFeedback;emittingFeedback=true;
            try{level.playSound(null,at.x,at.y,at.z,sound,SoundSource.BLOCKS,1f,.8f+level.random.nextFloat()*.2f);}
            finally{emittingFeedback=previous;}
        }
        void tick(){
            long now=level.getGameTime();listener.move(level);VibrationSystem.Ticker.tick(level,data,user);tickSound(now);
            if(queued){if(now>queueExpires||!SculkWhipDamage.canUse(player.experienceLevel))queued=false;else if(ready(now))start(now,queuedSeed);}
            if(now-pulse==ACTIVE)feedback(sourcePosition(),SoundEvents.SCULK_CLICKING_STOP);
            if(!motion.thrust&&motion.attack!=NEVER&&soundedAttack!=motion.attack&&now-motion.attack>=motion.windup&&now-motion.attack<=motion.windup+SculkWhipMotion.STROKE){
                soundedAttack=motion.attack;SculkWhipSoundOrigin.withSource(player,()->level.playSound(null,player.getX(),player.getY(),player.getZ(),ModSounds.SCULK_WHIP_SWING.get(),SoundSource.PLAYERS,1f,1f));
            }
            boolean attacking=now-motion.attack<=motion.hitDuration()&&now>=motion.attack;

            List<Entity> candidates=attacking?WhipEntityTargeting.query(level,player,player.getBoundingBox().inflate(14)):List.of();
            motion.tick(player,hand,now,candidates.isEmpty()?null:old->damage(old,candidates));
            var packet=new SculkWhipNetwork.Snapshot(player.getId(),hand,now,pulse,motion.attack,motion.muscleSeed,(float)solver.length,motion.open,motion.sign,(float)motion.windup,motion.thrust,motion.thrustBlocked,motion.aim,solver.points.clone());

            for(ServerPlayer p:level.players())if(p==player||p.distanceToSqr(player)<64*64)ForgePacketBridge.sendToPlayer(p,packet);
        }
        record Strike(Entity target,Vec3 contact,Vec3 traceStart,double score,double speed){}
        void damage(Vec3[] old,List<Entity> candidates){
            int start=solver.first();List<Strike> strikes=new ArrayList<>();
            for(Entity e:candidates){
                UUID id=WhipEntityTargeting.contactKey(e);
                if(!WhipEntityTargeting.canContact(player,e)||hit.contains(id))continue;
                Strike best=null;
                for(int i=start;i<SculkWhipSolver.SEGMENTS;i++){
                    Vec3 a=solver.points[i],b=solver.points[i+1];
                    var collider=new SculkWhipSweep.SegmentProjectileCollider(i,old[i],old[i+1],a,b,.18);
                    double speed=collider.averageMaterialSpeed(SculkWhipSolver.DT);
                    if(speed<1)continue;
                    var contact=collider.findContact(e.getBoundingBox());if(contact==null)continue;
                    if(!WhipEntityTargeting.mayDamageAtContact(player,e,contact.contact())){continue;}
                    if(contact.traceStart().distanceToSqr(contact.contact())>1e-8&&level.clip(new ClipContext(contact.traceStart(),contact.contact(),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,player)).getType()==HitResult.Type.BLOCK){continue;}
                    if(best==null||contact.score()<best.score()||(Math.abs(contact.score()-best.score())<1e-7&&speed>best.speed()))best=new Strike(e,contact.contact(),contact.traceStart(),contact.score(),speed);
                }
                if(best!=null)strikes.add(best);
            }
            strikes.sort(Comparator.comparingDouble(Strike::score));
            for(Strike strike:strikes){
                Entity e=strike.target();UUID id=WhipEntityTargeting.contactKey(e);if(hit.contains(id))continue;
                float amount=SculkWhipDamage.melee(attackLevel);
                long pulseAge=level.getGameTime()-pulse;
                float sonic=SculkWhipDamage.sonic(attackLevel,pulseAge>=0&&pulseAge<ACTIVE);
                LivingEntity living=WhipEntityTargeting.livingParent(e);
                float before=living==null?0:living.getHealth()+living.getAbsorptionAmount();
                boolean aliveBefore=living!=null&&living.isAlive();
                float maxHealth=living==null?0:living.getMaxHealth();
                var source=player.damageSources().playerAttack(player);
                var sonicSource=player.damageSources().sonicBoom(player);

                float finalDamage=living!=null
                        ?WhipEnchantmentCompat.modifyDamage(level,stack,living,source,amount)
                        :WhipEnchantmentCompat.physicalDamage(player,stack,amount);
                boolean[] meleeLanded={false};
                boolean damaged=WhipAttackCompat.hurt(player,e,stack,finalDamage,physical->{
                    int framesBefore=living==null?0:living.invulnerableTime;
                    meleeLanded[0]=WhipEntityTargeting.hurtContact(e,source,physical);
                    if(sonic<=0||!e.isAlive()||(living!=null&&!living.isAlive()))return meleeLanded[0];
                    int framesAfterMelee=living==null?0:living.invulnerableTime;
                    Vec3 motionAfterMelee=living==null?Vec3.ZERO:living.getDeltaMovement();

                    boolean ownFrames=living!=null&&(meleeLanded[0]||framesAfterMelee>framesBefore);
                    if(ownFrames)living.invulnerableTime=0;
                    boolean sonicLanded;
                    try { sonicLanded=WhipEntityTargeting.hurtContact(e,sonicSource,sonic); }
                    finally {
                        if(ownFrames)living.invulnerableTime=Math.max(framesAfterMelee,living.invulnerableTime);

                        if(living!=null&&meleeLanded[0])living.setDeltaMovement(motionAfterMelee);
                    }
                    return meleeLanded[0]||sonicLanded;
                });
                if(meleeLanded[0]&&living!=null)WhipEnchantmentCompat.doPostAttackEffectsWithItemSource(level,living,source,stack);
                if(damaged){
                    hit.add(id);
                    if(living!=null){
                        living.knockback(WhipEnchantmentCompat.modifyKnockback(level,stack,living,source,SculkWhipDamage.BASE_KNOCKBACK)*SculkWhipDamage.FINAL_KNOCKBACK_MULTIPLIER,player.getX()-living.getX(),player.getZ()-living.getZ());living.hurtMarked=true;
                        float actual=Math.max(0,before-living.getHealth()-living.getAbsorptionAmount());WhipDamageDebug.record(player,actual);
                        if(actual>0){
                            xpDamageTotal+=actual;
                            int cost=SculkWhipDamage.experienceCost(xpDamageTotal);
                            if(cost>xpCharged)player.giveExperiencePoints(-(cost-xpCharged));
                            xpCharged=cost;
                        }
                        if(aliveBefore&&living.getHealth()<=0)player.giveExperiencePoints(SculkWhipDamage.killReward(maxHealth));
                    }
                    Vec3 contact=strike.contact();level.sendParticles(ParticleTypes.SCULK_SOUL,contact.x,contact.y,contact.z,5,.12,.12,.12,.015);
                    SculkWhipSoundOrigin.withSource(player,()->level.playSound(null,contact.x,contact.y,contact.z,SoundEvents.WARDEN_ATTACK_IMPACT,SoundSource.PLAYERS,3f,1f));
                }
            }
        }
    }
}

package com.betterwhips.relay;

import static com.betterwhips.config.RelayOption.*;

import com.betterwhips.item.*;
import com.betterwhips.network.ForgePacketBridge;
import com.betterwhips.registry.ModSounds;
import com.betterwhips.registry.ModEffects;
import net.minecraft.world.effect.MobEffectInstance;
import static com.betterwhips.terraria.TerrariaWhipDamage.hurtWithoutNewImmunity;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.*;
import net.minecraftforge.event.entity.player.*;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.registries.RegistryObject;
import java.util.*;
import static com.betterwhips.relay.RelayRules.*;
import static com.betterwhips.relay.RelayNet.*;

public final class RelayCombat {
    private static final Map<UUID,State> STATES=new HashMap<>();
    private static final Map<String,RegistryObject<SoundEvent>> AUDIO=new HashMap<>();
    public static void registerSounds(){
        for(String n:List.of("wind","impact","metal","stone","wood","death","rise","dark_loop","fade","ready",
                "charge","multi","single","smash","enter","exit_other","exit","realm_self","realm_target","mark","missile","respawn","heal","shield_loop","shatter","glass","foley",
                "vo_attackchampion","vo_attackminion","vo_basicattack","vo_death","vo_kill","vo_move","vo_movefirst","vo_movelong","vo_q","vo_r","vo_respawn","vo_w")){
            registerSound(n);
        }
        RelayVoice.register(RelayCombat::registerSound);
    }
    private static void registerSound(String n){
        String id="relay_"+n;
        AUDIO.put(n,ModSounds.SOUND_EVENTS.register(id,()->SoundEvent.createVariableRangeEvent(new ResourceLocation("better_whips",id))));
    }
    private static void playVoice(ServerPlayer player,String group,float volume,boolean privateAudio){
        String clip=RelayVoice.select(group,player.getMainHandItem());
        if(privateAudio)personal(player,clip,volume);
        else sound(player,clip,volume,1);
    }
    static void sound(Entity p,String id,float volume,float pitch){
        at(p,p.position().add(0,.8,0),id,volume,pitch);
    }
    public static SoundEvent audio(String id){return AUDIO.get(id).get();}
    static void personal(Entity e,String id,float volume){
        if(e instanceof ServerPlayer player&&!player.isRemoved())
            RelayDomain.scoped(player,()->player.playNotifySound(audio(id),SoundSource.PLAYERS,volume,1));
    }

    static void at(Entity source,Vec3 pos,String id,float volume,float pitch){
        if(!(source.level() instanceof ServerLevel level))return;
        var packet=new net.minecraft.network.protocol.game.ClientboundSoundPacket(
            net.minecraft.core.Holder.direct(audio(id)),SoundSource.PLAYERS,pos.x,pos.y,pos.z,volume,pitch,
            java.util.concurrent.ThreadLocalRandom.current().nextLong());
        double range=16*Math.max(1,volume);
        RelayDomain.scoped(source,()->{
            for(ServerPlayer listener:level.players())
                if(listener.distanceToSqr(pos)<range*range&&!RelayDomain.separated(source,listener))
                    listener.connection.send(packet);
        });
    }
    private static String material(LivingEntity target){
        if(target instanceof net.minecraft.world.entity.animal.IronGolem)return "metal";
        for(var piece:target.getArmorSlots()){
            if(piece.getItem() instanceof ArmorItem armor){
                var type=armor.getMaterial();
                if(type==ArmorMaterials.LEATHER)continue;
                if(type==ArmorMaterials.TURTLE)return "stone";
                return "metal";
            }
        }
        if(target instanceof net.minecraft.world.entity.decoration.ArmorStand)return "wood";
        if(target instanceof net.minecraft.world.entity.monster.Shulker)return "stone";
        return "impact";
    }
    private static final Set<UUID> REBOOT=new HashSet<>();
    static void voice(ServerPlayer player,String key,int delay){
        State s=state(player);
        long now=player.level().getGameTime();
        if(now<s.voiceUntil)return;
        s.voiceUntil=now+delay;
        playVoice(player,key,1.0f,false);
    }
    private static boolean chance(int oneIn){
        return java.util.concurrent.ThreadLocalRandom.current().nextInt(oneIn)==0;
    }
    private record Stroke(int kind,long start,int duration,ItemStack weapon,Vec3 aim,boolean groundCast,boolean reverse,Set<UUID> touched,Set<UUID> objects) {}
    private record Contact(Entity entity,Entity root,Vec3 at,Vec3 axis) {}
    private static final class State {
        long swing,started,lastRequest=-1,lastMeter=-1;
        boolean reverse,alert,grounded;
        long nextScan,voiceUntil,nextMove;
        boolean introduced;
        double travel;
        Vec3 lastPosition,qContact;
        void movement(ServerPlayer p,long now){
            Vec3 here=p.position(),prev=lastPosition;
            lastPosition=here;
            if(prev==null||stroke!=null||alert||RelayDomain.busy(p)||p.isPassenger()||!p.onGround()){
                travel=0;return;
            }
            double dist=here.subtract(prev).horizontalDistance();
            if(dist<.025||dist>1.5){travel=0;return;}
            travel+=dist;
            if(now<voiceUntil||now<nextMove||travel<(introduced?12:4))return;
            playVoice(p,!introduced?"movefirst":travel>=36?"movelong":"move",1.0f,true);
            introduced=true;nextMove=now+900;voiceUntil=now+140;travel=0;
        }
        void alert(ServerPlayer p,long now){
            if(now<nextScan)return;
            nextScan=now+5;
            boolean watching=false;
            for(var m:p.serverLevel().getEntitiesOfClass(Mob.class,p.getBoundingBox().inflate(48),
                  m->m.isAlive()&&m.distanceToSqr(p)<=48*48&&!m.isAlliedTo(p)&&!RelayDomain.separated(m,p))){
                var memory=net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET;
                if(m.getTarget()==p||m.getBrain().hasMemoryValue(memory)&&m.getBrain().getMemory(memory).orElse(null)==p){
                    watching=true;break;
                }
            }
            if(watching!=alert){alert=watching;effect(p,ALERT,0,alert?1:0);}
        }
        int parked=-1;
        int hits;
        boolean counted,boosted,showDarkness;
        void activate(ServerPlayer p){
            if(p.addEffect(new MobEffectInstance(ModEffects.DARKNESS_RISE.get(),DURATION.ticks(),0,false,false,true))){
                effect(p,DARKNESS,DURATION.ticks(),showDarkness?0:1);
                if(!showDarkness)sound(p,"rise",.84f,1);
                showDarkness=true;
            }
        }
        void stopDarkness(ServerPlayer p){
            if(showDarkness){effect(p,DARKNESS,0,0);if(p.isAlive())sound(p,"fade",.68f,1);}
            showDarkness=false;
        }

        boolean registerHit(ServerPlayer p){
            if(!counted){
                counted=true;
                boosted=p.hasEffect(ModEffects.DARKNESS_RISE.get());
                if(!boosted&&++hits==HITS.n()-1)personal(p,"ready",.52f);
                if(!boosted&&hits>=HITS.n()){
                    hits=0;
                    activate(p);
                }
            }
            return boosted&&p.hasEffect(ModEffects.DARKNESS_RISE.get());
        }
        float shield;
        ItemStack held;
        Stroke stroke;
        int delay(long until,long now){return (int)Math.max(0,until-now);}
        void sync(ServerPlayer p,long now){
            lastMeter=now;
            RelayStatus.mark(p,com.betterwhips.registry.ModEffects.BARRIER.get(),shield>0?delay(started+LIFE.ticks(),now):0);
            ForgePacketBridge.sendToPlayer(p,new Meter(now,RelayCharge.amount(p.getMainHandItem()),shield,limit(p.getMaxHealth()),
                delay(swing,now),RelayStatus.remain(p,Q),RelayStatus.remain(p,W),RelayStatus.remain(p,R),shield>0?delay(started+recast(),now):0,shield>0?delay(started+LIFE.ticks(),now):0,RelayPower.read(p,p.getMainHandItem())));
        }
        void energy(ServerPlayer p,float value,long now){
            if(p.isSpectator()||!p.isAlive()||shield>0||!Float.isFinite(value)||value<=0)return;
            select(p);
            RelayCharge.update(p.getMainHandItem(),p.getMaxHealth(),now,value,false);
        }
        void barrier(ServerPlayer p,long now){
            expire(p,now);
            if(shield>0){
                if(now-started<recast())return;
                float energy=shield;shield=0;
                p.heal(energy*HEALING.fraction());effect(p,HEAL,12,energy);sound(p,"heal",.85f,1);
            }else{
                if(RelayStatus.remain(p,W)>0)return;
                shield=RelayCharge.consume(p.getMainHandItem(),p.getMaxHealth(),now);
                if(shield<=0){sync(p,now);return;}
                parked=-1;started=now;RelayStatus.start(p,W,W_TIME.ticks());effect(p,BARRIER,LIFE.ticks(),shield);sound(p,"glass",.89f,1);
                sound(p,"foley",.42f,1);voice(p,"w",65);
            }
            sync(p,now);
        }
        void expire(ServerPlayer p,long now){
            if(shield>0&&now-started>=LIFE.ticks()){
                shield=0;sound(p,"shatter",.72f,1);effect(p,BREAK,10,0);sync(p,now);
            }
        }
        void end(ServerPlayer p){
            RelayStatus.mark(p,com.betterwhips.registry.ModEffects.BARRIER.get(),0);
            hits=0;counted=boosted=false;stopDarkness(p);
            p.removeEffect(ModEffects.DARKNESS_RISE.get());
            RelayCharge.clear(held);held=null;
            if(alert){alert=false;nextScan=0;effect(p,ALERT,0,0);}
            if(stroke!=null||shield>0)effect(p,STOP,0,0);
            lastPosition=null;travel=0;parked=-1;stroke=null;shield=0;reverse=false;
        }
        void select(ServerPlayer p){
            if(held==p.getMainHandItem())return;
            if(held!=null)end(p);
            if(RelayItem.held(p)&&p.isAlive()&&!p.isSpectator()){
                held=p.getMainHandItem();

                RelayCharge.clear(held);
            }
        }
        void tick(ServerPlayer p,long now){
            select(p);
            if(!RelayItem.held(p)||!p.isAlive()||p.isSpectator()){
                if(held!=null||stroke!=null||shield>0||parked>=0||alert)end(p);
                return;
            }
            if(showDarkness&&!p.hasEffect(ModEffects.DARKNESS_RISE.get()))stopDarkness(p);
            alert(p,now);movement(p,now);
            expire(p,now);
            RelayCharge.update(p.getMainHandItem(),p.getMaxHealth(),now,0,shield>0);
            if(stroke!=null){
                Stroke a=stroke;
                if(p.getMainHandItem()!=a.weapon||!p.isAlive()){stroke=null;parked=-1;effect(p,STOP,0,0);}
                else{
                    int time=(int)(now-a.start),contact=a.kind==Q?a.duration/2:Math.round(a.duration*.6f);
                    if(a.kind!=Q&&time==Math.max(1,contact-Math.min(4,a.duration/4))){
                        sound(p,"wind",.90f,1);
                        if(chance(4))voice(p,"basicattack",38);
                    }
                    if(a.kind==Q){
                        if(!grounded&&time>=contact&&time<=Math.round(a.duration*RelayPlunge.END))
                            grounded=strike(p,a,time);
                    }else if(RelayMotion.clock(time,a.duration,false)>=SWEEP_START&&RelayMotion.clock(time-1,a.duration,false)<sweepEnd(a))strike(p,a,time);
                    if(time>=a.duration)stroke=null;
                }
            }
            if(now-lastMeter>=(shield>0?2:6))sync(p,now);
        }
    }
    static void effect(ServerPlayer p,int kind,int ticks,float value){
        send(p.serverLevel(),new Frame(kind,p.getId(),-1,p.level().getGameTime(),p.getEyePosition(),p.getLookAngle(),ticks,value));
    }
    private static State state(ServerPlayer p){return STATES.computeIfAbsent(p.getUUID(),id->new State());}
    public static void use(ServerPlayer p,int action){
        if(!RelayItem.held(p)||p.isSpectator()||!p.isAlive()||p.isSleeping()||p.isRemoved()||action<0||action>R)return;
        long now=p.level().getGameTime(); State s=state(p);s.select(p);
        if(s.lastRequest==now&&action!=W)return;
        s.lastRequest=now;
        if(action==W){s.barrier(p,now);return;}
        if(s.stroke!=null&&now>=s.stroke.start+s.stroke.duration)s.stroke=null;
        if(s.stroke!=null||p.isUsingItem())return;
        if(action==R){
            if(RelayStatus.remain(p,R)>0||now<s.swing||RelayDomain.busy(p))return;
            Vec3 start=p.getEyePosition(),end=clip(p,start,p.getLookAngle(),RANGE.n());
            var hit=candidates(p,start,end,.18*SIZE,false).stream().min(Comparator.comparingDouble(c->start.distanceToSqr(c.at)));
            if(hit.isEmpty()||!WhipAttackCompat.canAttack(p,hit.get().entity,p.getMainHandItem())||!RelayDomain.cast(p,(LivingEntity)hit.get().root)){
                p.displayClientMessage(Component.translatable("message.better_whips.relay.target"),true);return;
            }
            s.parked=-1;s.swing=Math.max(s.swing,now+CAST);s.sync(p,now);return;
        }
        if(now<s.swing||action==Q&&RelayStatus.remain(p,Q)>0)return;
        boolean slam=action==Q;
        int span=slam?20:period(p.getAttributeValue(Attributes.ATTACK_SPEED));
        if(slam)RelayStatus.start(p,Q,Q_TIME.ticks());
        s.swing=now+span;
        Vec3 aim=slam?RelayPlunge.aim(p):RelayPlunge.view(p,1);
        s.qContact=null;s.grounded=false;s.counted=s.boosted=false;
        s.stroke=new Stroke(action,now,span,p.getMainHandItem(),aim,slam&&RelayPlunge.grounded(p),s.reverse,new HashSet<>(),new HashSet<>());
        if(!slam)s.reverse=!s.reverse;
        WhipHandUtil.consumeAttackCooldown(p,InteractionHand.MAIN_HAND,span);
        int kind=slam?Q:s.stroke.reverse?BACK:SWING;
        s.parked=slam?-1:kind;
        send(p.serverLevel(),new Frame(kind,p.getId(),s.stroke.groundCast?-2:-1,now,p.getEyePosition(),aim,span,RelayDomain.empowered(p)?1:0));
        if(slam){sound(p,"charge",.95f,1);voice(p,"q",36);}
        s.sync(p,now);
    }
    @SubscribeEvent public static void showGrip(PlayerEvent.StartTracking event){
        if(!(event.getEntity() instanceof ServerPlayer viewer)||!(event.getTarget() instanceof ServerPlayer wielder)||!RelayItem.held(wielder))return;
        State s=STATES.get(wielder.getUUID());
        if(s==null)return;
        long now=wielder.level().getGameTime();
        if(RelayDomain.separated(wielder,viewer))return;
        var active=wielder.getEffect(ModEffects.DARKNESS_RISE.get());
        if(active!=null)ForgePacketBridge.sendToPlayer(viewer,new Frame(DARKNESS,wielder.getId(),-1,now,
            wielder.position(),Vec3.ZERO,active.getDuration(),0));
        if(s.shield>0&&s.started+LIFE.ticks()>now)ForgePacketBridge.sendToPlayer(viewer,
            new Frame(BARRIER,wielder.getId(),-1,s.started,wielder.position(),Vec3.ZERO,LIFE.ticks(),s.shield));
        if(s.alert)ForgePacketBridge.sendToPlayer(viewer,new Frame(ALERT,wielder.getId(),-1,now,wielder.position(),Vec3.ZERO,0,1));
        if(s.parked<0)return;
        ForgePacketBridge.sendToPlayer(viewer,new Frame(PARK,wielder.getId(),-1,now,wielder.position(),wielder.getLookAngle(),0,s.parked));
    }
    static Vec3 clip(ServerPlayer p,Vec3 from,Vec3 dir,double length){
        Vec3 to=from.add(dir.scale(length));
        return p.level().clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p)).getLocation();
    }
    private static boolean eligible(ServerPlayer p,Entity t){
        if(t==p||!t.isAlive()||t.isRemoved()||t.isSpectator()||p.isAlliedTo(t)||t.isAlliedTo(p)
                ||RelayDomain.separated(p,t))return false;
        if(t instanceof LivingEntity l)return !l.isDeadOrDying()
                &&(!(t instanceof Player user)||!user.isCreative()&&p.canHarmPlayer(user));
        return !p.isPassengerOfSameVehicle(t);
    }

    private static boolean aimed(ServerPlayer p,Entity body,Vec3 pt){
        if(WhipEntityTargeting.mayDamageAtContact(p,body,pt))return true;
        if(WhipEntityTargeting.livingParent(body)!=null)return false;
        Vec3 eye=p.getEyePosition();
        return body.getBoundingBox().contains(eye)||body.getBoundingBox().clip(eye,eye.add(p.getLookAngle().scale(REACH))).isPresent();
    }
    private static List<Contact> candidates(ServerPlayer p,Vec3 from,Vec3 end,double radius,boolean wide){
        Map<UUID,Contact> hits=new LinkedHashMap<>();
        for(Entity body:WhipEntityTargeting.query(p.serverLevel(),p,new AABB(from,end).inflate(radius+SIZE))){
            Entity t=WhipEntityTargeting.logicalParent(body);
            if((!wide&&!(t instanceof LivingEntity))||!eligible(p,t))continue;
            AABB b=body.getBoundingBox();
            Vec3 pt=wide?RelayPlunge.contact(b,from,end):null;
            if(!wide)for(int sample=0;sample<=16;sample++){
                double u=sample/16.;
                Vec3 mid=from.lerp(end,u);
                double r=radius;
                if(b.inflate(r,Math.max(.18*SIZE,r*.78),r).contains(mid)){
                    pt=new Vec3(Math.max(b.minX,Math.min(mid.x,b.maxX)),Math.max(b.minY,Math.min(mid.y,b.maxY)),Math.max(b.minZ,Math.min(mid.z,b.maxZ)));
                    break;
                }
            }
            if(pt==null||!aimed(p,body,pt))continue;
            Vec3 path=pt.subtract(from);
            if(clip(p,from,path.normalize(),path.length()).distanceToSqr(pt)>.0064)continue;
            hits.putIfAbsent(t.getUUID(),new Contact(body,t,pt,end.subtract(from).normalize()));
        }
        return new ArrayList<>(hits.values());
    }

    private static double sweepEnd(Stroke a){return .665;}
    private static final double SWEEP_START=.534;
    private static List<Contact> sweep(ServerPlayer p, Stroke a, int time, Vec3 eye,Vec3 dir){
        double lo=Math.max(SWEEP_START,RelayMotion.clock(time-1,a.duration,false));
        double hi=Math.min(sweepEnd(a),RelayMotion.clock(time,a.duration,false));
        var result=new ArrayList<Contact>();
        if(hi<lo)return result;
        var targets=WhipEntityTargeting.query(p.serverLevel(),p,new AABB(eye,eye).inflate(REACH+1));
        if(targets.isEmpty())return result;
        int count=Math.max(1,(int)Math.ceil((hi-lo)*240));
        int handed=p.getMainArm()==HumanoidArm.RIGHT?1:-1;
        Set<UUID> found=new HashSet<>();
        for(int k=0;k<=count;k++){
            var pose=new RelayMotion(lo+(hi-lo)*k/count,false,a.reverse,handed,false,RelayDomain.empowered(p));
            Vec3 prev=pose.point(eye,dir,0);
            for(int segment=1;segment<=5;segment++){
                Vec3 end=pose.point(eye,dir,segment*.81);
                for(Entity body:targets){
                    Entity t=WhipEntityTargeting.logicalParent(body);
                    if(found.contains(t.getUUID())||a.touched.contains(t.getUUID())||a.objects.contains(t.getUUID())||!eligible(p,t))continue;
                    AABB b=body.getBoundingBox();
                    double width=(segment==5?.44:.31)*SIZE;
                    AABB reach=b.inflate(width,.54*SIZE,width);
                    Vec3 mid=reach.contains(prev)?prev:reach.clip(prev,end).orElse(null);
                    if(mid==null)continue;
                    Vec3 pt=new Vec3(Math.max(b.minX,Math.min(mid.x,b.maxX)),Math.max(b.minY,Math.min(mid.y,b.maxY)),Math.max(b.minZ,Math.min(mid.z,b.maxZ)));
                    Vec3 path=pt.subtract(eye);
                    if(path.lengthSqr()>REACH*REACH||!aimed(p,body,pt)
                            ||clip(p,eye,path.normalize(),path.length()).distanceToSqr(pt)>.0064)continue;
                    found.add(t.getUUID());result.add(new Contact(body,t,pt,end.subtract(prev).normalize()));
                }
                prev=end;
            }
        }
        return result;
    }
    private static boolean strike(ServerPlayer p,Stroke a,int time){
        boolean slam=a.kind==Q;
        Vec3 start=slam?RelayPlunge.pivot(p):p.getEyePosition(),dir=slam?(a.groundCast?RelayPlunge.groundAim(p,a.aim):a.aim):RelayPlunge.view(p,1);
        ItemStack weapon=a.weapon;
        List<Contact> hits;
        Vec3 block=null,lastPoint=null;
        int surface=-1;
        if(slam){

            var arc=RelayPlunge.sweep(time,a.duration);
            int steps=arc.steps();
            Map<UUID,Contact> group=new LinkedHashMap<>();
            Vec3 end=null;
            for(int i=1;i<=steps;i++){
                var hit=RelayPlunge.cast(p,dir,arc.angle(i));
                lastPoint=hit.getLocation();
                boolean solid=hit.getType()==HitResult.Type.BLOCK;
                if(end==null||end.distanceToSqr(hit.getLocation())>1||i==steps||solid){
                    end=hit.getLocation();
                    for(Contact c:candidates(p,start,end,Q_HALF_WIDTH,true))
                        if(!a.touched.contains(c.root.getUUID())&&!a.objects.contains(c.root.getUUID()))group.putIfAbsent(c.root.getUUID(),c);
                }
                if(solid){block=hit.getLocation();surface=-2-hit.getDirection().get3DDataValue();break;}
            }
            hits=new ArrayList<>(group.values());
        }else hits=sweep(p,a,time,start,dir);
        hits.removeIf(c->!WhipAttackCompat.canAttack(p,c.entity,weapon));
        boolean enchants=WhipEnchantmentCompat.enchantmentsEnabled(weapon);
        float attack=(float)p.getAttributeValue(Attributes.ATTACK_DAMAGE);
        float baseAttack=(float)Attributes.ATTACK_DAMAGE.sanitizeValue(com.betterwhips.config.WhipDamageConfig.relayDamage());
        var knock=p.getAttribute(Attributes.ATTACK_KNOCKBACK);
        double force=impulse(knock==null?0:knock.getValue(),enchants?EnchantmentHelper.getKnockbackBonus(p):0);
        int count=a.touched.size();
        for(Contact c:hits)if(c.root instanceof LivingEntity)count++;
        boolean lone=slam&&count==1;
        ServerLevel level=p.serverLevel();
        boolean empowered=RelayDomain.empowered(p);
        State current=state(p);

        for(Contact c:hits){
            if(!p.isAlive()||p.isRemoved()||current.stroke!=a)break;
            if(!eligible(p,c.root))continue;
            if(!(c.root instanceof LivingEntity victim)){

                if(!a.objects.add(c.root.getUUID()))continue;
                var physical=p.damageSources().playerAttack(p);
                float raw=damage(attack,slam,2,0,baseAttack);
                if(WhipAttackCompat.hurtAccepted(p,c.entity,weapon,raw,v->c.entity.hurt(physical,v))){
                    send(level,new Frame(HIT,p.getId(),c.root.getId(),level.getGameTime(),c.at,c.axis,slam?15:a.reverse?11:10,(empowered?-1:1)*(slam?1.45f:1f)));
                    at(p,c.at,"impact",.68f,1);
                    if(slam&&current.qContact==null)current.qContact=c.at;
                }
                continue;
            }
            float bonus=enchants?EnchantmentHelper.getDamageBonus(weapon,victim.getMobType()):0;
            float amount=damage(attack,slam,count,bonus,baseAttack);
            if(enchants&&!slam&&!a.touched.isEmpty())amount+=attack*EnchantmentHelper.getSweepingDamageRatio(p);
            var source=p.damageSources().playerAttack(p);
            Vec3 incoming=victim.getDeltaMovement();
            float before=victim.getHealth(),absorption=victim.getAbsorptionAmount();
            if(!WhipAttackCompat.hurtAccepted(p,c.entity,weapon,amount,v->WhipEntityTargeting.hurtContact(c.entity,source,v)))continue;

            float lost=Math.min(before,Math.max(0,before-victim.getHealth()));
            boolean boosted=(lost>0||victim.getAbsorptionAmount()<absorption)&&p.isAlive()
                &&current.stroke==a&&p.getMainHandItem()==weapon&&current.registerHit(p);
            float magic=bonusMagic(lost,slam);
            if(magic>0&&victim.isAlive()&&!victim.isRemoved()){
                Vec3 velocity=victim.getDeltaMovement();
                hurtWithoutNewImmunity(
                    c.entity,p.damageSources().indirectMagic(p,p),magic);
                victim.setDeltaMovement(velocity);
            }
            if(boosted&&victim.isAlive()&&!victim.isRemoved()){

                Vec3 velocity=victim.getDeltaMovement();
                float prior=victim.getHealth();
                try{
                    if(hurtWithoutNewImmunity(c.entity,source,darknessMelee(before))){
                        float extra=darknessMagic(Math.min(prior,prior-victim.getHealth()));
                        if(extra>0&&victim.isAlive()&&!victim.isRemoved())
                            hurtWithoutNewImmunity(c.entity,p.damageSources().indirectMagic(p,p),extra);
                    }
                }finally{victim.setDeltaMovement(velocity);}
            }
            a.touched.add(victim.getUUID());
            int fire=enchants?weapon.getEnchantmentLevel(net.minecraft.world.item.enchantment.Enchantments.FIRE_ASPECT):0;
            if(fire>0)victim.setSecondsOnFire(fire*4);

            Vec3 axis=c.axis.lengthSqr()>.0001?c.axis:dir;
            victim.setDeltaMovement(afterImpact(incoming,axis,force));
            victim.hurtMarked=true;
            EnchantmentHelper.doPostHurtEffects(victim,p);
            if(enchants)EnchantmentHelper.doPostDamageEffects(p,victim);
            Vec3 hitDir=slam?c.at.subtract(start).normalize():dir;
            send(level,new Frame(HIT,p.getId(),victim.getId(),level.getGameTime(),c.at,hitDir,slam?15:a.reverse?11:10,(empowered?-1:1)*(lone?2f:slam?1.45f:1f)));
            if(slam){
                if(current.qContact==null)current.qContact=c.at;
            }else if(a.touched.size()<=3){
                at(p,c.at,material(victim),a.touched.size()==1?.9f:.44f,1);
                if(a.touched.size()==1&&victim.isAlive()&&chance(5))
                    voice(p,victim instanceof Player?"attackchampion":"attackminion",80);
            }
        }
        if(block!=null){
            boolean connected=!a.touched.isEmpty();
            send(level,new Frame(SLAM,p.getId(),surface,level.getGameTime(),block,block.subtract(start),18,
                (empowered?-1:1)*(!connected?.75f:a.touched.size()==1?1.35f:1f)));
        }

        int n=a.touched.size();
        String outcome=slam?RelayRules.slamCue(n,block!=null,time,a.duration):null;
        if(outcome!=null){
            Vec3 pos=n>0?current.qContact:block!=null?block:lastPoint;
            at(p,pos,outcome,n==0?.82f:1.16f,1);
        }
        return block!=null;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void hurt(LivingHurtEvent e){
        if(e.getEntity() instanceof ServerPlayer p&&RelayItem.held(p)&&!e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY))
            state(p).energy(p,e.getAmount()*TAKEN.fraction(),p.level().getGameTime());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void damageTaken(LivingDamageEvent e){
        if(e.getEntity().level().isClientSide||e.getAmount()<=0)return;
        if(e.getEntity() instanceof ServerPlayer p&&RelayItem.held(p)&&!e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)){
            State s=state(p);
            s.expire(p,p.level().getGameTime());
            if(s.shield>0){
                float used=Math.min(s.shield,e.getAmount());s.shield-=used;e.setAmount(e.getAmount()-used);
                effect(p,s.shield>0?PARRY:BREAK,10,used);
                if(s.shield<=0)sound(p,"shatter",.8f,1);
                s.sync(p,p.level().getGameTime());
            }
        }
        if(e.getAmount()>0&&e.getSource().getEntity() instanceof ServerPlayer p&&p!=e.getEntity()
            &&p.isAlive()&&RelayItem.held(p)&&!p.isSpectator()){
            State s=state(p);
            s.energy(p,DEALT.fraction()*Math.min(e.getAmount(),e.getEntity().getHealth()),p.level().getGameTime());
            var active=p.getEffect(ModEffects.DARKNESS_RISE.get());
            if(active!=null&&active.getDuration()<DURATION.ticks())s.activate(p);
        }
    }
    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent e){
        if(e.phase!=TickEvent.Phase.END||!(e.player instanceof ServerPlayer p))return;
        RelayStatus.tick(p);
        State s=RelayItem.held(p)?state(p):STATES.get(p.getUUID());
        if(s==null)return;
        if(RelayItem.held(p)&&p.isUsingItem()&&p.getUsedItemHand()==InteractionHand.OFF_HAND)p.stopUsingItem();
        s.tick(p,p.level().getGameTime());
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void attack(AttackEntityEvent e){
        if((RelayItem.held(e.getEntity())&&!WhipAttackCompat.isWhipAttackEvent(e))||RelayDomain.separated(e.getEntity(),e.getTarget()))e.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void interact(PlayerInteractEvent e){
        if(!e.isCancelable())return;
        Player p=e.getEntity();
        if(RelayItem.held(p)&&(e.getHand()==InteractionHand.OFF_HAND||e instanceof PlayerInteractEvent.LeftClickBlock)
                ||e instanceof PlayerInteractEvent.EntityInteract x&&RelayDomain.separated(p,x.getTarget())
                ||e instanceof PlayerInteractEvent.EntityInteractSpecific x&&RelayDomain.separated(p,x.getTarget())){
            e.setCancellationResult(InteractionResult.FAIL);e.setCanceled(true);
        }
    }
    @SubscribeEvent public static void totem(LivingUseTotemEvent e){
        if(e.getHandHolding()==InteractionHand.OFF_HAND&&RelayItem.held(e.getEntity()))e.setCanceled(true);
    }
    @SubscribeEvent public static void discarded(net.minecraftforge.event.entity.item.ItemTossEvent e){
        if(!e.getPlayer().level().isClientSide&&e.getEntity().getItem().getItem() instanceof RelayItem)
            RelayCharge.clear(e.getEntity().getItem());
    }
    @SubscribeEvent public static void equipment(LivingEquipmentChangeEvent e){
        if(e.getEntity() instanceof ServerPlayer p&&e.getSlot()==EquipmentSlot.MAINHAND&&e.getFrom().getItem() instanceof RelayItem&&!RelayItem.held(p)){
            State s=STATES.get(p.getUUID());
            if(s!=null)s.end(p);
        }
    }
    @SubscribeEvent public static void exit(PlayerEvent.PlayerLoggedOutEvent e){if(e.getEntity() instanceof ServerPlayer p){
        REBOOT.remove(p.getUUID());
        State s=STATES.remove(p.getUUID());if(s!=null)s.end(p);
    }}
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent e){
        if(e.getEntity() instanceof ServerPlayer p&&!e.isEndConquered()&&REBOOT.remove(p.getUUID())){
            personal(p,"respawn",.75f);playVoice(p,"respawn",1.0f,true);
            state(p).voiceUntil=p.level().getGameTime()+140;
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void death(LivingDeathEvent e){
        if(e.getSource().getEntity() instanceof ServerPlayer killer&&killer!=e.getEntity()&&RelayItem.held(killer)){
            State state=STATES.get(killer.getUUID());
            if(state!=null&&state.stroke!=null)voice(killer,"kill",100);
        }
        if(e.getEntity() instanceof ServerPlayer p){
            if(RelayItem.held(p)){
                REBOOT.add(p.getUUID());sound(p,"death",.84f,1);playVoice(p,"death",1.0f,false);
            }
            State s=STATES.remove(p.getUUID());if(s!=null)s.end(p);
        }
    }
    @SubscribeEvent public static void stop(ServerStoppingEvent e){STATES.clear();REBOOT.clear();}
}

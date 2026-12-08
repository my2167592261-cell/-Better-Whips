package com.betterwhips.item;

import com.betterwhips.summon.SummonFramework;
import com.betterwhips.config.WhipDamageConfig;
import com.betterwhips.network.SeaRippleWhipNetwork;
import com.betterwhips.network.SeaRippleWhipNetwork.*;
import com.betterwhips.physics.SeaRippleWhipMotion;
import com.betterwhips.physics.SeaRippleWhipMotion.Stroke;
import com.betterwhips.registry.ModItems;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import java.util.*;
import static com.betterwhips.physics.SeaRippleWhipTuning.*;
import static com.betterwhips.network.SeaRippleWhipNetwork.ATTACK;
import static com.betterwhips.network.SeaRippleWhipNetwork.BLADE;

public final class SeaRippleWhipCombat {
    private static final Map<UUID,State> STATES=new HashMap<>();
    private static final java.util.UUID ATTACK_BOOST = java.util.UUID.nameUUIDFromBytes("better_whips:sea_rain_water_speed".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    private SeaRippleWhipCombat() {}
    public static boolean holding(Player player) { return WhipHandUtil.usableHand(player,ModItems.UNTAMED_SEA_WHIP.get())!=null; }
    private static long now(ServerLevel level) { return level.getServer().overworld().getGameTime(); }
    private static int side(Player p,InteractionHand hand) { return WhipHandUtil.arm(p,hand)==HumanoidArm.RIGHT ? 1 : -1; }
    private static boolean valid(ServerLevel level,Player owner,Entity target) {
        if (!WhipEntityTargeting.canContact(owner,target) || target.isInvulnerable() || target instanceof ArmorStand) {
            return false;
        }
        return !SummonFramework.isFriendly(owner, target);
    }
    public static void onAttackEntity(AttackEntityEvent event) {
        if(WhipAttackCompat.isWhipAttackEvent(event))return;
        if(!event.getEntity().getMainHandItem().is(ModItems.UNTAMED_SEA_WHIP.get()))return;
        event.setCanceled(true);
    }
    public static void request(ServerPlayer player,int action,long sequence) {
        if(action<ATTACK || action>BLADE || sequence<=0)return;
        ServerLevel level=player.serverLevel();long tick=now(level);
        State s=STATES.computeIfAbsent(player.getUUID(),key->new State(player,tick));
        if(s.level.getServer()!=level.getServer()){s.finishWear();s=new State(player,tick);STATES.put(player.getUUID(),s);}
        else if(s.level!=level)s.changeLevel(player,tick);
        InteractionHand hand=WhipHandUtil.usableHand(player,ModItems.UNTAMED_SEA_WHIP.get());
        if(sequence==s.resolvedRequest || s.pending!=null && sequence==s.pending.sequence){sync(player,s,tick);return;}
        if(hand==null || !player.isAlive() || player.isSpectator() || player.isSleeping() || player.isUsingItem()){
            s.resolve(sequence,false);sync(player,s,tick);return;
        }
        // Only one unstarted request per player. Never restart the current stroke.
        if(s.pending!=null){s.resolve(sequence,false);sync(player,s,tick);return;}
        s.pending=new Pending(action,sequence,hand,player.getItemInHand(hand),tick);
        s.lastSeen=tick;
        processPending(player,s,tick);
        sync(player,s,tick);
    }
    private static void processPending(ServerPlayer player,State s,long tick){
        Pending q=s.pending;if(q==null)return;
        InteractionHand hand=WhipHandUtil.usableHand(player,ModItems.UNTAMED_SEA_WHIP.get());
        if(hand!=q.hand || player.getItemInHand(q.hand)!=q.stack || !player.isAlive() || player.isSpectator()
                || player.isSleeping() || player.isUsingItem() || tick-q.tick>90){s.pending=null;s.resolve(q.sequence,false);return;}
        // Both actions must respect the preceding stroke and the authoritative cooldown.
        if(!canStart(tick,s.nextAttack,s.bladeReady,s.stroke.kind()!=SeaRippleWhipMotion.IDLE,q.action==BLADE))return;
        s.pending=null;s.finishWear();
        if(player.getItemInHand(hand)!=q.stack || !q.stack.is(ModItems.UNTAMED_SEA_WHIP.get())){s.resolve(q.sequence,false);return;}
        s.hand=hand;s.activeStack=q.stack;boost(player,player.isInWaterOrRain());
        int period=Math.max(5,SeaRippleWhipItem.attackPeriodTicks(player));
        boolean blade=q.action==BLADE;
        int duration=duration(blade,period);
        int cooldown=attackCooldown(blade,period);
        s.nextAttack=tick+cooldown;
        if(blade)s.bladeReady=tick+BLADE_COOLDOWN;
        s.stroke=new Stroke(blade?SeaRippleWhipMotion.BLADE:(s.combo++&1)==0?SeaRippleWhipMotion.SWEEP_LEFT:SeaRippleWhipMotion.SWEEP_RIGHT,
            tick,duration,player.position(),player.getLookAngle(),side(player,hand),blade || tick<s.empoweredUntil);
        s.tailHits.clear();WhipHandUtil.consumeAttackCooldown(player,hand,cooldown);
        s.wear=WhipDurability.begin(player,hand);player.swing(hand,true);
        ServerLevel level=player.serverLevel();
        level.gameEvent(player,GameEvent.ITEM_INTERACT_FINISH,player.getEyePosition());
        level.playSound(null,player.blockPosition(),blade?SoundEvents.TRIDENT_THROW:SoundEvents.PLAYER_ATTACK_SWEEP,SoundSource.PLAYERS,blade?.8f:.6f,blade?1.35f:1.24f);
        s.resolve(q.sequence,true);
    }
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        long tick=event.getServer().overworld().getGameTime();
        for(ServerPlayer p:event.getServer().getPlayerList().getPlayers())
            if(holding(p) && p.isAlive())STATES.computeIfAbsent(p.getUUID(),key->new State(p,tick));
        Iterator<Map.Entry<UUID,State>> iterator=STATES.entrySet().iterator();
        while(iterator.hasNext()) {
            var entry=iterator.next();ServerPlayer p=event.getServer().getPlayerList().getPlayer(entry.getKey());State s=entry.getValue();
            if(p==null){s.finishWear();iterator.remove();continue;}
            if(s.level.getServer()!=event.getServer()) { s.finishWear();s=new State(p,tick);entry.setValue(s); }
            else if(s.level!=p.serverLevel())s.changeLevel(p,tick);
            boolean held=holding(p) && p.isAlive() && !p.isSpectator() && !p.isSleeping();
            boost(p,held && p.isInWaterOrRain());
            if(!held) {
                if(s.stroke.kind()!=SeaRippleWhipMotion.IDLE || s.pending!=null){s.cancel(p,tick);sync(p,s,tick);}
                if(tick-s.lastSeen>2400)iterator.remove();
                continue;
            }
            if(s.stroke.kind()!=SeaRippleWhipMotion.IDLE && (WhipHandUtil.usableHand(p,ModItems.UNTAMED_SEA_WHIP.get())!=s.hand || p.getItemInHand(s.hand)!=s.activeStack)
                    || s.wear!=null && !s.wear.matches(p)) {s.cancel(p,tick);sync(p,s,tick);continue;}
            s.lastSeen=tick;tickStroke(p,s,tick);
            boolean changed=false;
            if(s.stroke.kind()!=SeaRippleWhipMotion.IDLE && tick>=s.stroke.startTick()+s.stroke.duration()){
                s.finishWear();
                s.stroke=Stroke.idle(p.position(),p.getLookAngle(),side(p,s.hand),tick);s.activeStack=null;s.tailHits.clear();changed=true;
            }
            long before=s.resolvedRequest;
            processPending(p,s,tick);
            if(changed || before!=s.resolvedRequest || tick%10==0)sync(p,s,tick);
        }
    }
    public static void onServerStopped(ServerStoppedEvent event) {
        STATES.entrySet().removeIf(e->e.getValue().level.getServer()==event.getServer());
    }
    private static void boost(Player p,boolean active) {
        var attribute=p.getAttribute(Attributes.ATTACK_SPEED);if(attribute==null)return;
        if(active && attribute.getModifier(ATTACK_BOOST) == null)attribute.addTransientModifier(
            new AttributeModifier(ATTACK_BOOST, "better_whips.attack_boost", WATER_ATTACK_SPEED_BONUS,AttributeModifier.Operation.MULTIPLY_TOTAL));
        else if(!active)attribute.removeModifier(ATTACK_BOOST);
    }
    private static void tickStroke(ServerPlayer p,State s,long tick) {
        Stroke stroke=s.stroke;double age=tick-stroke.startTick();
        if(age>stroke.duration() || !SeaRippleWhipMotion.canHit(stroke,age) && !SeaRippleWhipMotion.canHit(stroke,age-1))return;
        ServerLevel level=p.serverLevel();Vec3 root=SeaRippleWhipMotion.grip(p.position(),stroke.aim(),p.getEyeHeight(),stroke.handSign());
        Vec3 oldRoot=SeaRippleWhipMotion.grip(new Vec3(p.xo,p.yo,p.zo),stroke.aim(),p.getEyeHeight(),stroke.handSign());
        List<Entity> targets=level.getEntities(p,new AABB(root,root).inflate(BLADE_REACH+1),e->valid(level,p,e));
        targets.sort(Comparator.comparingDouble(p::distanceToSqr));
        boolean blade=stroke.kind()==SeaRippleWhipMotion.BLADE;
        int[] tailOrder=tailHitOrder(stroke);
        Vec3[][][] contacts=new Vec3[SeaRippleWhipMotion.TAILS][][];
        for(int tail=0;tail<SeaRippleWhipMotion.TAILS;tail++)
            contacts[tail]=SeaRippleWhipMotion.contactSegmentsForTail(stroke,age,oldRoot,root,tail);

        for(Entity target:targets) {

            if(target.getBoundingBox().getCenter().subtract(p.getEyePosition()).dot(stroke.aim())<0)continue;
            if(level.clip(new ClipContext(root,target.getBoundingBox().getCenter(),ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,p)).getType()!=HitResult.Type.MISS)continue;

            UUID targetId=WhipEntityTargeting.contactKey(target);
            int hitMask=s.tailHits.getOrDefault(targetId,0);
            int resolved=Integer.bitCount(hitMask);
            for(int tail:tailOrder) {
                int bit=1<<tail;
                if((hitMask&bit)!=0)continue;
                double contactRadius=blade?.25:.14;
                Vec3 contact=SeaRippleWhipMotion.bestContact(target.getBoundingBox(),contacts[tail],contactRadius,
                    p.getEyePosition(),p.getLookAngle());
                if(contact==null || !WhipEntityTargeting.mayDamageAtContact(p,target,contact))continue;

                hitMask|=bit;
                s.tailHits.put(targetId,hitMask);
                float base=WhipEnchantmentCompat.physicalDamage(p,p.getItemInHand(s.hand),(float)WhipDamageConfig.untamedSeaWhipDamage());
                float amount=WhipMultiHitDamage.scale(base*(blade?2.0F:1.0F),resolved);

                if(!blade && stroke.empowered() && resolved>0)amount*=2.0F;
                resolved++;
                if(!damage(p,s.hand,target,contact,amount))continue;

                if(!blade) {
                    SeaRippleWhipNetwork.nearby(level,contact,new Impact(level.dimension().location(),
                        contact,stroke.aim(),target.getId(),target.getUUID(),
                        stroke.empowered(),Math.min(4,Math.max(.45f,target.getBbWidth())),level.random.nextLong()));
                }
                if(blade){s.empoweredUntil=tick+EMPOWER_TICKS;sync(p,s,tick);}
            }
        }
    }

    private static int[] tailHitOrder(Stroke stroke) {
        if(stroke.kind()==SeaRippleWhipMotion.SWEEP_RIGHT)return new int[]{4,3,2,1,0};
        return new int[]{0,1,2,3,4};
    }

    private static boolean damage(ServerPlayer owner,InteractionHand hand,Entity target,Vec3 contact,float amount) {
        if (!WhipEntityTargeting.mayDamageAtContact(owner,target,contact))return false;
        if (target instanceof LivingEntity living) {
            return damage(owner,hand,living,amount);
        }
        DamageSource source=owner.damageSources().playerAttack(owner);
        return WhipEntityTargeting.hurtNonLiving(owner.serverLevel(),owner,target,source,owner.getItemInHand(hand),amount);
    }

    private static boolean damage(ServerPlayer owner,InteractionHand hand,LivingEntity target,float amount) {
        if(amount<=0 || !target.isAlive() || SummonFramework.isFriendly(owner,target))return false;
        DamageSource source=owner.damageSources().playerAttack(owner);
        float modified=WhipEnchantmentCompat.modifyDamage(owner.serverLevel(),owner.getItemInHand(hand),target,source,amount);
        float before=target.getHealth()+target.getAbsorptionAmount();
        int oldFrames=target.invulnerableTime;

        boolean hit=WhipAttackCompat.hurt(owner,target,owner.getItemInHand(hand),modified,damage -> {
            target.invulnerableTime=0;
            try { return target.hurt(source,damage); }
            finally { target.invulnerableTime=Math.max(oldFrames,target.invulnerableTime); }
        });
        if(!hit)return false;

        WhipEnchantmentCompat.doPostAttackEffectsWithItemSource(owner.serverLevel(),target,source,owner.getItemInHand(hand));
        WhipDamageDebug.record(owner,Math.max(0,before-target.getHealth()-target.getAbsorptionAmount()));
        return true;
    }
    private static void sync(ServerPlayer p,State s,long tick) {
        SeaRippleWhipNetwork.nearby(p.serverLevel(),p.position(),new Snapshot(p.getId(),p.getUUID(),
            p.level().dimension().location(),tick,s.stroke,s.nextAttack,s.bladeReady,s.empoweredUntil,s.resolvedRequest,s.accepted));
    }
    private record Pending(int action,long sequence,InteractionHand hand,net.minecraft.world.item.ItemStack stack,long tick) {}
    private static final class State {
        WhipDurability.Use wear;
        void finishWear(){if(wear!=null){wear.finish();wear=null;}}
        ServerLevel level;Stroke stroke;InteractionHand hand;long nextAttack,bladeReady,empoweredUntil,lastSeen;int combo;
        Pending pending;net.minecraft.world.item.ItemStack activeStack;long resolvedRequest;boolean accepted;
        void resolve(long sequence,boolean ok){resolvedRequest=sequence;accepted=ok;}
        final Map<UUID,Integer> tailHits=new HashMap<>();
        State(ServerPlayer p,long tick){level=p.serverLevel();hand=WhipHandUtil.usableHand(p,ModItems.UNTAMED_SEA_WHIP.get());cancel(p,tick);lastSeen=tick;}
        void cancel(ServerPlayer p,long tick){finishWear();activeStack=null;if(pending!=null){resolve(pending.sequence,false);pending=null;}InteractionHand active=WhipHandUtil.usableHand(p,ModItems.UNTAMED_SEA_WHIP.get());if(active!=null)hand=active;int sign=hand==null?(p.getMainArm()==HumanoidArm.RIGHT?1:-1):side(p,hand);stroke=Stroke.idle(p.position(),p.getLookAngle(),sign,tick);tailHits.clear();}
        void changeLevel(ServerPlayer p,long tick){level=p.serverLevel();empoweredUntil=0;cancel(p,tick);}
    }
}

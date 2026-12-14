package com.betterwhips.relay;

import static com.betterwhips.config.RelayOption.*;

import com.betterwhips.item.WhipEntityTargeting;
import com.betterwhips.network.ForgePacketBridge;
import net.minecraft.server.level.*;
import com.betterwhips.client.mixin.RelayTrackerMap;
import com.betterwhips.client.mixin.RelayTrackerUpdate;
import com.betterwhips.client.mixin.RelayListenerSource;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.level.gameevent.*;
import net.minecraft.world.level.gameevent.vibrations.VibrationSystem;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraftforge.event.entity.*;
import net.minecraftforge.event.entity.living.*;
import net.minecraftforge.event.entity.player.*;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.*;
import java.util.*;
import static com.betterwhips.relay.RelayRules.*;
import static com.betterwhips.relay.RelayNet.*;

public final class RelayDomain {
    private RelayTribute tribute;
    private static final UUID SLOW=UUID.fromString("9266410e-702d-4fe9-a954-d0e21acb62a8");
    private static final Map<UUID,RelayDomain> INSIDE=new HashMap<>(), CASTING=new HashMap<>();

    private static final Map<Entity,RelayDomain> GUESTS=new IdentityHashMap<>();
    private final Set<Entity> guests=Collections.newSetFromMap(new IdentityHashMap<>());
    private final ServerPlayer owner;
    private final LivingEntity opponent;
    private final ServerLevel level;
    private Vec3 center;
    private final long begin;
    private long entered;
    private static final int DUEL_TICKS = 20 * 20;
    private long deadline;

    static int remaining(ServerPlayer owner) {
        RelayDomain d = INSIDE.get(owner.getUUID());
        if (d == null || d.owner != owner) return 0;
        return (int)Math.max(0, d.deadline - d.level.getGameTime());
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void refreshOnDamage(LivingDamageEvent event) {
        float amount = event.getAmount();
        if (event.isCanceled() || !(amount > 0) || !Float.isFinite(amount)) return;
        RelayDomain d = duel(event.getEntity());
        if (d != null) d.deadline = d.level.getGameTime() + DUEL_TICKS;
    }
    private Vec3 safeA,safeB;
    private Frame imprint;
    private boolean won;

    private void echo(boolean end){
        Frame f=end?new Frame(CLEAR_ECHO,imprint.owner(),imprint.target(),entered,imprint.at(),Vec3.ZERO,0,0):imprint;
        for(ServerPlayer p:level.players()){
            if(phase(p)!=null||p==owner||p==opponent)continue;
            if(end||p.distanceToSqr(f.at())<=96*96)ForgePacketBridge.sendToPlayer(p,f);
        }
    }
    private void recheckTracking(){

        var map=((RelayTrackerMap)(Object)level.getChunkSource().chunkMap).betterWhips$trackers();
        var viewers=List.copyOf(level.players());
        var tracks=map.values().toArray();
        var released=List.copyOf(guests);
        for(ServerPlayer viewer:viewers){
            if(viewer.isRemoved()||viewer.level()!=level)continue;
            if(separated(viewer,viewer.getCamera()))viewer.setCamera(viewer);
            if(viewer==owner||viewer==opponent){
                for(Object t:tracks)((RelayTrackerUpdate)t).betterWhips$update(viewer);
            }else{
                refresh(map.get(owner.getId()),owner,viewer);
                refresh(map.get(opponent.getId()),opponent,viewer);
                for(Entity e:released)refresh(map.get(e.getId()),e,viewer);
            }
        }
    }
    private static void refresh(Object t,Entity actor,ServerPlayer viewer){
        if(t!=null&&!actor.isRemoved()&&actor.level()==viewer.level())((RelayTrackerUpdate)t).betterWhips$update(viewer);
    }
    private static void resetSenses(Entity e){
        if(e instanceof VibrationSystem sensor){
            var data=sensor.getVibrationData();
            data.setCurrentVibration(null);
            data.setTravelTimeInTicks(0);
            data.setReloadVibrationParticle(false);
            data.getSelectionStrategy().startOver();
        }
        if(e instanceof Mob mob){
            mob.getNavigation().stop();
            mob.getSensing().tick();
            mob.setTarget(null);
            var brain=mob.getBrain();
            brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
            brain.eraseMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES);
            brain.eraseMemory(MemoryModuleType.NEAREST_LIVING_ENTITIES);
            brain.eraseMemory(MemoryModuleType.NEAREST_VISIBLE_PLAYER);
            brain.eraseMemory(MemoryModuleType.NEAREST_VISIBLE_ATTACKABLE_PLAYER);
            brain.eraseMemory(MemoryModuleType.LOOK_TARGET);
            brain.eraseMemory(MemoryModuleType.WALK_TARGET);
            brain.eraseMemory(MemoryModuleType.HURT_BY_ENTITY);
        }
    }
    private RelayDomain(ServerPlayer a,LivingEntity b){
        owner=a;opponent=b;level=a.serverLevel();begin=level.getGameTime();
        center=a.position().lerp(b.position(),.61);
        safeA=a.position();safeB=b.position();
    }
    public static boolean busy(Entity e){return GUESTS.containsKey(e)||INSIDE.containsKey(e.getUUID())||CASTING.containsKey(e.getUUID());}
    public static boolean empowered(Player p){
        RelayDomain d=INSIDE.get(p.getUUID());return d!=null&&d.owner==p;
    }
    static boolean cast(ServerPlayer p,LivingEntity b){
        if(busy(p)||busy(b)||b.isPassenger()||p.isPassenger()||b.isVehicle()||p.isVehicle()||b.isSleeping()||p.distanceToSqr(b)>RANGE.n()*RANGE.n())return false;
        RelayTribute.reset(p);
        RelayDomain d=new RelayDomain(p,b);
        CASTING.put(p.getUUID(),d);CASTING.put(b.getUUID(),d);
        modify(b,Attributes.MOVEMENT_SPEED,SLOW,-.75,AttributeModifier.Operation.MULTIPLY_TOTAL);
        d.signal(MARK,CAST);
        RelayCombat.sound(p,"mark",.92f,1);RelayCombat.voice(p,"r",90);
        return true;
    }
    private void signal(int code,int len){
        send(level,new Frame(code,owner.getId(),opponent.getId(),level.getGameTime(),center,owner.getLookAngle(),len,(float)RADIUS));
    }
    private boolean present(){
        return owner.isAlive()&&opponent.isAlive()&&!owner.isRemoved()&&!opponent.isRemoved()&&owner.level()==level&&opponent.level()==level;
    }
    private boolean casting(){
        return present()&&!owner.isSpectator()&&!opponent.isSpectator()&&RelayItem.held(owner);
    }
    private static void modify(LivingEntity e,Attribute a,UUID id,double value,AttributeModifier.Operation op){
        var attr=e.getAttribute(a);
        if(attr==null)return;
        attr.removeModifier(id);
        if(value!=0)attr.addTransientModifier(new AttributeModifier(id,"Relay domain",value,op));
    }
    private void enter(){
        cancelCast();
        if(!casting()||owner.isPassenger()||opponent.isPassenger()||owner.distanceToSqr(opponent)>(RANGE.n()+2)*(RANGE.n()+2)||!owner.hasLineOfSight(opponent)) {signal(STOP,0);return;}
        center=owner.position().lerp(opponent.position(),.57);
        safeA=owner.position();safeB=opponent.position();
        entered=level.getGameTime();
        deadline=entered+DUEL_TICKS;
        imprint=new Frame(ECHO,owner.getId(),opponent.getId(),entered,safeA,safeB.subtract(safeA),0,0);
        var nearby=level.getEntitiesOfClass(Mob.class,owner.getBoundingBox().inflate(RADIUS+16));
        INSIDE.put(owner.getUUID(),this);INSIDE.put(opponent.getUUID(),this);
        owner.closeContainer();
        if(opponent instanceof ServerPlayer p)p.closeContainer();
        tribute=new RelayTribute(owner,opponent);
        resetSenses(owner);
        resetSenses(opponent);
        for(Mob m:nearby){
            if(m!=opponent&&(m.getTarget()==owner||m.getTarget()==opponent)){
                m.setTarget(null);m.getNavigation().stop();
                m.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
                m.getSensing().tick();
            }
        }
        if(opponent instanceof Mob m)m.setTarget(owner);
        signal(ENTER,0);
        recheckTracking();
        echo(false);
        RelayCombat.personal(owner,"enter",.85f);
        RelayCombat.personal(opponent,"enter",.85f);
    }
    private void cancelCast(){
        CASTING.remove(owner.getUUID(),this);CASTING.remove(opponent.getUUID(),this);
        modify(opponent,Attributes.MOVEMENT_SPEED,SLOW,0,AttributeModifier.Operation.ADDITION);
    }
    private void close(boolean win){
        if(!INSIDE.remove(owner.getUUID(),this))return;
        INSIDE.remove(opponent.getUUID(),this);
        for(Entity e:List.copyOf(guests)){
            GUESTS.remove(e);
            if(e.isRemoved())continue;

            if(e instanceof net.minecraft.world.entity.projectile.AbstractArrow a&&
                    a.pickup==net.minecraft.world.entity.projectile.AbstractArrow.Pickup.ALLOWED){
                var stack=((com.betterwhips.client.mixin.RelayArrowAccessor)a).betterWhips$recover();
                if(!stack.isEmpty())a.spawnAtLocation(stack);
            }
            if(e instanceof Projectile||e instanceof AreaEffectCloud||e instanceof PrimedTnt||
               e instanceof EvokerFangs||e instanceof LightningBolt)e.discard();
            else resetSenses(e);
        }
        if(!owner.isRemoved())resetSenses(owner);
        if(!opponent.isRemoved())resetSenses(opponent);
        RelayStatus.start(owner,R,R_TIME.ticks());
        tribute.finish(win&&owner.isAlive());
        signal(win?DOWN:EXIT,43);
        echo(true);
        recheckTracking();
        guests.clear();
        RelayCombat.personal(owner,"exit",.86f);
        RelayCombat.personal(opponent,"exit_other",.86f);
    }
    private static RelayDomain duel(Entity e){
        if(!(e instanceof LivingEntity)||e.level()==null||e.level().isClientSide||INSIDE.isEmpty())return null;
        var d=INSIDE.get(e.getUUID());
        return d!=null&&(e==d.owner||e==d.opponent)&&d.level==e.level()&&!e.isRemoved()?d:null;
    }
    public static boolean bound(Entity e){return duel(e)!=null;}
    private boolean fits(Entity e,Vec3 p){
        return RelayBounds.inside(center,e.getBbWidth(),e.getBbHeight(),p.x,p.y,p.z);
    }
    public static Vec3 constrain(Entity e,Vec3 move){
        if(!(e instanceof LivingEntity)||e.level()==null)return move;
        if(e.level().isClientSide)return com.betterwhips.client.RelayClient.constrain(e,move);
        var d=duel(e);
        return d==null?move:RelayBounds.move(d.center,e.getBbWidth(),e.getBbHeight(),e.position(),move);
    }
    private boolean clear(Entity e,Vec3 p){
        if(!fits(e,p)||!level.hasChunkAt(net.minecraft.core.BlockPos.containing(p)))return false;
        var box=e.getDimensions(e.getPose()).makeBoundingBox(p);
        return level.getWorldBorder().isWithinBounds(box)&&level.noCollision(e,box);
    }
    private Vec3 landing(Entity e,Vec3 p){
        var q=RelayBounds.project(center,e.getBbWidth(),e.getBbHeight(),p,.34);
        if(clear(e,q))return q;

        Vec3 back=new Vec3(center.x-q.x,0,center.z-q.z).normalize();
        for(int k=0;k<=6;k++){
            Vec3 probe=q.add(back.scale(k));
            for(int j=0;j<=6;j++){
                int dy=(j%2==1?1:-1)*((j+1)/2);
                var v=probe.add(0,dy,0);
                if(clear(e,v))return v;
            }
        }
        Vec3 last=e==owner?safeA:safeB;
        if(clear(e,last))return last;
        if(clear(e,e.position()))return e.position();
        return RelayBounds.project(center,e.getBbWidth(),e.getBbHeight(),last,.35);
    }

    public static Vec3 correction(Entity e,double x,double y,double z,boolean raw){
        var d=duel(e);
        if(d==null||RelayBounds.inside(d.center,e.getBbWidth(),e.getBbHeight(),x,y,z))return null;
        if(raw){
            if(e==d.owner)d.correctA=true;else d.correctB=true;
        }
        return d.landing(e,new Vec3(x,y,z));
    }
    private boolean correctA,correctB;
    private Vec3 contain(LivingEntity e,Vec3 fallback){
        boolean force=e==owner?correctA:correctB;
        if(e==owner)correctA=false;else correctB=false;
        if(e.isPassenger())e.stopRiding();
        if(e instanceof ServerPlayer sp&&sp.getCamera()!=sp)sp.setCamera(sp);
        var p=e.position();
        if(!fits(e,p)||force){
            p=landing(e,p);
            e.teleportTo(p.x,p.y,p.z);
            e.fallDistance=0;
            e.setBoundingBox(e.getDimensions(e.getPose()).makeBoundingBox(e.position()));
        }
        Vec3 vel=e.getDeltaMovement();
        Vec3 clipped=RelayBounds.inward(center,e.getBbWidth(),e.getBbHeight(),p,vel,force);
        if(vel.distanceToSqr(clipped)>1.e-9){e.setDeltaMovement(clipped);e.hurtMarked=true;}
        return clear(e,p)?p:fallback;
    }
    private static RelayDomain phase(Entity e){
        if(e==null||INSIDE.isEmpty())return null;
        var root=WhipEntityTargeting.logicalParent(e);
        if(root==null)return null;
        var aux=GUESTS.get(root);
        return aux!=null?aux:INSIDE.get(root.getUUID());
    }
    public static boolean separated(Entity a,Entity b){
        if(a==null||b==null||a==b)return false;
        if(a.level().isClientSide)return com.betterwhips.client.RelayClient.separated(a,b);
        return !INSIDE.isEmpty()&&phase(a)!=phase(b);
    }

    private static final ThreadLocal<Entity> ACTOR=new ThreadLocal<>();
    public static void scoped(Entity e,Runnable task){
        if(e==null||!(e.level() instanceof ServerLevel l)||!l.getServer().isSameThread()||INSIDE.isEmpty()){
            task.run();return;
        }
        Entity before=ACTOR.get();
        try{ACTOR.set(e);task.run();}
        finally{if(before==null)ACTOR.remove();else ACTOR.set(before);}
    }
    public static boolean isolated(Entity e){
        return e!=null&&!e.level().isClientSide&&!INSIDE.isEmpty()&&phase(e)!=null;
    }
    public static boolean protectedWorld(){
        return !INSIDE.isEmpty()&&isolated(ACTOR.get());
    }

    public static java.util.function.Predicate<Entity> select(net.minecraft.world.level.Level level,Entity source,
            java.util.function.Predicate<Entity> test){
        if(!(level instanceof ServerLevel server)||INSIDE.isEmpty()||!server.getServer().isSameThread())return test;
        var d=phase(origin(source));
        return other->phase(other)==d&&test.test(other);
    }
    public static Entity origin(Entity explicit){return explicit==null?ACTOR.get():explicit;}
    public static boolean receives(ServerLevel level,PositionSource receiver,Entity source){
        if(INSIDE.isEmpty())return true;
        Entity target=null;
        if(receiver instanceof RelayListenerSource location){
            receiver.getPosition(level);
            target=location.betterWhips$entity().left().orElse(null);
        }

        return phase(origin(source))==phase(target);
    }
    public static boolean mute(ServerPlayer listener,Packet<?> packet){
        if(INSIDE.isEmpty()||listener==null||!listener.serverLevel().getServer().isSameThread())return false;
        ServerLevel level=listener.serverLevel();
        Entity sender;
        if(packet instanceof ClientboundSoundEntityPacket p)sender=level.getEntity(p.getId());
        else if(packet instanceof ClientboundAnimatePacket p)sender=level.getEntity(p.getId());
        else if(packet instanceof ClientboundDamageEventPacket p)sender=level.getEntity(p.entityId());
        else if(packet instanceof ClientboundEntityEventPacket p)sender=p.getEntity(level);
        else if(packet instanceof ClientboundSoundPacket||packet instanceof ClientboundLevelParticlesPacket||
                packet instanceof ClientboundExplodePacket||packet instanceof ClientboundLevelEventPacket)sender=null;
        else return false;
        return phase(origin(sender))!=phase(listener);
    }
    private Frame link(Entity child){
        return new Frame(AUX,owner.getId(),child.getId(),entered,center,Vec3.ZERO,0,0);
    }
    private static void include(Entity e){
        if(INSIDE.isEmpty()||e instanceof Player||e.isRemoved()||GUESTS.containsKey(e))return;
        var d=e instanceof TraceableEntity trace?phase(trace.getOwner()):null;
        if(d==null)d=phase(ACTOR.get());
        if(d==null||e.level()!=d.level||e==d.owner||e==d.opponent||!INSIDE.containsKey(d.owner.getUUID()))return;
        GUESTS.put(e,d);
        d.guests.add(e);
        send(d.level,d.link(e));
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void dig(BlockEvent.BreakEvent e){if(isolated(e.getPlayer())||protectedWorld())e.setCanceled(true);}
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void place(BlockEvent.EntityPlaceEvent e){if(isolated(e.getEntity())||protectedWorld())e.setCanceled(true);}
    @SubscribeEvent public static void trample(BlockEvent.FarmlandTrampleEvent e){if(isolated(e.getEntity()))e.setCanceled(true);}
    @SubscribeEvent public static void alter(LivingDestroyBlockEvent e){if(isolated(e.getEntity()))e.setCanceled(true);}
    @SubscribeEvent public static void grief(EntityMobGriefingEvent e){
        if(isolated(e.getEntity())||protectedWorld())e.setResult(Event.Result.DENY);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void touch(PlayerInteractEvent e){
        if((e instanceof PlayerInteractEvent.RightClickBlock||e instanceof PlayerInteractEvent.LeftClickBlock)
              &&isolated(e.getEntity())&&e.isCancelable()){
            e.setCancellationResult(net.minecraft.world.InteractionResult.FAIL);e.setCanceled(true);
        }
    }
    @SubscribeEvent public static void pickup(EntityItemPickupEvent e){
        if(separated(e.getEntity(),e.getItem()))e.setCanceled(true);
    }
    @SubscribeEvent public static void xp(PlayerXpEvent.PickupXp e){
        if(separated(e.getEntity(),e.getOrb()))e.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void blast(ExplosionEvent.Detonate e){
        if(e.getLevel().isClientSide()||INSIDE.isEmpty())return;
        var d=phase(e.getExplosion().getDirectSourceEntity());
        if(d==null)d=phase(e.getExplosion().getIndirectSourceEntity());
        if(d==null)d=phase(ACTOR.get());
        if(d!=null)e.getAffectedBlocks().clear();
        var origin=d;
        e.getAffectedEntities().removeIf(other->phase(other)!=origin);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void attack(LivingAttackEvent e){
        DamageSource s=e.getSource();
        if(separated(e.getEntity(),origin(s.getDirectEntity()!=null?s.getDirectEntity():s.getEntity()))
                ||separated(e.getEntity(),s.getEntity()))e.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void target(LivingChangeTargetEvent e){
        if(separated(e.getEntity(),e.getNewTarget()))e.setNewTarget(null);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void arrow(ProjectileImpactEvent e){
        if(e.getRayTraceResult() instanceof EntityHitResult hit&&separated(e.getProjectile(),hit.getEntity()))
            e.setImpactResult(ProjectileImpactEvent.ImpactResult.SKIP_ENTITY);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void teleport(EntityTeleportEvent e){
        var d=duel(e.getEntity());
        if(d!=null&&!d.fits(e.getEntity(),e.getTarget())&&e.isCancelable())e.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void travel(EntityTravelToDimensionEvent e){
        if(isolated(e.getEntity())&&e.isCancelable())e.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void ride(EntityMountEvent e){
        if(e.isMounting()&&e.isCancelable()&&(bound(e.getEntityMounting())||bound(e.getEntityBeingMounted())))e.setCanceled(true);
    }
    @SubscribeEvent public static void watch(PlayerEvent.StartTracking e){
        if(e.getEntity() instanceof ServerPlayer p) {
            var d=phase(e.getTarget());
            if(d==null||phase(p)!=d)return;
            if(d.guests.contains(e.getTarget())){ForgePacketBridge.sendToPlayer(p,d.link(e.getTarget()));return;}
            ForgePacketBridge.sendToPlayer(p,new Frame(ENTER,d.owner.getId(),d.opponent.getId(),d.entered,d.center,Vec3.ZERO,0,(float)RADIUS));
        }
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;
        if(!CASTING.isEmpty())for(RelayDomain d:new HashSet<>(CASTING.values())){
            if(!d.casting()){d.cancelCast();d.signal(STOP,0);}
            else if(d.level.getGameTime()-d.begin>=CAST)d.enter();
            else if(d.level.getGameTime()-d.begin==CAST/2)RelayCombat.sound(d.owner,"missile",.78f,1);
        }
        if(!INSIDE.isEmpty())for(RelayDomain d:new HashSet<>(INSIDE.values())){
            if(!d.present())d.close(d.won);
            else if(d.level.getGameTime()>=d.deadline)d.close(false);
            else {
                if((d.level.getGameTime()-d.entered)%40==0&&d.level.getGameTime()!=d.entered)d.echo(false);
                d.tribute.update();
                d.safeA=d.contain(d.owner,d.safeA);d.safeB=d.contain(d.opponent,d.safeB);
            }
        }
        RelayTribute.tick();
    }
    @SubscribeEvent public static void joined(EntityJoinLevelEvent e){
        if(e.getLevel().isClientSide)return;
        if(e.getEntity() instanceof ServerPlayer p)RelayTribute.join(p);
        else if(!e.loadedFromDisk())include(e.getEntity());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void death(LivingDeathEvent e){
        if(e.getEntity().level().isClientSide)return;
        var d=INSIDE.get(e.getEntity().getUUID());

        if(d!=null)d.won=e.getEntity()==d.opponent&&e.getSource().getEntity()==d.owner;
        if(e.getEntity() instanceof ServerPlayer p)RelayTribute.reset(p);
    }
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent e){
        if(e.getLevel().isClientSide)return;
        var guest=GUESTS.remove(e.getEntity());
        if(guest!=null)guest.guests.remove(e.getEntity());
        var id=e.getEntity().getUUID();
        var d=INSIDE.get(id);if(d!=null)d.close(d.won);
        d=CASTING.get(id);if(d!=null){d.cancelCast();d.signal(STOP,0);}
        if(e.getEntity() instanceof ServerPlayer p)RelayTribute.detach(p);
    }
    @SubscribeEvent public static void stop(ServerStoppingEvent event){
        for(var d:new HashSet<>(CASTING.values()))d.cancelCast();
        for(var d:new HashSet<>(INSIDE.values()))d.close(false);
        GUESTS.clear();ACTOR.remove();RelayTribute.stop();
    }
}

package com.betterwhips.client;

import com.betterwhips.relay.*;
import net.minecraft.client.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.client.event.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.*;
import java.util.*;
import static com.betterwhips.relay.RelayNet.*;

public final class RelayClient {
    record Echo(Frame frame,long seen){}
    static final Map<Integer,Echo> echoes=new HashMap<>();
    static final Map<Integer,State> actors=new HashMap<>();
    static final ArrayDeque<Frame> sparks=new ArrayDeque<>();
    static Meter gauge;
    public static net.minecraft.network.chat.Component stolen;
    static Stolen spoils;
    static long received;
    public static void target(Stolen value){
        checkWorld();
        spoils=value.remaining()==0?null:value;
        stolen=spoils==null?null:value.target();
        received=(long)now(0);
    }
    static ClientLevel world;
    static long next;
    private static final RelayGesture gesture=new RelayGesture();
    public static void init(IEventBus bus){
        bus.addListener(RelayShieldHud::register);
        MinecraftForge.EVENT_BUS.register(RelayClient.class);
        MinecraftForge.EVENT_BUS.register(RelayCard.class);
        MinecraftForge.EVENT_BUS.register(RelayVisuals.class);
        MinecraftForge.EVENT_BUS.register(RelayTerrain.class);
        MinecraftForge.EVENT_BUS.register(RelayRedLight.class);
        MinecraftForge.EVENT_BUS.register(RelayHands.class);
    }
    static final class State {
        Frame stroke,contact,realm,barrier,mark,exit,release,park,darkness;
        double darknessStart;

        private Frame predicted;
        private long predictedTick;
        private BlockHitResult landing;
        boolean plunging(double now){
            return stroke!=null&&stroke.action()==Q&&now>=stroke.start()&&swinging(now);
        }
        BlockHitResult preview(Entity owner,Vec3 aim,double now){
            if(!plunging(now)||contact!=null||now-stroke.start()>stroke.duration()*RelayPlunge.END)return null;
            long tick=owner.level().getGameTime();
            if(predicted!=stroke||predictedTick!=tick){
                predicted=stroke;
                predictedTick=tick;
                landing=RelayPlunge.preview(owner,aim,stroke.duration());
            }
            return landing;
        }
        long last;
        boolean alert;
        double formerGuard,since,stopAngle=RelayPlunge.LIMIT;
        double guard(double now){
            return formerGuard+((alert?1:0)-formerGuard)*RelayMotion.ease((now-since)/9.);
        }
        final RelayMotion[] previous=new RelayMotion[2],from=new RelayMotion[2];
        final Frame[] active=new Frame[2];
        final double[] changed=new double[2];
        RelayMotion transition(RelayMotion current,Frame action,boolean first,double now,double duration){
            int i=first?1:0;
            if(active[i]!=action){
                from[i]=previous[i];
                changed[i]=now;
                active[i]=action;
            }
            double elapsed=now-changed[i];
            if(elapsed>=duration)from[i]=null;
            if(from[i]!=null)current.follow(from[i],elapsed/duration);
            previous[i]=current;
            return current;
        }
        boolean inside(double now){return realm!=null;}
        final java.util.Set<Integer> guests=new java.util.HashSet<>();
        boolean contains(int id){return realm!=null&&(id==realm.owner()||id==realm.target()||guests.contains(id));}
        boolean swinging(double now){return stroke!=null&&now-stroke.start()<stroke.duration();}
    }
    static double now(float partial){return world==null?0:world.getGameTime()+(double)partial;}
    static State of(Entity e){return actors.get(e.getId());}
    static State duel(Entity e){
        if(e==null)return null;
        for(State s:actors.values())if(s.inside(now(0))&&s.contains(e.getId()))return s;
        return null;
    }
    public static net.minecraft.world.phys.Vec3 constrain(Entity e,net.minecraft.world.phys.Vec3 v){
        if(actors.isEmpty()||e!=Minecraft.getInstance().player)return v;
        var d=duel(e);
        return d==null?v:RelayBounds.move(d.realm.at(),e.getBbWidth(),e.getBbHeight(),e.position(),v);
    }
    public static boolean separated(Entity a,Entity b){
        return !actors.isEmpty()&&duel(a)!=duel(b);
    }
    public static boolean localRealm(){
        var mc=Minecraft.getInstance();
        return mc!=null&&mc.isSameThread()&&world==mc.level&&duel(mc.player)!=null;
    }
    public static boolean hidden(Entity e){
        var me=Minecraft.getInstance().player;
        if(me==null||e==me||actors.isEmpty())return false;
        return separated(me,e);
    }
    static void checkWorld(){
        var level=Minecraft.getInstance().level;
        if(level!=world){RelayLoops.clear();world=level;RelayExposure.reset();actors.clear();echoes.clear();sparks.clear();gauge=null;next=0;gesture.reset();}
    }
    public static void meter(Meter m){checkWorld();gauge=m;}
    public static void receive(Frame f){
        checkWorld();if(world==null)return;
        if(f.action()==Q||f.action()==SLAM||f.action()==HIT&&f.duration()==15){

            long local=world.getGameTime();
            if(f.start()!=local)f=new Frame(f.action(),f.owner(),f.target(),local,f.at(),f.dir(),f.duration(),f.value());
        }
        receiveLocal(f);
    }
    private static void receiveLocal(Frame f){
        if(f.action()==CLEAR_ECHO){
            var echo=echoes.get(f.owner());
            if(echo!=null&&echo.frame.start()==f.start())echoes.remove(f.owner());
            return;
        }
        if(f.action()==ECHO){
            if(localRealm())return;
            var old=echoes.put(f.owner(),new Echo(f,world.getGameTime()));
            if(old==null||old.frame.start()!=f.start()){
                actors.remove(f.owner());actors.remove(f.target());
                sparks.removeIf(v->v.owner()==f.owner()||v.owner()==f.target());
            }
            return;
        }
        if(f.action()==ENTER){
            var current=actors.get(f.owner());
            if(current!=null&&current.realm!=null&&current.realm.start()==f.start())return;
            echoes.clear();
            actors.keySet().removeIf(id->id!=f.owner()&&id!=f.target());
            sparks.removeIf(v->v.owner()!=f.owner()&&v.owner()!=f.target());
        }
        if((f.action()==EXIT||f.action()==DOWN)&&!actors.containsKey(f.owner()))return;
        var s=actors.computeIfAbsent(f.owner(),i->new State());s.last=world.getGameTime();
        RelayExposure.event(f,s);
        switch(f.action()){
            case DARKNESS -> {
                long tick=world.getGameTime();
                if(s.darkness==null||f.value()>0)s.darknessStart=tick;
                s.darkness=f.duration()==0?null:new Frame(DARKNESS,f.owner(),-1,tick,f.at(),f.dir(),f.duration(),0);
                return;
            }
            case ALERT -> {
                double time=world.getGameTime()+(double)Minecraft.getInstance().getFrameTime();
                s.formerGuard=s.guard(time);s.since=time;s.alert=f.value()>0;
                return;
            }
            case SLAM -> {
                if(s.stroke!=null&&s.stroke.action()==Q&&f.start()>=s.stroke.start()){
                    s.contact=f;
                    s.stopAngle=RelayPlunge.stopAngle(s.stroke.dir(),f.dir());
                }
            }
            case PARK -> {
                s.park=new Frame((int)f.value(),f.owner(),-1,f.start(),f.at(),f.dir(),0,0);
                return;
            }
            case SWING,BACK,Q -> {
                s.park=f.action()==Q?null:f;
                s.stroke=f;s.contact=null;
                if(f.action()==Q)s.stopAngle=RelayPlunge.LIMIT;
                if(Minecraft.getInstance().player!=null&&Minecraft.getInstance().player.getId()==f.owner())next=f.start()+f.duration();
            }
            case MARK -> {s.park=null;s.mark=f;}
            case AUX -> {s.guests.add(f.target());return;}
            case ENTER -> {s.mark=null;s.realm=f;s.exit=null;}
            case EXIT,DOWN -> {if(s.realm!=null){s.exit=f;s.realm=null;s.guests.clear();}s.mark=null;}
            case BARRIER -> {s.park=null;s.barrier=f;s.release=null;}
            case HEAL,BREAK -> {s.barrier=null;s.release=f;}
            case STOP -> {sparks.removeIf(old->old.owner()==f.owner()&&old.action()!=SLAM&&old.action()!=HIT);s.stroke=null;s.contact=null;s.park=null;s.mark=null;s.barrier=null;s.release=null;}
        }
        if(f.action()!=STOP&&f.action()!=ENTER&&f.action()!=Q){
            if(sparks.size()>=96)sparks.removeFirst();
            sparks.add(f);
        }
    }
    static boolean active(){
        Minecraft mc=Minecraft.getInstance();return mc.player!=null&&RelayItem.held(mc.player)&&!mc.player.isSpectator()&&mc.screen==null;
    }
    private static void button(int what){
        if(world==null)return;
        long clock=world.getGameTime();
        if(what==SWING||what==Q){
            if(clock<next)return;
            next=clock+4;
        }
        RelayNet.input(what);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void click(InputEvent.InteractionKeyMappingTriggered e){
        if(!active()||(!e.isAttack()&&!e.isUseItem()))return;
        checkWorld();e.setCanceled(true);e.setSwingHand(false);
        if(e.getHand()!=InteractionHand.MAIN_HAND)return;
        boolean sneaking=Minecraft.getInstance().options.keyShift.isDown();
        int action=e.isAttack()?gesture.attack(sneaking):gesture.use(sneaking);
        if(action>=0)button(action);
    }
    private static void input(){
        var mc=Minecraft.getInstance();
        if(!active()||mc.isPaused()){gesture.reset();return;}
        gesture.update(mc.options.keyShift.isDown(),mc.options.keyAttack.isDown(),mc.options.keyUse.isDown());
    }

    @SubscribeEvent public static void key(InputEvent.Key e){checkWorld();input();}
    @SubscribeEvent public static void mouse(InputEvent.MouseButton.Post e){checkWorld();input();}
    @SubscribeEvent public static void logout(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut e){
        echoes.clear();actors.clear();sparks.clear();RelayLoops.clear();stolen=null;spoils=null;gauge=null;RelayExposure.reset();RelayShaderSession.tick(false);
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;
        checkWorld();
        var mc=Minecraft.getInstance();
        RelayShaderSession.tick(world!=null&&(duel(mc.player)!=null||RelayExposure.outgoing(now(0))!=null));
        input();
        gesture.endTick();
        if(world==null||mc.isPaused())return;
        long now=world.getGameTime();
        echoes.values().removeIf(echo->now-echo.seen>90||now<echo.seen);
        actors.entrySet().removeIf(entry->{
            State s=entry.getValue();
            if(s.realm!=null)return false;
            Entity e1=world.getEntity(entry.getKey());
            return (e1==null&&now-s.last>20)||(s.park==null&&!s.alert&&now-s.last>300);
        });
        for(State s:actors.values()){
            if(s.park!=null&&(!(world.getEntity(s.park.owner()) instanceof Player p)||!RelayItem.held(p))){
                s.park=null;
            }
            if(s.darkness!=null&&now>=s.darkness.start()+s.darkness.duration())s.darkness=null;
            if(s.barrier!=null&&now>=s.barrier.start()+s.barrier.duration())s.barrier=null;
            if(s.stroke!=null&&!s.swinging(now))s.stroke=null;
            if(s.mark!=null&&now>=s.mark.start()+s.mark.duration()+2)s.mark=null;
            if(s.release!=null&&now>=s.release.start()+s.release.duration())s.release=null;
        }
        RelayLoops.sync();
        sparks.removeIf(f->now-f.start()>(f.action()==HEAL?54:Math.max(43,Math.min(f.duration(),60))));
        if(gauge!=null&&(now-gauge.now()>24||!RelayItem.held(mc.player)))gauge=null;
        if(active()&&gesture.repeatAttack(mc.options.keyShift.isDown()))button(SWING);
    }
}

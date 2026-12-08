package com.betterwhips.client;

import com.betterwhips.item.WhipHandUtil;
import com.betterwhips.registry.ModItems;
import com.betterwhips.sculk.SculkWhipNetwork;
import com.betterwhips.sculk.SculkWhipMotion;
import com.betterwhips.sculk.SculkWhipSolver;
import com.betterwhips.network.ForgePacketBridge;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import java.util.*;

public final class SculkWhipClient {
    private SculkWhipClient(){}
    record Context(LivingEntity holder,HumanoidArm arm,boolean firstPerson){}
    private static final ThreadLocal<ArrayDeque<Context>> CONTEXT=ThreadLocal.withInitial(ArrayDeque::new);
    public static void pushContext(LivingEntity holder,HumanoidArm arm,boolean first){CONTEXT.get().push(new Context(holder,arm,first));}
    public static void popContext(){var q=CONTEXT.get();if(!q.isEmpty())q.pop();if(q.isEmpty())CONTEXT.remove();}
    static Context context(){return CONTEXT.get().peek();}
    record Visual(Vec3[] points,double length,double open,double pulseAge,double time,double age,double windup,int sign,boolean thrust){}
    private static final class Track {
        final ArrayDeque<SculkWhipNetwork.Snapshot> queue=new ArrayDeque<>();
        long received;double offset,clock=Double.NEGATIVE_INFINITY;InteractionHand hand;
        void add(SculkWhipNetwork.Snapshot msg,long now){
            var last=queue.peekLast();if(last!=null&&msg.tick()<last.tick())return;
            if(last==null||hand!=msg.hand()||msg.tick()-last.tick()>12){queue.clear();offset=msg.tick()-now;clock=Double.NEGATIVE_INFINITY;}
            else {offset+=Math.max(-.15,Math.min(.15,(msg.tick()-now-offset)*.15));if(last.tick()==msg.tick())queue.removeLast();}
            hand=msg.hand();received=now;queue.addLast(msg);while(queue.size()>12)queue.removeFirst();
        }
        Visual sample(double localTime){
            var last=queue.peekLast();if(last==null)return null;
            double t=Math.min(last.tick(),localTime+offset-2);t=Math.max(t,clock);clock=t;
            while(queue.size()>2){var it=queue.iterator();it.next();if(it.next().tick()<=t)queue.removeFirst();else break;}
            var a=queue.peekFirst();var b=a;for(var x:queue){b=x;if(x.tick()>=t)break;a=x;}
            double f=b.tick()==a.tick()?0:clamp((t-a.tick())/(b.tick()-a.tick()));double sampleTime=a.tick()+(b.tick()-a.tick())*f;
            var state=sampleTime>=b.attack()?b:a;
            double pulse=sampleTime>=b.pulse()?b.pulse():a.pulse();
            return new Visual(blend(a.points(),b.points(),f),lerp(a.length(),b.length(),f),lerp(a.open(),b.open(),f),sampleTime-pulse,sampleTime,sampleTime-state.attack(),state.windup(),state.sign(),state.thrust());
        }
    }
    private static final class Local {
        final Player player;final InteractionHand hand;final SculkWhipMotion motion;final int slot;
        long serverAttack=SculkWhipMotion.NEVER,pending=Long.MIN_VALUE,requestTick=Long.MIN_VALUE,latestTick=Long.MIN_VALUE,serverPulse=SculkWhipMotion.NEVER,lastSimTick=Long.MIN_VALUE;
        double pulseAt=SculkWhipMotion.NEVER;
        SculkWhipNetwork.Snapshot correction;
        Vec3 socketOffset,socketAxis;long socketTick=Long.MIN_VALUE;
        Local(Player p,InteractionHand h){player=p;hand=h;slot=p.getInventory().selected;motion=new SculkWhipMotion(p,h);}
        void receive(SculkWhipNetwork.Snapshot msg,long now){
            if(msg.tick()<latestTick)return;latestTick=msg.tick();
            // Map the server's pulse age to the local clock. Do not restart the pulse each packet.
            if(msg.pulse()!=serverPulse){serverPulse=msg.pulse();pulseAt=now-(msg.tick()-msg.pulse());}
            if(msg.attack()!=serverAttack){
                serverAttack=msg.attack();
                if(msg.attack()>SculkWhipMotion.NEVER){
                    // Begin only upon server acknowledgement. Do not play a local attack
                    // that might later be rejected by cooldown or the XP requirement.
                    pending=Long.MIN_VALUE;
                    long start=now-(msg.tick()-msg.attack());
                    motion.begin(player,hand,start);requestTick=now;
                    motion.muscleSeed=msg.seed();motion.sign=msg.sign();motion.windup=msg.windup();motion.thrust=msg.thrust();motion.thrustBlocked=msg.thrustBlocked();motion.aim=msg.aim().normalize();
                    WhipHandUtil.consumeAttackCooldown(player,hand,WhipHandUtil.attackPeriodTicks(player,ModItems.SCULK_WHIP.get(),1));
                }else{pending=Long.MIN_VALUE;motion.attack=SculkWhipMotion.NEVER;motion.lastActivity=SculkWhipMotion.NEVER;}
            }
            if(pending!=Long.MIN_VALUE&&now-pending>60)pending=Long.MIN_VALUE;
            if(pending==Long.MIN_VALUE&&Math.abs((now-motion.attack)-(msg.tick()-msg.attack()))<=1){
                motion.thrustBlocked=msg.thrustBlocked();
                // Do not continuously pull a free-swinging local rope onto delayed server positions.
                // Only reconcile the cold-draw obstruction; ordinary swings retain local momentum.
                if(msg.thrust()&&msg.thrustBlocked()&&now-motion.attack<=SculkWhipMotion.THRUST_DURATION+1)correction=msg;
            }
        }
        void tick(long now){
            if(now==lastSimTick)return;lastSimTick=now;
            if(correction!=null){motion.reconcile(correction.points(),correction.length());correction=null;}
            if(socketOffset!=null&&now-socketTick<=3&&now>=socketTick)ForgePacketBridge.sendToServer(new SculkWhipNetwork.Socket(hand,socketOffset,socketAxis));
            motion.tick(player,hand,now,null);
        }
        Visual sample(double now,double partial){
            double pos=clamp(partial)*SculkWhipSolver.SUBSTEPS;int a=Math.min(SculkWhipSolver.SUBSTEPS-1,(int)pos);double f=pos-a;
            double time=now-1+partial;
            // The pose begins on server acceptance; geometry is sampled from actual substeps.
            double age=time-motion.attack;if(requestTick==(long)now&&age<0)age=0;
            return new Visual(blend(motion.samples[a],motion.samples[a+1],f),lerp(motion.lengths[a],motion.lengths[a+1],f),lerp(motion.openings[a],motion.openings[a+1],f),time-pulseAt,time,age,motion.windup,motion.sign,motion.thrust);
        }
    }
    private static final Map<Integer,Track> TRACKS=new HashMap<>();
    private static Local local;
    private static long nextSend=Long.MIN_VALUE,lastLevelTime=Long.MIN_VALUE;
    private static double clamp(double t){return Math.max(0,Math.min(1,t));}
    private static double lerp(double a,double b,double t){return a+(b-a)*t;}
    private static Vec3[] blend(Vec3[] a,Vec3[] b,double f){Vec3[] p=new Vec3[a.length];for(int i=0;i<p.length;i++)p[i]=a[i].lerp(b[i],f);return p;}
    private static Local local(Player p,InteractionHand hand){if(local==null||local.player!=p||local.hand!=hand||(hand==InteractionHand.MAIN_HAND&&local.slot!=p.getInventory().selected))local=new Local(p,hand);return local;}
    public static void receive(SculkWhipNetwork.Snapshot msg,ForgePacketBridge.IPayloadContext ctx){
        var mc=Minecraft.getInstance();if(mc.level==null)return;long now=mc.level.getGameTime();
        if(mc.player!=null&&msg.entityId()==mc.player.getId()){
            if(WhipHandUtil.usableHand(mc.player,ModItems.SCULK_WHIP.get())==msg.hand())local(mc.player,msg.hand()).receive(msg,now);
        }else {
            Track track=TRACKS.computeIfAbsent(msg.entityId(),id->new Track());
            var previous=track.queue.peekLast();
            if(previous!=null&&previous.hand()==msg.hand()&&msg.tick()>previous.tick()&&msg.tick()-previous.tick()<=12)
                SculkTentacleAudio.update(msg.entityId(),msg.hand(),previous.length(),msg.length(),msg.points()[0],now);
            else if(previous==null||previous.hand()!=msg.hand()||msg.tick()-previous.tick()>12) SculkTentacleAudio.remove(msg.entityId());
            track.add(msg,now);
        }
    }
    static void captureSocket(Player p,HumanoidArm arm,Vec3 socket,Vec3 axis){
        if(p!=Minecraft.getInstance().player)return;
        var h=WhipHandUtil.usableHand(p,ModItems.SCULK_WHIP.get());if(h==null||WhipHandUtil.arm(p,h)!=arm)return;
        Vec3 offset=socket.subtract(p.getEyePosition());
        if(!Double.isFinite(offset.x+offset.y+offset.z+axis.x+axis.y+axis.z)||offset.lengthSqr()>6.25||axis.lengthSqr()<.5)return;
        Local l=local(p,h);long now=p.level().getGameTime();l.socketOffset=offset;l.socketAxis=axis.normalize();l.socketTick=now;
        l.motion.captureSocket(offset,l.socketAxis,now);
    }
    static Visual shadowVisual(Player p,HumanoidArm arm,float partial){
        double now=p.level().getGameTime();
        if(p==Minecraft.getInstance().player){
            Local l=local;if(l==null||l.player!=p||WhipHandUtil.arm(p,l.hand)!=arm)return null;
            return l.sample(now,partial);
        }
        Track t=TRACKS.get(p.getId());if(t==null||t.queue.isEmpty()||now-t.received>20||WhipHandUtil.arm(p,t.hand)!=arm)return null;
        var last=t.queue.peekLast();double at=Math.max(t.clock,Math.min(last.tick(),now+partial+t.offset-2));
        var a=t.queue.peekFirst();var b=a;for(var x:t.queue){b=x;if(x.tick()>=at)break;a=x;}
        double f=b.tick()==a.tick()?0:clamp((at-a.tick())/(b.tick()-a.tick()));double time=a.tick()+(b.tick()-a.tick())*f;
        var state=time>=b.attack()?b:a;double pulse=time>=b.pulse()?b.pulse():a.pulse();
        return new Visual(blend(a.points(),b.points(),f),lerp(a.length(),b.length(),f),lerp(a.open(),b.open(),f),time-pulse,time,time-state.attack(),state.windup(),state.sign(),state.thrust());
    }
    static Visual visual(Player p,HumanoidArm arm,float partial){
        var mc=Minecraft.getInstance();double now=p.level().getGameTime();
        if(p==mc.player){var h=WhipHandUtil.usableHand(p,ModItems.SCULK_WHIP.get());if(h==null||WhipHandUtil.arm(p,h)!=arm)return null;return local(p,h).sample(now,partial);}
        Track t=TRACKS.get(p.getId());if(t==null||WhipHandUtil.arm(p,t.hand)!=arm||now-t.received>20||!p.getItemInHand(t.hand).is(ModItems.SCULK_WHIP.get()))return null;
        return t.sample(now+partial);
    }
    public static void onInput(InputEvent.InteractionKeyMappingTriggered event){
        var mc=Minecraft.getInstance();if(mc.player==null)return;var h=WhipHandUtil.usableHand(mc.player,ModItems.SCULK_WHIP.get());
        if(h!=null&&WhipInput.matches(event,h))request(mc.player,h);
    }
    private static void request(Player p,InteractionHand h){
        long now=p.level().getGameTime();if(now<nextSend||!com.betterwhips.sculk.SculkWhipDamage.canUse(p.experienceLevel))return;
        Local l=local(p,h);if(l.pending!=Long.MIN_VALUE&&now-l.pending<=60)return;
        int period=WhipHandUtil.attackPeriodTicks(p,ModItems.SCULK_WHIP.get(),1);nextSend=now+period;
        l.correction=null;l.pending=now;
        ForgePacketBridge.sendToServer(new SculkWhipNetwork.Swing(h,now));
    }
    public static void tick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;var mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null){clear();return;}long now=mc.level.getGameTime();if(now<lastLevelTime)clear();lastLevelTime=now;
        TRACKS.entrySet().removeIf(e->now-e.getValue().received>20||mc.level.getEntity(e.getKey())==null);
        SculkTentacleAudio.tick(now);
        var h=WhipHandUtil.usableHand(mc.player,ModItems.SCULK_WHIP.get());if(h==null||!mc.player.isAlive()||mc.player.isSpectator()){SculkTentacleAudio.remove(mc.player.getId());local=null;return;}
        if(mc.isPaused())return;
        if(!com.betterwhips.sculk.SculkWhipDamage.canUse(mc.player.experienceLevel))local(mc.player,h).pending=Long.MIN_VALUE;
        if(mc.screen==null&&mc.isWindowActive()&&mc.player.isAlive()&&!mc.player.isSpectator()&&WhipInput.held(mc,h))request(mc.player,h);
        Local l=local(mc.player,h);double before=l.motion.solver.length;
        l.tick(now);
        SculkTentacleAudio.update(mc.player.getId(),h,before,l.motion.solver.length,l.motion.solver.points[l.motion.solver.first()],now);
    }
    private static void clear(){SculkTentacleAudio.clear();TRACKS.clear();local=null;nextSend=Long.MIN_VALUE;lastLevelTime=Long.MIN_VALUE;}
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event){clear();}
    public static void firstPerson(PoseStack pose,Player p,HumanoidArm arm,float partial,float equip){
        Visual v=visual(p,arm,partial);double age=v==null?999:v.age(),windup=v==null?0:v.windup();
        float side=arm==HumanoidArm.RIGHT?1:-1,sw=(float)SculkWhipMotion.lift(age,windup),yaw=v==null?0:(float)(v.sign()*SculkWhipMotion.sweep(age,windup));
        float thrust=v!=null&&v.thrust()?(float)SculkWhipMotion.thrustPose(age):0;
        if(v!=null&&v.thrust()){sw=0;yaw=0;}else{sw*=.22f;yaw*=.24f;}
        WhipFirstPersonFov.applyToViewModel(pose);pose.translate(side*(.56f-.12f*thrust)+yaw*.30f,-.52f-equip*.6f+sw*.18f+.10f*thrust,-.72f-sw*.20f-.12f*thrust);
        pose.mulPose(Axis.YP.rotationDegrees(side*42*(1-thrust)+60*yaw));pose.mulPose(Axis.XP.rotationDegrees(-22-65*sw-68*thrust));pose.mulPose(Axis.ZP.rotationDegrees(-side*8*(1-thrust)-20*yaw));
    }
    public static void thirdPerson(Player p,HumanoidArm arm,ModelPart part,ModelPart sleeve,float partial){
        Visual v=visual(p,arm,partial);double age=v==null?999:v.age(),windup=v==null?0:v.windup();
        float side=arm==HumanoidArm.RIGHT?1:-1,sw=(float)SculkWhipMotion.lift(age,windup),yaw=v==null?0:(float)(v.sign()*SculkWhipMotion.sweep(age,windup));
        float thrust=v!=null&&v.thrust()?(float)SculkWhipMotion.thrustPose(age):0;
        if(v!=null&&v.thrust()){sw=0;yaw=0;}else{sw*=.22f;yaw*=.24f;}
        part.xRot=-.38f-1.1f*sw-1.19f*thrust;part.yRot=side*.1f*(1-thrust)+.85f*yaw;part.zRot=side*(.08f+.28f*sw)*(1-thrust);sleeve.copyFrom(part);
    }
}

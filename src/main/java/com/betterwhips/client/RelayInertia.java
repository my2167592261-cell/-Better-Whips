package com.betterwhips.client;

import com.betterwhips.relay.RelayMotion;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import java.util.Map;
import java.util.WeakHashMap;

final class RelayInertia {
    private static final Map<Player,RelayInertia> CACHE=new WeakHashMap<>();
    private double last=Double.NaN,yaw,pitch;
    private Vec3 anchor;
    double stride,move,run;
    private double distance;
    private final RelayMotion[] priorPose=new RelayMotion[2];
    RelayMotion transition(RelayClient.State state,RelayMotion pose,com.betterwhips.relay.RelayNet.Frame action,
            boolean first,double time,double blend){
        int view=first?1:0;
        if(state!=null){
            if(state.previous[view]==null)state.previous[view]=priorPose[view];
            pose=state.transition(pose,action,first,time,blend);
        }
        priorPose[view]=pose;
        return pose;
    }
    final RelayFlex links=new RelayFlex(),cameraLinks=new RelayFlex();
    float heading,tilt,side,rise,advance,roll;
    static RelayInertia sample(Player p,float partial,double time){
        var s=CACHE.computeIfAbsent(p,ignored->new RelayInertia());
        if(time==s.last)return s;
        Vec3 pos=p.getPosition(partial);
        double y=p.getViewYRot(partial),x=p.getViewXRot(partial),dt=time-s.last;
        if(s.anchor==null||dt<=0||dt>3||pos.distanceToSqr(s.anchor)>12){
            s.anchor=pos;s.yaw=y;s.pitch=x;s.links.reset();s.cameraLinks.reset();dt=0;
        }else{

            double turn=Math.exp(-dt/2.6);
            s.yaw=y+Mth.wrapDegrees(s.yaw-y)*turn;
            s.pitch=x+(s.pitch-x)*turn;
            s.anchor=s.anchor.lerp(pos,1-Math.exp(-dt/1.95));
        }
        double steps=p.walkAnimation.position(partial);
        boolean grounded=p.onGround()&&!p.getAbilities().flying&&!p.isPassenger()&&!p.isFallFlying()&&!p.isSwimming();
        boolean walking=grounded&&p.walkAnimation.speed(partial)>(s.move>0?.044:.085);
        if(dt==0){
            s.move=walking?1:0;s.run=walking&&p.isSprinting()?1:0;
            s.stride=grounded?steps*.106:0;
            s.priorPose[0]=s.priorPose[1]=null;
        }else{

            if(walking)s.stride=(s.stride+Math.max(0,Math.min(dt*1.4,steps-s.distance))*.106)%1;
            s.move=Math.max(0,Math.min(1,s.move+(walking?dt/7:-dt/(grounded?6:3))));
            s.run=Math.max(0,Math.min(1,s.run+(walking&&p.isSprinting()?dt/5:-dt/5)));
        }
        s.distance=steps;
        s.last=time;
        double a=Math.toRadians(y),sin=Math.sin(a),cos=Math.cos(a);
        var delta=s.anchor.subtract(pos);
        float lateral=(float)Math.tanh((-cos*delta.x-sin*delta.z)*2.2);
        float forward=(float)Math.tanh((cos*delta.z-sin*delta.x)*2.2);
        float vertical=(float)Math.tanh(delta.y*2.6);
        s.heading=(float)Math.tanh(Mth.wrapDegrees(s.yaw-y)/30)*18+lateral*5.6f;
        s.tilt=(float)Math.tanh((s.pitch-x)/23)*11-vertical*5+forward*3;
        s.side=.11f*lateral;s.rise=.093f*vertical;s.advance=.125f*forward;
        s.roll=-s.heading*.008f-lateral*.057f;
        return s;
    }
    static float weight(RelayMotion pose,boolean first){
        double active=pose.slam||pose.casting?pose.drive:pose.attack?
            RelayMotion.ease(pose.t/.26)*RelayMotion.ease((1-pose.t)/.23):0;
        return (float)((first?.72:1)*(1-active));
    }
}

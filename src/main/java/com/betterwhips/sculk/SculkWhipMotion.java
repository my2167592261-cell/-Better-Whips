package com.betterwhips.sculk;

import com.betterwhips.item.WhipHandUtil;
import com.betterwhips.physics.WhipBlockCollision;
import com.betterwhips.physics.WhipMomentumContinuity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Shared simulation: the server owns hits; the local player predicts the very same motion. */
public final class SculkWhipMotion {
    public static final long NEVER=-1000000;
    public static final double IDLE=88.8; // 4.44 seconds, evaluated at substep resolution
    public static final int STROKE=7, FOLLOW=3, RECOVERY=5;
    public static final double THRUST_DURATION=13; // two ticks to open, eleven to feed
    public boolean thrust, thrustBlocked;
    public final SculkWhipSolver solver;
    public long attack=NEVER, muscleSeed;
    public long lastActivity=NEVER;
    public int sign=1;
    public boolean carry;
    public double windup=0;
    public Vec3 aim, previousRoot;
    private Vec3 socketOffset, socketAxis, previousAxis;
    private long socketTick=NEVER;
    public void captureSocket(Vec3 offset,Vec3 axis,long now){
        if(offset==null||axis==null||!Double.isFinite(offset.x+offset.y+offset.z+axis.x+axis.y+axis.z)||offset.lengthSqr()>6.25||axis.lengthSqr()<.5||axis.lengthSqr()>1.5)return;
        socketOffset=offset;socketAxis=axis.normalize();socketTick=now;
    }
    private boolean fresh(long now){return socketOffset!=null&&now-socketTick>=0&&now-socketTick<=3;}
    public float open;
    public final Vec3[][] samples=new Vec3[SculkWhipSolver.SUBSTEPS+1][];
    public final double[] lengths=new double[samples.length], openings=new double[samples.length];
    public SculkWhipMotion(Player p,InteractionHand hand){
        aim=p.getLookAngle().normalize();previousRoot=root(p,hand,999);previousAxis=axis(aim,999);solver=new SculkWhipSolver(previousRoot);
        for(int i=0;i<samples.length;i++)samples[i]=solver.points.clone();
    }
    public void begin(Player p,InteractionHand hand,long now){
        aim=p.getLookAngle().normalize();
        thrust=solver.length<=1e-6;thrustBlocked=false;
        // Use the same momentum continuation test as SpineWhipPhysics on a fully deployed rope.
        var continuation=solver.length>10.75?WhipMomentumContinuity.analyze(solver.points,solver.previous,SculkWhipSolver.DT,aim,WhipHandUtil.arm(p,hand)):WhipMomentumContinuity.Continuation.NONE;
        carry=continuation.active();
        // Prefer the side where the deployed distal rope actually is. Momentum alone
        // can point away from that side (e.g. after bouncing off a wall).
        double lateral=0;int count=0;
        Vec3 side=side(aim);
        for(int i=Math.max(solver.first()+2,SculkWhipSolver.SEGMENTS/2);i<SculkWhipSolver.POINTS;i++){
            lateral+=solver.points[i].subtract(p.getEyePosition()).dot(side);count++;
        }
        if(!thrust&&count>0&&Math.abs(lateral/count)>.6)sign=lateral>0?-1:1;
        else sign=carry?(int)(continuation.swingSign()*(WhipHandUtil.arm(p,hand)==HumanoidArm.RIGHT?1:-1)):-sign;
        // Cold draw uses a separate guided thrust; subsequent swings use the existing windup.
        windup=thrust?0:Math.max(3,Math.min(11,(SculkWhipSolver.LENGTH-solver.length)-1+(1-open)*1.5));
        attack=now;muscleSeed=now;lastActivity=now;solver.beginAttack();
    }
    public double duration(){return thrust?THRUST_DURATION:windup+STROKE+FOLLOW+RECOVERY;}
    public static double thrustPose(double age){return 0;}
    public double hitDuration(){return Math.max(18,duration()+2);}
    public static Vec3 side(Vec3 f){Vec3 r=new Vec3(-f.z,0,f.x);return r.lengthSqr()<1e-7?new Vec3(1,0,0):r.normalize();}
    private static double clamp(double t){return Math.max(0,Math.min(1,t));}
    private static double smooth(double t){t=clamp(t);return t*t*(3-2*t);}
    /** Hold the end pose during inertial follow-through; recover separately and slowly. */
    public static double sweep(double age,double windup){
        if(age<0)return 0;
        if(age<windup)return -smooth(age/Math.max(.001,windup));
        double a=age-windup;
        if(a<STROKE){double phase=smooth(a/STROKE);return -1+2*phase;}
        if(a<STROKE+FOLLOW)return 1;
        return 1-smooth((a-STROKE-FOLLOW)/RECOVERY);
    }
    public static double lift(double age,double windup){
        if(age<0||age>=windup+STROKE+FOLLOW+RECOVERY)return 0;
        if(age<windup)return .24*smooth(age/Math.max(.001,windup));
        double a=age-windup;
        if(a<STROKE)return .24+.76*Math.sin(Math.PI*a/STROKE);
        if(a<STROKE+FOLLOW)return .24;
        return .24*(1-smooth((a-STROKE-FOLLOW)/RECOVERY));
    }
    public Vec3 axis(Vec3 f,double age){
        if(thrust&&age>=0&&age<THRUST_DURATION+3){double blend=thrustPose(age);return f.add(0,.24*(1-blend),0).normalize();}
        double yaw=sign*sweep(age,windup)*.25;
        return f.scale(Math.cos(yaw)).add(side(f).scale(Math.sin(yaw))).add(0,.24+.05*lift(age,windup),0).normalize();
    }
    public Vec3 root(Player p,InteractionHand hand,double age){
        Vec3 f=age>=0&&age<duration()?aim:p.getLookAngle().normalize(),r=side(f);double arm=WhipHandUtil.arm(p,hand)==HumanoidArm.RIGHT?1:-1;
        double sw=thrust?0:lift(age,windup),yaw=thrust?0:sign*sweep(age,windup);
        return p.getEyePosition().add(0,-.55,0).add(r.scale(arm*.38+yaw*.10)).add(f.scale(.30+sw*.10)).add(0,.05*sw,0).add(axis(f,age).scale(.65));
    }
    @FunctionalInterface public interface HitStep {void accept(Vec3[] old);}
    public void tick(Player p,InteractionHand hand,long now,HitStep hit){
        double age=now-attack;
        Vec3 r=fresh(now)?p.getEyePosition().add(socketOffset):root(p,hand,age);
        Vec3 nextAxis=fresh(now)?socketAxis:axis(age<duration()?aim:p.getLookAngle().normalize(),age);
        if(r.distanceToSqr(previousRoot)>16){
            // A camera/socket discontinuity must not silently delete deployed material.
            solver.translate(r.subtract(previousRoot));previousRoot=r;previousAxis=nextAxis;
        }
        samples[0]=solver.points.clone();lengths[0]=solver.length;openings[0]=open;
        var cache=new WhipBlockCollision.TickCache();
        for(int k=0;k<SculkWhipSolver.SUBSTEPS;k++){
            double frac=(k+1.0)/SculkWhipSolver.SUBSTEPS,a=age-1+frac;
            // A button release or the end of the swing animation does not retract the rope.
            // On the tick of a new attack, keep already deployed material even for a<0.
            double idleAge=now-lastActivity-1+frac;
            boolean extended=lastActivity!=NEVER&&idleAge<IDLE;
            if(extended)open=Math.min(1,open+.5f/SculkWhipSolver.SUBSTEPS);
            else if(solver.length<=1e-6)open=Math.max(0,open-.5f/SculkWhipSolver.SUBSTEPS);
            double target=extended&&open>=1?SculkWhipSolver.LENGTH:0;
            Vec3 origin=previousRoot.lerp(r,frac);
            Vec3 axis=previousAxis.lerp(nextAxis,frac).normalize();if(axis.lengthSqr()<1e-8)axis=nextAxis;
            // Active muscle stroke includes controlled follow-through; recovery is passive.
            boolean strike=!thrust&&a>=0&&a<windup+STROKE+FOLLOW;
            // Cold draw and inertial follow-through can both contact, not only the seven-tick stroke.
            Vec3[] old=hit!=null&&a>=0&&a<=hitDuration()&&(thrust||a>=windup)?solver.points.clone():null;
            if(thrust&&target>0&&a>=0&&a<=THRUST_DURATION+1&&solver.length<SculkWhipSolver.LENGTH-1e-7&&!thrustBlocked){
                thrustBlocked=!solver.thrustStep(p.level(),p,origin,axis,aim,sign,cache);
            }else if(solver.length>0||target>0){
                // A blocked initial thrust stops feeding instead of repeatedly piercing the obstruction.
                if(thrust&&thrustBlocked&&extended)target=solver.length;
                solver.step(p.level(),p,origin,axis,aim,target,now-1+frac,strike,sign,a,windup,muscleSeed,cache);
            }
            else solver.reset(origin);
            if(old!=null&&solver.length>.15)hit.accept(old);
            samples[k+1]=solver.points.clone();lengths[k+1]=solver.length;openings[k+1]=open;
        }
        previousRoot=r;previousAxis=nextAxis;
    }
    /** Apply a modest translation-covariant correction, preserving the velocity field. */
    public void reconcile(Vec3[] authoritative,double remoteLength){
        if(thrust&&thrustBlocked&&Math.abs(remoteLength-solver.length)>.26){
            Vec3 localRoot=solver.points[solver.first()],delta=localRoot.subtract(authoritative[0]);
            solver.length=Math.max(0,Math.min(SculkWhipSolver.LENGTH,remoteLength));
            for(int i=0;i<solver.points.length;i++){solver.points[i]=authoritative[i].add(delta);solver.previous[i]=solver.points[i];}
            return;
        }
        if(Math.abs(remoteLength-solver.length)>.26||solver.length<.25)return;
        int first=solver.first();Vec3 rootDelta=solver.points[first].subtract(authoritative[0]);
        for(int i=first+2;i<solver.points.length;i++){
            Vec3 delta=authoritative[i].add(rootDelta).subtract(solver.points[i]);
            double d=delta.length();if(d<.12)continue;
            Vec3 correction=delta.scale(Math.min(.24,.24/d));
            solver.points[i]=solver.points[i].add(correction);solver.previous[i]=solver.previous[i].add(correction);
        }
    }
}

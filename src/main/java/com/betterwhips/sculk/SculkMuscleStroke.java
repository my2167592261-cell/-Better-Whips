package com.betterwhips.sculk;

import net.minecraft.world.phys.Vec3;

/** Active muscle-shaped, fixed-length attack chain. Each strike is generated from its seed,
 * not a recorded animation or a position servo on the free rope. */
final class SculkMuscleStroke {
    private Vec3[] initialDirections;
    void reset(){initialDirections=null;}
    private static double clamp(double v,double min,double max){return Math.max(min,Math.min(max,v));}
    private static double smooth(double t){t=clamp(t,0,1);return t*t*(3-2*t);}
    private static double random(long seed,int salt){long z=seed+0x9e3779b97f4a7c15L*salt;z=(z^(z>>>30))*0xbf58476d1ce4e5b9L;z=(z^(z>>>27))*0x94d049bb133111ebL;return ((z^(z>>>31))>>>11)*0x1.0p-53;}
    static Vec3 mixDirection(Vec3 a,Vec3 b,double t){
        if(t<=0)return a;if(t>=1)return b;
        double dot=clamp(a.dot(b),-1,1);Vec3 tangent=b.subtract(a.scale(dot));
        if(tangent.lengthSqr()<1e-10){if(dot>0)return a;tangent=a.cross(Math.abs(a.y)<.9?new Vec3(0,1,0):new Vec3(1,0,0));}
        double angle=Math.acos(dot)*t;return a.scale(Math.cos(angle)).add(tangent.normalize().scale(Math.sin(angle))).normalize();
    }
    private static double hermite(double a,double b,double va,double vb,double t,double duration){
        double t2=t*t,t3=t2*t;return (2*t3-3*t2+1)*a+(t3-2*t2+t)*duration*va+(-2*t3+3*t2)*b+(t3-t2)*duration*vb;
    }
    private static double rest(int i,int first,double length){return i==first?length-(SculkWhipSolver.SEGMENTS-i-1)*SculkWhipSolver.STEP:SculkWhipSolver.STEP;}
    Vec3[] pose(Vec3[] current,int first,double length,Vec3 root,Vec3 axis,Vec3 eye,Vec3 aim,double age,double windup,int sign,long seed){
        int n=SculkWhipSolver.SEGMENTS;Vec3[] out=current.clone();
        if(initialDirections==null){initialDirections=new Vec3[n];Vec3 last=axis;for(int i=0;i<n;i++){Vec3 d=current[i+1].subtract(current[i]).normalize();if(d.lengthSqr()>1e-8)last=d;initialDirections[i]=last;}}
        Vec3 forward=aim.normalize();Vec3 horizontal=SculkWhipMotion.side(forward),normal=forward.cross(horizontal).normalize();
        double tilt=Math.toRadians((random(seed,1)*2-1)*36),back=Math.toRadians(78+random(seed,2)*18),end=Math.toRadians(85+random(seed,3)*22);
        Vec3 side=horizontal.scale(Math.cos(tilt)*sign).add(normal.scale(Math.sin(tilt)*sign));
        double progress=(age-windup)/SculkWhipMotion.STROKE;
        double angle,stretch,blend=1;
        double tail=Math.toRadians(17),halfStroke=SculkWhipMotion.STROKE*.5, crossVelocity=(back+end)/SculkWhipMotion.STROKE*1.45, endVelocity=2*tail/SculkWhipMotion.FOLLOW;
        if(progress<0){double w=smooth(age/Math.max(1,windup));angle=-back;stretch=.68+random(seed,4)*.07;blend=w;}
        else if(progress<=1){
            // Ease into the stroke, cross the aim ray with maximum speed, and continue beyond it.
            angle=progress<.5?hermite(-back,0,0,crossVelocity,progress*2,halfStroke):hermite(0,end,crossVelocity,endVelocity,(progress-.5)*2,halfStroke);
            double peak=Math.pow(Math.sin(Math.PI*progress),2);stretch=.72+.245*peak;
        }else{
            double f=clamp((age-windup-SculkWhipMotion.STROKE)/SculkWhipMotion.FOLLOW,0,1);
            angle=end+tail*(1-(1-f)*(1-f));stretch=.72-.04*smooth(f);
        }
        // Match the drawn-back pose continuously at the start of the stroke.
        if(progress>=0&&progress<=.5){double base=.68+random(seed,4)*.07;stretch=base+(.965-base)*Math.pow(Math.sin(Math.PI*progress),2);}
        Vec3 direction=forward.scale(Math.cos(angle)).add(side.scale(Math.sin(angle))).normalize();
        for(int i=0;i<=first;i++)out[i]=root;
        out[first+1]=root.add(axis.scale(rest(first,first,length)));
        // Give the socket a smooth, short neck, then solve the rest as a broad muscle arc.
        int anchor=Math.min(n,first+4);Vec3 tangent=axis;
        for(int i=first+1;i<anchor;i++){
            Vec3 desired=mixDirection(axis,direction,(i-first)/4.0);
            tangent=SculkWhipSolver.limitDirection(desired,tangent,Math.toRadians(26+12*(i-first-1)));
            out[i+1]=out[i].add(tangent.scale(rest(i,first,length)));
        }
        if(anchor==n)return out;
        double remaining=(n-anchor)*SculkWhipSolver.STEP;Vec3 start=out[anchor],offset=start.subtract(eye);
        double along=offset.dot(direction),perp2=Math.max(0,offset.lengthSqr()-along*along);
        double wanted=remaining*stretch;
        double rayDistance=along+Math.sqrt(Math.max(0,wanted*wanted-perp2));
        Vec3 goal=eye.add(direction.scale(Math.max(.25,rayDistance)));
        Vec3 chord=goal.subtract(start);double distance=chord.length();Vec3 chordDir=distance>1e-8?chord.scale(1/distance):direction;
        if(distance>remaining*.995){distance=remaining*.995;goal=start.add(chordDir.scale(distance));}
        // Circular-arc seed: low-frequency curvature over the whole body, not independent noisy links.
        Vec3 strokeTangent=forward.scale(-Math.sin(angle)).add(side.scale(Math.cos(angle)));
        Vec3 bend=strokeTangent.subtract(chordDir.scale(strokeTangent.dot(chordDir)));
        if(bend.lengthSqr()<1e-8)bend=normal.subtract(chordDir.scale(normal.dot(chordDir)));
        bend=bend.normalize().scale(-1);
        double lo=0,hi=2.9;for(int k=0;k<18;k++){double mid=(lo+hi)*.5;if(Math.sin(mid)/mid>distance/remaining)lo=mid;else hi=mid;}
        double half=(lo+hi)*.5;
        for(int i=anchor;i<n;i++){
            double u=(i-anchor+.5)/(n-anchor),theta=half*(1-2*u);
            Vec3 desired=chordDir.scale(Math.cos(theta)).add(bend.scale(Math.sin(theta))).normalize();
            double maxTurn=Math.toRadians(i==anchor?38:12);tangent=SculkWhipSolver.limitDirection(desired,tangent,maxTurn);
            out[i+1]=out[i].add(tangent.scale(SculkWhipSolver.STEP));
        }
        // Solve the complete destination pose even during windup, then blend joint directions.
        {
            for(int pass=0;pass<16;pass++){
                out[n]=goal;
                for(int i=n-1;i>=anchor;i--){Vec3 d=out[i].subtract(out[i+1]).normalize();if(d.lengthSqr()<1e-8)d=chordDir.scale(-1);out[i]=out[i+1].add(d.scale(SculkWhipSolver.STEP));}
                out[anchor]=start;tangent=start.subtract(out[anchor-1]).normalize();
                for(int i=anchor;i<n;i++){Vec3 d=out[i+1].subtract(out[i]).normalize();if(d.lengthSqr()<1e-8)d=tangent;d=SculkWhipSolver.limitDirection(d,tangent,Math.toRadians(i==anchor?38:12));out[i+1]=out[i].add(d.scale(SculkWhipSolver.STEP));tangent=d;}
                if(out[n].distanceToSqr(goal)<1e-6)break;
            }
        }
        if(blend<1){
            Vec3[] target=out.clone();tangent=axis;
            for(int i=first+1;i<n;i++){
                Vec3 desired=mixDirection(initialDirections[i],target[i+1].subtract(target[i]).normalize(),blend);
                double maxTurn=Math.toRadians(i<first+4?26+12*(i-first-1):i==anchor?38:12);
                tangent=SculkWhipSolver.limitDirection(desired,tangent,maxTurn);
                out[i+1]=out[i].add(tangent.scale(rest(i,first,length)));
            }
        }
        return out;
    }
}

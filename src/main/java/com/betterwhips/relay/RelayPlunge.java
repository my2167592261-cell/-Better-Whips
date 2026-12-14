package com.betterwhips.relay;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import static java.lang.Math.*;

public final class RelayPlunge {
    public static final double START=.5, END=.70, INITIAL=.102, LIMIT=1.32;
    public static double drop(double phase){
        double u=max(0,min(1,(phase-START)/(END-START)));
        return INITIAL+(LIMIT-INITIAL)*u*(2-u);
    }

    public static Vec3 view(Entity e,float partial){
        double yaw=toRadians(e.getViewYRot(partial)),pitch=toRadians(e.getViewXRot(partial));
        double h=max(.0002,cos(pitch));
        return new Vec3(-sin(yaw)*h,-sin(pitch),cos(yaw)*h).normalize();
    }
    public static Vec3 pivot(Entity p){return p.getEyePosition().add(0,-.46,0);}

    public static Vec3 aim(Entity p){
        Vec3 look=view(p,1);
        return grounded(p)?groundAim(p,look):look;
    }
    public static boolean grounded(Entity p){return p.onGround()&&p.getViewXRot(1)>=0;}

    public static Vec3 groundAim(Entity p,Vec3 look){
        Vec3 start=pivot(p);
        double height=start.y-p.getY();
        if(height<=0||height>=RelayRules.Q_REACH)return look;
        double elevation=INITIAL-asin(min(1,(height+.002)/RelayRules.Q_REACH));
        double yaw=atan2(-look.x,look.z);
        return new Vec3(-sin(yaw)*cos(elevation),sin(elevation),cos(yaw)*cos(elevation));
    }
    public static Vec3 vector(Vec3 aim,double down){
        double h=atan2(aim.z,aim.x);
        double a=max(-PI*.5,atan2(aim.y,aim.horizontalDistance())-down);
        return new Vec3(cos(h)*cos(a),sin(a),sin(h)*cos(a));
    }
    public static BlockHitResult cast(Entity p,Vec3 aim,double down){
        var from=pivot(p);
        Vec3 end=from.add(vector(aim,down).scale(RelayRules.Q_REACH));
        return p.level().clip(new ClipContext(from,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
    }

    public record Sweep(double start,double end,int steps){
        public double angle(int index){return start+(end-start)*index/steps;}
    }
    public static Sweep sweep(int tick,int duration){
        double lo=drop((tick-1.)/duration),hi=drop(tick/(double)duration);
        return new Sweep(lo,hi,max(1,(int)ceil((hi-lo)*24)));
    }
    public static BlockHitResult preview(Entity owner,Vec3 aim,int duration){
        for(int tick=duration/2;tick<=round(duration*END);tick++){
            Sweep arc=sweep(tick,duration);
            for(int i=1;i<=arc.steps();i++){
                BlockHitResult hit=cast(owner,aim,arc.angle(i));
                if(hit.getType()==HitResult.Type.BLOCK)return hit;
            }
        }
        return null;
    }

    public static Vec3 contact(AABB box,Vec3 from,Vec3 to){
        Vec3 d=to.subtract(from);
        double len=d.length();
        if(len<1.e-6)return null;
        Vec3 axis=d.scale(1/len),center=box.getCenter().subtract(from);
        double x=box.getXsize()*.5,y=box.getYsize()*.5,z=box.getZsize()*.5;
        double mid=axis.dot(center),extent=abs(axis.x)*x+abs(axis.y)*y+abs(axis.z)*z;
        if(mid+extent<0||mid-extent>len)return null;
        double planar=d.horizontalDistance();
        if(planar<1.e-6){
            double dx=max(0,abs(center.x)-x),dz=max(0,abs(center.z)-z);
            if(hypot(dx,dz)>RelayRules.Q_HALF_WIDTH)return null;
        }else{
            double fx=d.x/planar,fz=d.z/planar;
            double depth=center.x*fx+center.z*fz,pad=abs(fx)*x+abs(fz)*z;
            if(depth+pad<0||depth-pad>planar)return null;
            double side=abs(center.x*fz-center.z*fx)-abs(fz)*x-abs(fx)*z;
            double far=min(1,(depth+pad)/planar);
            if(side>RelayRules.Q_HALF_WIDTH*(.57+.43*far))return null;
        }
        double first=max(0,(mid-extent)/len),last=min(1,(mid+extent)/len);
        double minY=from.y+min(d.y*first,d.y*last),maxY=from.y+max(d.y*first,d.y*last);
        if(box.maxY<minY-1.2*RelayRules.SIZE||box.minY>maxY+1.2*RelayRules.SIZE)return null;
        Vec3 q=from.add(d.scale(max(0,min(1,mid/len))));
        return new Vec3(max(box.minX,min(box.maxX,q.x)),max(box.minY,min(box.maxY,q.y)),max(box.minZ,min(box.maxZ,q.z)));
    }

    public record Mark(Vec3 normal,Vec3 forward,Vec3 right,double length){
        public Vec3 radial(double angle){return right.scale(cos(angle)).add(forward.scale(sin(angle)));}
        public double halfWidth(){return min(RelayRules.Q_HALF_WIDTH,length*.292);}
        public Vec3 origin(Vec3 tip,double lift){return tip.add(normal.scale(lift)).subtract(forward.scale(length));}
    }
    public static Mark mark(Vec3 delta,Vec3 normal,Vec3 aim){
        boolean wall=abs(normal.y)<.5;
        Vec3 forward;
        if(wall){

            forward=new Vec3(0,delta.y>1e-5?1:-1,0);
        }else{
            Vec3 flat=delta.horizontalDistance()>1e-5?delta:aim;
            double l=flat.horizontalDistance();
            forward=l>1e-8?new Vec3(flat.x/l,0,flat.z/l):new Vec3(0,0,1);
        }
        double span=min(RelayRules.Q_REACH,max(wall?3.1:2.25,abs(delta.dot(forward))));
        return new Mark(normal,forward,normal.cross(forward),span);
    }
    public static double stopAngle(Vec3 aim,Vec3 displacement){
        return max(INITIAL,min(LIMIT,atan2(aim.y,aim.horizontalDistance())-
            atan2(displacement.y,displacement.horizontalDistance())));
    }
}

package com.betterwhips.relay;

import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;
import static com.betterwhips.relay.RelayRules.*;

public final class RelayBounds {
    private RelayBounds(){}
    static double radius(double width){return max(.02,RADIUS-width*sqrt(.5)-.016);}
    static double bottom(Vec3 center){return center.y-HEIGHT+.016;}
    static double top(Vec3 center,double h){return max(bottom(center),center.y+HEIGHT-h-.016);}
    public static boolean inside(Vec3 c,double w,double h,double x,double y,double z){
        double dx=x-c.x,dz=z-c.z,r=radius(w);
        return dx*dx+dz*dz<=r*r&&y>=bottom(c)&&y<=top(c,h);
    }
    public static Vec3 project(Vec3 c,double w,double h,Vec3 p,double inset){
        double dx=p.x-c.x,dz=p.z-c.z;
        double d=hypot(dx,dz),r=max(.001,radius(w)-inset);
        double lo=bottom(c),hi=top(c,h);
        double v=min(inset,(hi-lo)*.5);
        double y=max(lo+v,min(hi-v,p.y));
        if(!Double.isFinite(d)||!Double.isFinite(y))return new Vec3(c.x,(lo+hi)*.5,c.z);
        return d<=r?new Vec3(p.x,y,p.z):new Vec3(c.x+dx*(r/d),y,c.z+dz*(r/d));
    }
    public static Vec3 move(Vec3 c,double w,double h,Vec3 p,Vec3 velocity){
        Vec3 next=p.add(velocity);
        if(inside(c,w,h,next.x,next.y,next.z))return velocity;
        Vec3 clamped=project(c,w,h,next,.0001);
        return clamped.subtract(p);
    }
    public static Vec3 inward(Vec3 c,double w,double h,Vec3 p,Vec3 velocity,boolean push){
        double x=p.x-c.x,z=p.z-c.z,d=hypot(x,z),vy=velocity.y;
        double recoil=push?.12:0;
        if(p.y<bottom(c)+.42)vy=max(vy,recoil);
        else if(p.y>top(c,h)-.42)vy=min(vy,-recoil);
        if(d<.00001||d<radius(w)-.42)return new Vec3(velocity.x,vy,velocity.z);
        x/=d;z/=d;
        double out=max(0,velocity.x*x+velocity.z*z+recoil);
        return new Vec3(velocity.x-out*x,vy,velocity.z-out*z);
    }
}

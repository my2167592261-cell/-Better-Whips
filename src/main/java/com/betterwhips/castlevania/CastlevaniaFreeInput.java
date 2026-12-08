package com.betterwhips.castlevania;

import net.minecraft.world.phys.Vec3;

public final class CastlevaniaFreeInput {
    private static final Vec3 UP=new Vec3(0,1,0);
    private Vec3 normal,horizontal,vertical;
    private double x,y;
    private Vec3 impulse=Vec3.ZERO;

    public CastlevaniaFreeInput(Vec3 forward){
        orient(forward);
    }

    public void orient(Vec3 facing){
        Vec3 forward=new Vec3(facing.x,0,facing.z).normalize();
        if(forward.lengthSqr()<1e-8)forward=new Vec3(0,0,1);
        Vec3 right=forward.cross(UP).normalize();
        normal=forward;horizontal=right;vertical=UP;
    }

    public void move(double dx,double dy){
        if(!Double.isFinite(dx)||!Double.isFinite(dy))return;
        dx=Math.max(-160,Math.min(160,dx));dy=Math.max(-160,Math.min(160,dy));
        x+=dx*.022;y+=dy*.022;
        double r=Math.hypot(x,y);if(r>1){x/=r;y/=r;}
        impulse=impulse.add(horizontal.scale(dx*.025)).add(vertical.scale(dy*.025));
        double l=impulse.length();if(l>1)impulse=impulse.scale(1/l);
    }

    public Vec3 axis(){return normal.scale(.46).add(horizontal.scale(x)).add(vertical.scale(y)).normalize();}
    public Vec3 takeForce(){Vec3 v=impulse;impulse=Vec3.ZERO;return v;}
}

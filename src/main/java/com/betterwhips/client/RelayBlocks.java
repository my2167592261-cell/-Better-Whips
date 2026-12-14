package com.betterwhips.client;

import com.betterwhips.physics.WhipBlockCollision;
import com.betterwhips.relay.RelayMotion;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.List;
import static java.lang.Math.*;

final class RelayBlocks {
    private static final int N=RelayMotion.links();
    private static final Vec3 UP=new Vec3(0,1,0);
    private static final double SKIN=WhipBlockCollision.CONTACT_SKIN;
    interface Shapes {List<AABB> at(int x,int y,int z);}
    private static final class World implements Shapes {
        private Level level;
        private final WhipBlockCollision.TickCache cache=new WhipBlockCollision.TickCache();
        private final BlockPos.MutableBlockPos cursor=new BlockPos.MutableBlockPos();
        World(Level level){this.level=level;}
        public List<AABB> at(int x,int y,int z){
            return cache.collisionBoxes(level,cursor.set(x,y,z));
        }
    }
    record Basis(Vec3 right,Vec3 up,Vec3 forward){
        static Basis view(double heading,double pitch){
            double h=toRadians(heading),e=toRadians(pitch);
            Vec3 r=new Vec3(-cos(h),0,-sin(h)),f=new Vec3(-sin(h),0,cos(h));
            return new Basis(r,UP.scale(cos(e)).add(f.scale(sin(e))),f.scale(cos(e)).subtract(UP.scale(sin(e))));
        }
        Basis offset(double yaw,double pitch){
            double a=toRadians(yaw),b=toRadians(pitch);
            Vec3 f=forward.scale(cos(a)).add(right.scale(sin(a)));
            return new Basis(right.scale(cos(a)).subtract(forward.scale(sin(a))),
                up.scale(cos(b)).add(f.scale(sin(b))),f.scale(cos(b)).subtract(up.scale(sin(b))));
        }
        Vec3 vector(double x,double y,double z){return right.scale(x).add(up.scale(y)).add(forward.scale(z));}
        Vec3 direction(double a,double b){return vector(sin(a)*cos(b),sin(b),cos(a)*cos(b));}
    }
    private World world;
    private long tick;
    private double last=Double.NaN;
    private final Vec3[] previous=new Vec3[N+1];
    final Vec3[] nodes=new Vec3[N+1];
    final double[] yaw=new double[N],pitch=new double[N];
    private final double[] bend=new double[N];
    boolean active;
    double bank;
    private record Hit(Vec3 n,Vec3 point,double t){}
    void clear(){
        active=false;last=Double.NaN;world=null;
        java.util.Arrays.fill(bend,0);
    }

    private static Hit trace(Shapes field,Vec3 start,Vec3 end,double radius){
        int lx=(int)floor(min(start.x,end.x)-radius),hx=(int)floor(max(start.x,end.x)+radius);
        int ly=(int)floor(min(start.y,end.y)-radius)-1,hy=(int)floor(max(start.y,end.y)+radius);
        int lz=(int)floor(min(start.z,end.z)-radius),hz=(int)floor(max(start.z,end.z)+radius);
        Hit best=null;
        for(int x=lx;x<=hx;x++)for(int z=lz;z<=hz;z++)for(int y=ly;y<=hy;y++){
            var boxes=field.at(x,y,z);
            for(int j=0;j<boxes.size();j++){
                AABB box=boxes.get(j);
                if(max(start.x,end.x)<box.minX-radius||min(start.x,end.x)>box.maxX+radius||
                   max(start.y,end.y)<box.minY-radius||min(start.y,end.y)>box.maxY+radius||
                   max(start.z,end.z)<box.minZ-radius||min(start.z,end.z)>box.maxZ+radius)continue;
                var entry=WhipBlockCollision.sweepPointAabb(start,end,box.inflate(radius));
                if(entry==null||best!=null&&entry.toi()>=best.t)continue;
                var point=start.lerp(end,entry.toi()).add(entry.normal().scale(entry.pushDistance()+SKIN));
                best=new Hit(entry.normal(),point,entry.toi());
            }
        }
        return best;
    }
    private static Vec3 tangent(Vec3 vector,Vec3 n){return vector.subtract(n.scale(vector.dot(n)));}

    private static Vec3 redirect(Vec3 d,Vec3 start,Hit hit,double length,Vec3 bias,Vec3 fallback){
        Vec3 n=hit.n;
        double bound=max(-1,min(1,hit.point.subtract(start).dot(n)/length));
        if(d.dot(n)>=bound)return d;
        Vec3 slide=tangent(d,n);
        if(slide.lengthSqr()<.025){
            Vec3 guide=tangent(bias,n);
            if(guide.lengthSqr()<.025)guide=abs(n.y)<.5?UP:tangent(fallback,n);
            if(guide.lengthSqr()<.001)guide=new Vec3(1,0,0);
            slide=slide.add(guide.normalize().scale(.21));
        }
        return slide.normalize().scale(sqrt(max(0,1-bound*bound))).add(n.scale(bound)).normalize();
    }
    void update(Level level,double time,Basis axes,Vec3 origin,Vec3 grip,RelayMotion m,RelayFlex flex,
            double weight,double scale,double az,double el,double roll){
        long now=level.getGameTime();
        if(world==null||tick!=now){world=new World(level);tick=now;}
        world.level=level;
        try{solve(world,time,axes,origin,grip,m,flex,weight,scale,az,el,roll);}
        finally{world.level=null;}
    }
    void solve(Shapes shapes,double time,Basis axes,Vec3 origin,Vec3 grip,RelayMotion m,RelayFlex flex,
               double weight,double scale,double az,double el,double roll){
        if(time==last)return;
        double dt=time-last;last=time;active=false;bank=roll;
        boolean recent=dt>0&&dt<=2&&nodes[0]!=null&&nodes[0].distanceToSqr(grip)<6;
        if(recent)System.arraycopy(nodes,0,previous,0,N+1);
        else java.util.Arrays.fill(bend,0);
        double fade=recent?exp(-dt/1.3):0;

        Hit stop=trace(shapes,origin,grip,.290);
        if(stop!=null){grip=stop.point;active=true;}
        nodes[0]=grip;
        Vec3 leading=null;
        for(int i=0;i<N;i++){
            double length=(RelayMotion.socket(i+1)-RelayMotion.socket(i))*scale;
            double radius=.283;
            Vec3 at=nodes[i];
            Vec3 free=axes.direction(az+m.linkYaw(i)-m.linkYaw(0)+weight*flex.yaw[i],
                el+m.linkPitch(i)-m.linkPitch(0)+weight*flex.pitch[i]);
            Vec3 old=recent?previous[i+1].subtract(previous[i]).normalize():free;
            double residual=bend[i]*fade;
            Vec3 d=residual>.001?free.lerp(old,residual).normalize():free;
            if(d.lengthSqr()<.5)d=free;
            if(leading!=null&&bend[i-1]>.01&&d.dot(leading)<.93){
                d=leading.lerp(d,.27).normalize();
                if(d.lengthSqr()<.5)d=leading;
            }
            Vec3 bias=recent&&bend[i]>.2?old:leading==null?free:leading;
            Vec3 end=at.add(d.scale(length));

            Hit across=recent&&end.distanceToSqr(previous[i+1])>.0025&&end.distanceToSqr(previous[i+1])<9
                ?trace(shapes,previous[i+1],end,radius):null;
            if(across!=null&&at.subtract(across.point).dot(across.n)>=0)
                d=redirect(d,at,across,length,bias,axes.forward);
            boolean constrained=d.dot(free)<.99999&&across!=null;

            double ahead=length+(i<N-1?min(1.18,(N-i-1)*.29):0);
            Hit near=trace(shapes,at,at.add(d.scale(ahead)),radius);
            if(near!=null){
                constrained=true;
                if(near.t*ahead>length){
                    Vec3 diverted=redirect(d,at,near,ahead,bias,axes.forward);
                    d=d.lerp(diverted,.52).normalize();
                }
                for(int pass=0;pass<5;pass++){
                    Hit hit=trace(shapes,at,at.add(d.scale(length)),radius);
                    if(hit==null)break;
                    Vec3 next=redirect(d,at,hit,length,bias,axes.forward);
                    if(next.distanceToSqr(d)<1.e-10)break;
                    d=next;
                }

                if(trace(shapes,at,at.add(d.scale(length)),radius)!=null){
                    double best=-2;Vec3 escape=d;
                    for(int k=0;k<6;k++){
                        Vec3 v=switch(k/2){case 0->UP;case 1->new Vec3(1,0,0);default->new Vec3(0,0,1);};
                        if((k&1)==1)v=v.scale(-1);
                        if(v.dot(d)>best&&trace(shapes,at,at.add(v.scale(length)),radius)==null){
                            escape=v;best=v.dot(d);
                        }
                    }
                    d=escape;
                }
            }
            bend[i]=constrained?1:residual;
            nodes[i+1]=at.add(d.scale(length));
            leading=d;
            active|=d.distanceToSqr(free)>1e-10;
            yaw[i]=atan2(d.dot(axes.right),d.dot(axes.forward));
            pitch[i]=asin(max(-1,min(1,d.dot(axes.up))));
        }
    }
}

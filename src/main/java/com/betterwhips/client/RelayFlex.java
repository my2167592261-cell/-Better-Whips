package com.betterwhips.client;

import com.betterwhips.relay.RelayMotion;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import static java.lang.Math.*;

final class RelayFlex {
    static final int N=RelayMotion.links();
    private static final double LIMIT=toRadians(39),JOINT=toRadians(3.1);
    private final Vector3d[] pos=new Vector3d[N+1],old=new Vector3d[N+1];
    private final Vector3d root=new Vector3d(),priorRoot=new Vector3d(),axis=new Vector3d(),priorAxis=new Vector3d();
    private final Vector3d side=new Vector3d(),up=new Vector3d(),goal=new Vector3d(),dir=new Vector3d();
    private final Vector3d travel=new Vector3d(),right=new Vector3d(),verticalAxis=new Vector3d();
    private final Vector3d tmp=new Vector3d(),delta=new Vector3d(),target=new Vector3d();
    private final double[] distance=new double[N+1];
    final double[] yaw=new double[N],pitch=new double[N];
    final RelayBlocks blocks=new RelayBlocks();
    private double clock=Double.NaN,lastStep;
    RelayFlex(){
        for(int i=0;i<=N;i++){
            pos[i]=new Vector3d();old[i]=new Vector3d();
            distance[i]=RelayMotion.socket(i)*2.175;
        }
    }
    void reset(){clock=Double.NaN;blocks.clear();}
    void track(double time,Vec3 eye,double heading,double elevation,RelayMotion m,boolean lock){
        if(time==clock)return;
        double dt=time-clock;clock=time;

        double h=toRadians(heading),e=toRadians(elevation),a=m.linkYaw(0),b=m.linkPitch(0);
        var f=dir.set(-sin(h)*cos(e),-sin(e),cos(h)*cos(e));
        var r=side.set(-cos(h),0,-sin(h));
        var v=up.set(-sin(h)*sin(e),cos(e),cos(h)*sin(e));
        root.set(eye.x,eye.y-.32,eye.z).fma(m.x,r).fma(m.y,v).fma(m.z,f);
        axis.set(f).mul(cos(a)*cos(b)).fma(sin(a)*cos(b),r).fma(sin(b),v);
        r.mul(cos(a)).fma(-sin(a),f);
        r.cross(axis,up);
        if(lock||!(dt>0&&dt<=3)||priorRoot.distanceSquared(root)>12||priorAxis.dot(axis)<-.45){
            for(int i=0;i<=N;i++){
                pos[i].set(root).fma(distance[i],axis);old[i].set(pos[i]);
                if(i<N)yaw[i]=pitch[i]=0;
            }
            lastStep=0;
        }else{
            int count=(int)ceil(dt*6);
            double step=dt/count;
            travel.set(root).sub(priorRoot).div(count);
            for(int k=1;k<=count;k++){
                double u=k/(double)count;
                priorRoot.lerp(root,u,goal);
                priorAxis.lerp(axis,u,dir).normalize();

                dir.cross(up,right).normalize();
                right.cross(dir,verticalAxis);
                integrate(step);
            }
        }
        priorRoot.set(root);priorAxis.set(axis);
    }
    private void integrate(double step){
        double drag=-expm1(-step*2.25);
        double retain=lastStep>0?(1-drag)*step/lastStep:0;
        lastStep=step;
        pos[0].set(goal);pos[1].set(goal).fma(distance[1],dir);
        for(int i=2;i<=N;i++){
            double f=(i-1.)/(N-1);
            var p=pos[i];
            delta.set(p).sub(old[i]).mul(retain);
            old[i].set(p);

            double follow=-expm1(-step*drag/(.028+1.72*f*f));
            target.set(goal).fma(distance[i],dir);
            p.add(delta).fma(-1.65*drag*f*f,travel).lerp(target,follow);
        }

        for(int pass=0;pass<4;pass++){
            for(int i=N;i>=2;i--){
                var p=pos[i];var q=pos[i-1];
                delta.set(p).sub(q);
                double len=delta.length();
                if(len<1.e-9)continue;
                double correction=(distance[i]-distance[i-1]-len)/len;
                if(i==2)p.fma(correction,delta);
                else{p.fma(correction*.5,delta);q.fma(-correction*.5,delta);}
            }
        }

        double horizontal=0,vertical=0;
        for(int i=1;i<N;i++){
            delta.set(pos[i+1]).sub(pos[i]);
            double z=max(.001,delta.dot(dir)),x=delta.dot(right),y=delta.dot(verticalAxis);
            double u=atan2(x,z),v=atan2(y,hypot(x,z));
            double bound=LIMIT*min(1,1.25*i/(N-1.));
            double clamp=min(1,bound/max(1.e-9,hypot(u,v)));
            double dx=u*clamp-horizontal,dy=v*clamp-vertical;
            double w=min(1,JOINT/max(1.e-9,hypot(dx,dy)));
            horizontal+=dx*w;vertical+=dy*w;
            yaw[i]=horizontal;pitch[i]=vertical;
            tmp.set(dir).mul(cos(horizontal)*cos(vertical)).fma(sin(horizontal)*cos(vertical),right).fma(sin(vertical),verticalAxis).normalize();
            pos[i+1].set(pos[i]).fma(distance[i+1]-distance[i],tmp);
        }
    }
}

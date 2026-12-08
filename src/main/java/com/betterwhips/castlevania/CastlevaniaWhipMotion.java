package com.betterwhips.castlevania;

import com.betterwhips.physics.WhipBlockCollision;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import java.util.Arrays;

public final class CastlevaniaWhipMotion {
    public static final int DURATION = 8;
    public static final int HIT_TICK = 4;
    public static final double WINDUP_TICK = 1.6;
    public static final double STRIKE_TICK = 3.2;
    public static final double RECOIL_TICK = 5.6;
    public static final double RETURN_TICKS = DURATION-RECOIL_TICK;
    private static final int N = 24;
    private static final double HANDLE = 4.5 / 16.0;
    private static final Vec3 UP = new Vec3(0,1,0);

    public static int reinforcedJoints(CastlevaniaWhipKind kind,int segments) {
        return Math.min(segments-1,Math.max(1,(int)Math.round(segments*(kind.soft?20.0/56.0:6.0/48.0))));
    }

    private static double rootRatio(CastlevaniaWhipKind kind,int joint,int reinforced) {
        double t=(joint-1.0)/Math.max(1,reinforced-1);
        return 1-(1-mix(.97,.78,t))/(kind.soft?3.4:1.6);
    }

    private static Vec3 limitDirection(Vec3 direction,Vec3 axis,double angle) {
        if(direction.lengthSqr()<1e-10)return axis;
        double dot=clamp(direction.dot(axis),-1,1),minimum=Math.cos(angle);
        if(dot>=minimum)return direction;
        Vec3 tangent=direction.subtract(axis.scale(dot));
        if(tangent.lengthSqr()<1e-10)tangent=axis.cross(Math.abs(axis.y)<.95?UP:new Vec3(1,0,0));
        return axis.scale(minimum).add(tangent.normalize().scale(Math.sin(angle)));
    }

    public static void constrainRoot(Vec3[] points,Vec3 axis,CastlevaniaWhipKind kind) {
        if(axis.lengthSqr()<1e-10||points.length<2)return;
        int zone=reinforcedJoints(kind,points.length-1),last=zone+1;
        Vec3 previousDirection=axis.normalize(),oldEnd=points[last];
        Vec3 oldPrevious=points[0];
        for(int i=1;i<=last;i++) {
            Vec3 old=points[i],segment=old.subtract(oldPrevious);
            double length=segment.length();
            if(length<1e-9)length=kind.length/(points.length-1);
            double angle=i==1?Math.toRadians(kind.soft?11:18):2*Math.acos(rootRatio(kind,i-1,zone));
            Vec3 direction=limitDirection(segment.normalize(),previousDirection,angle);
            points[i]=points[i-1].add(direction.scale(length));
            previousDirection=direction;oldPrevious=old;
        }
        Vec3 offset=points[last].subtract(oldEnd);
        for(int i=last+1;i<points.length;i++) {
            double t=(i-last)/(double)(points.length-1-last);
            points[i]=points[i].add(offset.scale(1-smooth(t)));
        }
    }

    private CastlevaniaWhipMotion() {}

    public record Pose(Vec3[] points, Vec3 palm, Vec3 axis, Vec3 right) {}
    private record Drive(Vec3 palm, Vec3 axis, Vec3 right) {
        Vec3 root() { return palm.add(axis.scale(HANDLE)); }
        Drive blend(Drive to,double t) {
            Vec3 a=axis.lerp(to.axis,t).normalize();
            if(a.lengthSqr()<1e-8)a=to.axis;
            Vec3 r=right.lerp(to.right,t).normalize();
            if(r.lengthSqr()<1e-8)r=to.right;
            return new Drive(palm.lerp(to.palm,t),a,r);
        }
    }

    private static Drive drive(LivingEntity owner,InteractionHand hand,Vec3 aim,double age,float partial,double releaseAt) {
        Vec3 forward=aim.normalize();
        Vec3 right=forward.cross(UP).normalize();
        if(right.lengthSqr()<1e-8)right=Vec3.directionFromRotation(0,owner.getYRot()).cross(UP).normalize();
        Vec3 up=right.cross(forward).normalize();
        double side=(hand==InteractionHand.MAIN_HAND?owner.getMainArm():owner.getMainArm().getOpposite())==HumanoidArm.RIGHT?1:-1;
        Vec3 shoulder=owner.getEyePosition(partial).add(right.scale(side*.32)).add(0,-.30,0);
        Vec3 idlePalm=shoulder.add(forward.scale(.18)).add(0,-.48,0);
        Drive idle=new Drive(idlePalm,new Vec3(0,-1,0).add(forward.scale(.22)).normalize(),right);
        if(age<0||age>=DURATION)return idle;
        double t=clamp((age-WINDUP_TICK)/(STRIKE_TICK-WINDUP_TICK),0,1),hx,hy;
        if(t<.67954396) {
            double u=smooth(t/.67954396);
            hx=bezier(-15,-20.54666093,23.06373054,29.01767352,u);
            hy=bezier(-22,-62.09327747,-50.20094486,-2.92437479,u);
        } else {
            double u=smooth(clamp((t-.67954396)/.1159356,0,1));
            hx=mix(29.01767352,23,u);hy=mix(-2.92437479,-4,u);
        }
        Vec3 palm=shoulder.add(forward.scale((hx-4)*.023)).add(up.scale(-(hy+14)*.017));
        double theta=Math.PI*(1-smooth(t));
        Vec3 axis=forward.scale(Math.cos(theta)).add(up.scale(Math.sin(theta))).normalize();
        Drive active=new Drive(palm,axis,right);
        if(age<WINDUP_TICK)return idle.blend(active,smooth(clamp(age/WINDUP_TICK,0,1)));
        if(age>releaseAt)return active.blend(idle,smooth(clamp((age-releaseAt)/RETURN_TICKS,0,1)));
        return active;
    }

    private static Drive freeDrive(LivingEntity owner,InteractionHand hand,Vec3 axis,float partial) {
        Vec3 right=Vec3.directionFromRotation(0,owner.getYRot()).cross(UP).normalize();
        double side=(hand==InteractionHand.MAIN_HAND?owner.getMainArm():owner.getMainArm().getOpposite())==HumanoidArm.RIGHT?1:-1;
        Vec3 shoulder=owner.getEyePosition(partial).add(right.scale(side*.32)).add(0,-.30,0);
        Vec3 direction=axis.normalize();
        return new Drive(shoulder.add(direction.scale(.62)),direction,right);
    }

    public static final class State {
        private final CastlevaniaWhipKind kind;
        private final Vec3[] points=new Vec3[N+1],before=new Vec3[N+1],velocities=new Vec3[N+1];
        private final double[] weights=new double[N+1],radii=new double[N],lengthLambda=new double[N],bendLambda=new double[N-1];
        private final double rest;
        private final int reinforced;
        private final double rootAngle;
        private static final int[] CHECKPOINTS={2,3,4,5,7,9};
        private static final double[] SPAN_RATIOS={.70,.58,.50,.42,.36,.32};
        private Pose[] frames;
        private Drive lastDrive;
        private long lastTick=Long.MIN_VALUE;
        private final double releaseAt=RECOIL_TICK;
        private int attackFrameCount;
        private boolean continuousFrames;
        private double impactSpeed,stepSeconds;
        private Vec3 impactPoint,impactNormal;

        public State(CastlevaniaWhipKind kind) {
            this.kind=kind;rest=kind.length/N;
            reinforced=reinforcedJoints(kind,N);
            rootAngle=Math.toRadians(kind.soft?11:18);
            for(int i=1;i<=N;i++) {
                double u=(i-1.0)/(N-1.0);
                double mass=kind.lineMass*rest*mix(1,kind.endMassRatio,u);
                if(i==N)mass*=kind.tipMassMultiplier;
                weights[i]=1/Math.max(.005,mass);
                radii[i-1]=kind.radius*(i==N&&!kind.soft&&kind.tipMassMultiplier>2?1.5:1);
            }
        }

        public CastlevaniaWhipKind kind(){return kind;}
        public boolean hasPose(){return frames!=null;}
        public double releaseAt(){return releaseAt;}
        public Pose[] attackFrames(){return frames==null?null:Arrays.copyOf(frames,attackFrameCount);}

        public void tick(Level level,LivingEntity owner,InteractionHand hand,Vec3 aim,long attackStart,long now,int substeps) {
            tick(level,owner,hand,aim,attackStart,now,substeps,null,Vec3.ZERO);
        }

        public void tick(Level level,LivingEntity owner,InteractionHand hand,Vec3 aim,long attackStart,long now,int substeps,Vec3 freeAxis,Vec3 freeForce) {
            if(lastTick==now)return;
            boolean free=freeAxis!=null;
            if(free)attackStart=Long.MIN_VALUE;
            double age=attackStart==Long.MIN_VALUE?-1:now-attackStart;
            Drive target=free?freeDrive(owner,hand,freeAxis,1):drive(owner,hand,aim,age,1,releaseAt);
            boolean reset=lastDrive==null||now-lastTick>2||lastDrive.root().distanceToSqr(target.root())>16;
            continuousFrames=!reset;impactSpeed=0;impactPoint=null;impactNormal=null;
            if(reset) {
                Vec3 root=target.root();
                var floor=level.clip(new ClipContext(root,root.add(0,-kind.length,0),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,owner));
                double fall=floor.getType()==HitResult.Type.MISS?kind.length:clamp(root.y-floor.getLocation().y-kind.radius-.025,0,kind.length);
                Vec3 back=Vec3.directionFromRotation(0,owner.getYRot()).scale(-1);
                for(int i=0;i<=N;i++) {
                    double length=i*rest;
                    points[i]=root.add(0,-Math.min(fall,length),0).add(back.scale(Math.max(0,length-fall)));
                    velocities[i]=Vec3.ZERO;
                }
                lastDrive=target;
            }
            lastTick=now;
            frames=new Pose[substeps+1];frames[0]=snapshot(lastDrive);
            attackFrameCount=age>=0&&age-1<releaseAt?1:0;
            stepSeconds=.05/substeps;
            double dt=stepSeconds,retention=Math.pow(kind.retention,1.0/substeps);
            double surfaceRetention=Math.pow(kind.surfaceRetention,1.0/substeps);
            var cache=new WhipBlockCollision.TickCache();
            Drive previousDrive=lastDrive;
            for(int step=1;step<=substeps;step++) {
                double f=step/(double)substeps;
                double subAge=age<0?-1:Math.max(0,age-1+f);
                Drive d=drive(owner,hand,aim,subAge,(float)f,releaseAt);
                if(free)d=previousDrive.blend(freeDrive(owner,hand,freeAxis,(float)f),f);
                else if(age<0||age>DURATION)d=previousDrive.blend(target,f);
                else if(age<=1)d=previousDrive.blend(target,f);
                if(reset)d=target;
                advance(level,d,dt,retention,surfaceRetention,cache,free?14:age>=0&&age<=DURATION?14:7,aim,subAge,free?freeForce:Vec3.ZERO);
                frames[step]=snapshot(d);
                if(subAge>=0&&subAge<=releaseAt+1e-9)attackFrameCount=step+1;
                lastDrive=d;
            }
        }

        public Pose sample(float partial) {
            if(frames==null)return null;
            double t=clamp(partial,0,1)*(frames.length-1);
            int a=Math.min(frames.length-2,(int)t),b=a+1;double f=t-a;
            Pose x=frames[a],y=frames[b];
            Vec3[] p=new Vec3[N+1];
            for(int i=0;i<=N;i++)p[i]=x.points[i].lerp(y.points[i],f);
            Vec3 axis=x.axis.lerp(y.axis,f).normalize();
            if(axis.lengthSqr()<1e-8)axis=y.axis;
            return new Pose(p,x.palm.lerp(y.palm,f),axis,y.right);
        }

        public Pose[] frames(){return frames;}
        public boolean continuousFrames(){return continuousFrames;}
        public double impactSpeed(){return impactSpeed;}
        public Vec3 impactPoint(){return impactPoint;}
        public Vec3 impactNormal(){return impactNormal;}
        private Pose snapshot(Drive d){return new Pose(points.clone(),d.palm,d.axis,d.right);}

        private void advance(Level level,Drive d,double dt,double retention,double surfaceRetention,
                             WhipBlockCollision.TickCache cache,int iterations,Vec3 aim,double age,Vec3 freeForce) {
            System.arraycopy(points,0,before,0,N+1);
            points[0]=d.root();
            boolean released=age>=releaseAt;
            Vec3 forward=aim.normalize();
            double swingAge=age<WINDUP_TICK?age/WINDUP_TICK:1+(age-WINDUP_TICK)*3.8/(STRIKE_TICK-WINDUP_TICK);
            double hold=age>=STRIKE_TICK&&age<releaseAt?smooth(clamp((age-STRIKE_TICK)/.4,0,1)):0;

            for(int i=1;i<=N;i++) {
                Vec3 v=velocities[i].scale(retention*Math.exp(-24*hold*dt));
                double u=(i-1.0)/(N-1.0);
                if(freeForce.lengthSqr()>1e-10){
                    double mass=1/weights[i];
                    double force=kind.length/N*85*(1-.55*u);
                    v=v.add(freeForce.scale(Math.min(220,force/mass)*dt));
                }
                double delay=kind==CastlevaniaWhipKind.LEATHER?1.5:1.65;
                double guide=age<0||age>=STRIKE_TICK?0:smooth(clamp((swingAge-2.25-delay*u)/.65,0,1));
                if(guide>0){
                    Vec3 desiredVelocity=forward.scale(kind.length*(kind==CastlevaniaWhipKind.LEATHER?21*(1+1.5*u):18*(1+2.5*u)));
                    Vec3 acceleration=desiredVelocity.subtract(v).scale(kind==CastlevaniaWhipKind.LEATHER?95:140);
                    double magnitude=acceleration.length();if(magnitude>6000)acceleration=acceleration.scale(6000/magnitude);
                    v=v.add(acceleration.scale(guide*dt));
                }
                double speed=v.length();double maxSpeed=180;if(speed>maxSpeed)v=v.scale(maxSpeed/speed);
                points[i]=points[i].add(v.scale(dt)).add(0,kind.gravity*dt*dt,0);
            }
            var environments=WhipBlockCollision.buildBroadphase(level,before,points,radii,1,cache);
            Arrays.fill(lengthLambda,0);Arrays.fill(bendLambda,0);
            double dt2=dt*dt;
            Vec3 tensionTarget=points[0].add(forward.scale(kind.length*.998));
            if(hold>0)iterations+=42;
            for(int it=0;it<iterations;it++) {
                if(hold>0){
                    Vec3 correction=tensionTarget.subtract(points[N]).scale(.65*hold);
                    double distance=correction.length();
                    if(distance>rest*.50)correction=correction.scale(rest*.50/distance);
                    points[N]=points[N].add(correction);
                }
                for(int j=0;j<N;j++) {
                    int i=(it&1)==0?j:N-1-j;
                    distance(i,i+1,rest,kind.lengthCompliance/dt2,lengthLambda,i,false);
                }
                enforceRoot(d.axis);
                for(int i=0;i<N-1;i++){
                    double taper=i/(double)(N-2);
                    double ratio=.28+.62*Math.pow(1-taper,1.55);
                    distance(i,i+2,2*rest*ratio,kind.bendCompliance/dt2,bendLambda,i,true);
                }
                enforceRootZone();
                if(it==2)contacts(environments,1);
            }
            constrainRoot(points,d.axis,kind);
            for(int i=1;i<=N;i++){
                Vec3 delta=points[i].subtract(points[i-1]);double length=delta.length();
                if(length>1e-9)points[i]=points[i-1].add(delta.scale(clamp(length,rest*.997,rest*1.003)/length));
            }
            double extension=points[N].subtract(points[0]).dot(forward)/kind.length;
            double taut=age<0||released?0:smooth(clamp((extension-0.88)/.10,0,1))*smooth(clamp((age-STRIKE_TICK+.35)/.35,0,1));
            if(taut>0){
                Vec3 direction=points[N-6].subtract(points[N-7]).normalize();
                Vec3 previous=points[N-6];
                for(int i=N-5;i<=N;i++){
                    Vec3 old=points[i],segment=old.subtract(previous);
                    direction=limitDirection(segment.normalize(),direction,mix(Math.PI,Math.toRadians(7),taut));
                    points[i]=points[i-1].add(direction.scale(rest));previous=old;
                }
            }
            contacts(environments,surfaceRetention);
            for(int i=1;i<=N;i++) {
                if(!finite(points[i]))points[i]=points[i-1].add(0,-rest,0);
                velocities[i]=points[i].subtract(before[i]).scale(1/dt);
            }
        }

        private void enforceRoot(Vec3 axis) {
            Vec3 direction=points[1].subtract(points[0]).normalize();
            double dot=clamp(direction.dot(axis),-1,1),minimum=Math.cos(rootAngle);
            if(dot>=minimum)return;
            Vec3 tangent=direction.subtract(axis.scale(dot));
            if(tangent.lengthSqr()<1e-10)tangent=axis.cross(Math.abs(axis.y)<.95?UP:new Vec3(1,0,0));
            Vec3 clamped=axis.scale(minimum).add(tangent.normalize().scale(Math.sin(rootAngle)));
            points[1]=points[0].add(clamped.scale(rest));
        }

        private void enforceRootZone() {
            for(int i=1;i<=reinforced;i++){
                double ratio=rootRatio(kind,i,reinforced);
                minimumSpan(i-1,i+1,2*rest*ratio);
            }
            for(int i=0;i<CHECKPOINTS.length&&CHECKPOINTS[i]<=reinforced;i++)
                minimumSpan(0,CHECKPOINTS[i],rest*CHECKPOINTS[i]*SPAN_RATIOS[i]);
        }

        private void minimumSpan(int a,int b,double minimum) {
            Vec3 delta=points[b].subtract(points[a]);double length=delta.length();
            if(length>=minimum||length<1e-9)return;
            double total=weights[a]+weights[b];
            Vec3 correction=delta.scale((minimum-length)/(length*total));
            if(a>0)points[a]=points[a].subtract(correction.scale(weights[a]));
            points[b]=points[b].add(correction.scale(weights[b]));
        }

        private void contacts(WhipBlockCollision.SegmentEnvironment[] env,double retention) {
            for(int i=0;i<N;i++) {
                var c=WhipBlockCollision.findContact(env[i],before[i],before[i+1],points[i],points[i+1],radii[i],retention);
                if(c==null)continue;
                if(stepSeconds>0){
                    Vec3 motion=before[i].lerp(before[i+1],c.sample());
                    Vec3 contact=points[i].lerp(points[i+1],c.sample());
                    double speed=-contact.subtract(motion).dot(c.normal())/stepSeconds;
                    if(Double.isFinite(speed)&&speed>impactSpeed){impactSpeed=speed;impactPoint=c.surfacePoint();impactNormal=c.normal();}
                }
                double a=1-c.sample(),b=c.sample(),wa=weights[i]*a,wb=weights[i+1]*b;
                double sum=wa*a+wb*b;if(sum<1e-9)continue;
                Vec3 correction=c.correction();double l=correction.length();if(l>.35)correction=correction.scale(.35/l);
                if(i>0)points[i]=points[i].add(correction.scale(wa/sum));
                points[i+1]=points[i+1].add(correction.scale(wb/sum));
            }
        }

        private void distance(int a,int b,double rest,double alpha,double[] lambda,int index,boolean minimum) {
            Vec3 delta=points[b].subtract(points[a]);double l=delta.length();
            if(l<1e-9||(minimum&&l>=rest)){if(minimum)lambda[index]=0;return;}
            double dl=(-(l-rest)-alpha*lambda[index])/(weights[a]+weights[b]+alpha);
            lambda[index]+=dl;
            Vec3 n=delta.scale(dl/l);
            if(a>0)points[a]=points[a].subtract(n.scale(weights[a]));
            points[b]=points[b].add(n.scale(weights[b]));
        }
    }

    private static boolean finite(Vec3 p){return Double.isFinite(p.x)&&Double.isFinite(p.y)&&Double.isFinite(p.z);}
    private static double clamp(double x,double a,double b){return Math.max(a,Math.min(b,x));}
    private static double mix(double a,double b,double t){return a+(b-a)*t;}
    private static double smooth(double t){return t*t*(3-2*t);}
    private static double bezier(double a,double b,double c,double d,double t){double q=1-t;return q*q*q*a+3*q*q*t*b+3*q*t*t*c+t*t*t*d;}
}

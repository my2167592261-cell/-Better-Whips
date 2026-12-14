package com.betterwhips.relay;

import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;
import static com.betterwhips.relay.RelayClips.*;

public final class RelayMotion {
    public final boolean slam,reverse,attack;
    public final double t,hand,drive,contact;
    public double scale;
    public double x,y,z,torso,lean,bank;
    private double azimuth,elevation,bend;
    private final double drawnYaw;
    private final boolean horizontal,camera;
    private double aaFrame(double u){
        double hit=18.1964;
        return (u<.60?u*hit/.60:hit+(30-hit)*(u-.60)/.40)/30;
    }
    private double projectYaw(double yaw){
        if(!camera||abs(yaw)<.38)return yaw;

        double range=mix(.67,1.28,cameraSweep());
        return copySign(.38+range*tanh((abs(yaw)-.38)/range),yaw);
    }
    private double cameraSweep(){
        return camera&&horizontal&&attack?slide(t,.035,.23)*(1-slide(t,.82,1)):0;
    }
    private final RelayClips sampled;
    private final double gripWeight;
    public final boolean casting;
    public final double castReach;
    private RelayMotion prior;
    private double stopAngle=RelayPlunge.LIMIT;
    public static RelayMotion plunge(double u,int hand,boolean first,boolean alt,double stop){
        return new RelayMotion(u,SLAM,hand,first,alt,stop);
    }

    public RelayMotion brace(double weight){
        double w=ease(weight);
        azimuth+=hand*(camera?.105:.24)*w;
        elevation+=(camera?.076:.154)*w;
        x+=hand*(camera?.044:.088)*w;
        y+=(camera?.032:.067)*w;
        bank-=hand*.29*w;
        lean+=.045*w;torso-=hand*.08*w;
        return this;
    }

    public RelayMotion walk(double distance,double speed,double blend){
        if(attack||slam||casting||speed<=0||blend<=0)return this;
        double phase=distance*(.106*2*PI);
        double weight=min(1.16,speed*1.32)*ease(speed/.17)*ease(blend);
        double sway=sin(phase-.38),dip=.5-.5*cos(2*phase-.52);
        double carry=sin(phase-.77),drop=.5-.5*cos(2*phase-1.03);
        double lateral=horizontal?.087:.033,down=horizontal?.036:.084;
        x+=weight*lateral*sway;
        y+=weight*down*(.20-dip);
        z+=weight*(.018*sin(2*phase-.96)+.011*carry);
        azimuth+=weight*(horizontal?(camera?.093:.114):.031)*carry;
        elevation+=weight*(horizontal?.037:(camera?.077:.093))*(.18-drop);
        bank+=weight*((horizontal?.079:.043)*sin(phase-.98)+hand*.024*(dip-.5));
        return this;
    }
    private double qPitch(double pitch){
        if(camera&&pitch>.82)return .82+.53*tanh((pitch-.82)/1.32);
        return pitch;
    }
    private double handover=1;
    private double[] blendedHands;
    public RelayMotion follow(RelayMotion origin,double amount){
        if(origin!=null&&amount<1){

            if(prior!=null){
                double[] values=new double[8];
                for(int i=0;i<2;i++){
                    int arm=i*2-1;
                    values[i*4]=release(arm);
                    for(int c=0;c<3;c++)values[i*4+c+1]=palm(arm,c);
                }
                blendedHands=values;
            }
            prior=origin;handover=ease(amount);
            guardSide=mix(origin.guardSide,guardSide,handover);

            azimuth=mix(origin.azimuth,attack&&!slam?drawnYaw:azimuth,handover);
            elevation=mix(origin.elevation,elevation,handover);
            x=mix(origin.x,x,handover);y=mix(origin.y,y,handover);z=mix(origin.z,z,handover);
            scale=mix(origin.scale,scale,handover);
            bank=mix(origin.bank,bank,handover);torso=mix(origin.torso,torso,handover);
            lean=mix(origin.lean,lean,handover);
        }
        return this;
    }

    private double transfer(){return horizontal?slide(t,.53,.635):0;}
    private double guardSide;
    public float socketFor(int arm){
        double w=(1+arm*guardSide)*.5;
        return (float)(camera?mix(-.128,.009,w):mix(-.060,.018,w));
    }
    public double release(int arm){
        double v=0;
        if(sampled!=null){
            double dist=mix(sampled.get(arm==hand?14:18),sampled.get(arm==hand?18:14),transfer());
            v=slide(dist,.20,.61)*gripWeight;
            if(casting&&arm==hand)v=gripWeight;
            if(casting&&arm!=hand)v=0;
        }
        if(blendedHands!=null)v=blendedHands[arm>0?4:0];
        return prior==null?v:mix(prior.release(arm),v,handover);
    }
    public double palm(int arm,int channel){
        double v=sampled==null?0:sampled.get((arm==hand?11:15)+channel);
        if(horizontal&&sampled!=null){
            double other=sampled.get((arm==hand?15:11)+channel);
            v=mix(v,channel==0?-other:other,transfer());
        }
        if(channel==0)v*=-hand;
        if(blendedHands!=null)v=blendedHands[(arm>0?5:1)+channel];
        return prior==null?v:mix(prior.palm(arm,channel),v,handover);
    }

    private static final double[] LINK={0,.412,.581,.747,.911,1.072,1.230,1.385,1.538,1.688,1.835,1.980,2.122,2.261,2.397,2.531,2.662,2.791,2.917,3.040,3.160,3.277,3.392,3.504};
    public static int links(){return LINK.length;}
    public static double socket(int i){return i==LINK.length?4.05:LINK[i];}
    private static double s(int i){return i==0?0:(LINK[i]-.412+.078)/3.26;}
    public static RelayMotion idle(double seconds,int side,boolean first,boolean alt){
        return new RelayMotion(seconds,-1,side,first,alt,0);
    }
    public static double ease(double x){
        x=max(0,min(1,x));return x*x*(3-2*x);
    }
    private static double slide(double t,double a,double b){return ease((t-a)/(b-a));}
    private static double mix(double a,double b,double t){return a+(b-a)*t;}
    private static double clip(double n,double m){return max(-m,min(m,n));}
    public static double clock(double elapsed,int span,boolean q){
        double anchor=q?.50:.60;
        int impact=(int)round(span*anchor);
        return elapsed<=impact?elapsed*anchor/impact:anchor+(elapsed-impact)*(1-anchor)/(span-impact);
    }
    public RelayMotion(double u,boolean q,boolean back,int main,boolean first){
        this(u,q,back,main,first,false);
    }
    public RelayMotion(double u,boolean q,boolean back,int main,boolean first,boolean alt){
        this(u,q?SLAM:back?RIGHT:LEFT,main,first,alt,0);
    }
    public static RelayMotion cast(double ticks,int hand,boolean first,boolean alt){
        return new RelayMotion(ticks,CAST,hand,first,alt,0);
    }
    public static RelayMotion shield(double ticks,int hand,boolean first,boolean alt,double stride){
        return new RelayMotion(ticks,OPEN,hand,first,alt,stride);
    }
    public static RelayMotion exit(double u,boolean heal,int hand,boolean first,boolean alt){
        return new RelayMotion(u,heal?HEAL:BREAK,hand,first,alt,0);
    }
    private RelayMotion(double u,int kind,int main,boolean first,boolean alt,double stride){
        reverse=kind==RIGHT;

        hand=kind==LEFT?-main:main;slam=kind==SLAM;
        boolean swing=kind>=0&&kind<=SLAM;attack=swing&&u<1;horizontal=swing&&!slam;camera=first;
        t=max(0,min(1,u));
        guardSide=horizontal?hand*(2*slide(t,.52,.63)-1):hand;
        double k=slam?.5:.6;
        double proximity=swing?slide(t,k-.09,k)*(1-slide(t,k,k+.09)):0;
        contact=proximity;
        RelayClips source;
        if(kind>=REST){
            source=new RelayClips(kind,alt,u);
            drive=0;
        }else if(kind==-1){
            source=null;drive=0;
        }else if(kind==CAST){
            source=u<=10?new RelayClips(CAST,alt,u/10):new RelayClips(CAST_RETURN,alt,(u-10)/20);
            drive=slide(u,0,3)*(1-slide(u,21,30));
        }else if(kind==OPEN){
            source=u<12?new RelayClips(OPEN,alt,u/12):stride<0?new RelayClips(SHIELD,alt,((u-12)/76)%1):new RelayClips(WALK,alt,stride);
            drive=slide(u,0,4);
        }else if(kind==HEAL||kind==BREAK){
            source=new RelayClips(kind,alt,t);
            drive=1-slide(t,.54,1);
        }else if(slam){
            source=t<=.625?new RelayClips(SLAM,alt,(t<=k?48*t:24+16*(t-k))/26)
                           :new RelayClips(SLAM_RETURN,alt,(t-.625)/.375);
            stopAngle=stride>0?stride:RelayPlunge.INITIAL;
            drive=slide(t,0,.105)*(1-slide(t,.755,1));
        }else{

            source=new RelayClips(RIGHT,alt,aaFrame(t));
            drive=slide(t,0,.235);
        }
        boolean idle=source==null;
        sampled=source;
        casting=kind==CAST;
        castReach=casting?slide(u,.35,4.7)*(1-slide(u,7.15,9.55)):0;
        double finish=swing&&!slam?slide(t,.73,.967):0;
        gripWeight=kind>=REST?1:swing&&!slam?slide(t,0,.22):drive;
        double gx=idle?0:-source.get(2),gy=idle?1.45:source.get(3),gz=idle?0:source.get(4);
        double restYaw=first?.105:.22,restPitch=first?.10:.115;
        double side=-1;
        double baseYaw=restYaw,basePitch=restPitch;
        double lag=0;
        if(slam){

            double hit=slide(t,.475,.5);
            double authored=source.get(1);
            double descent=min(stopAngle,RelayPlunge.drop(t));
            basePitch=t<.50?mix(qPitch(authored),-RelayPlunge.INITIAL,hit):-descent;
            baseYaw=(t<.50?source.get(0)*(1-hit):0);
            if(t>.7){
                double back=slide(t,.70,.965);
                basePitch=mix(basePitch,restPitch,back);
                baseYaw=mix(baseYaw,restYaw,back);
            }
        }else if(swing){

            baseYaw=projectYaw(source.get(0));
            basePitch=mix(source.get(1)*(first?.31:1),.044,proximity);
        }else if(!idle){
            baseYaw=clip(source.get(0),.96)*.68;
            basePitch=.12+clip(source.get(1),.98)*.42;
            double phase=u*(kind==CAST?.17:kind==OPEN?.117:3.2);
            lag=sin(phase)*.17;
        }
        double firstLimit=first?1.13:1.62;
        drawnYaw=hand*(horizontal?baseYaw:clip(baseYaw,firstLimit));
        azimuth=mix(hand*restYaw,drawnYaw,drive);
        elevation=mix(restPitch,basePitch,drive);
        bend=hand*lag*drive;

        scale=RelayRules.SIZE*((first?.92:1.16)+(first?.312:.138)*(swing?drive:0));

        double attackX=slam?.095*drive:sin(azimuth*hand)*.17;
        double rawX=(gx*.16+attackX)*(1-contact);
        x=hand*mix(first?.417:.045,first?.29+.19*sin(hand*azimuth)+.12*gx:clip(rawX,.205),drive);
        double high=slam&&t<.5?slide(gy,1.35,3.30):0;
        double raise=kind==CAST?.18:kind==OPEN?.06:0;
        y=mix(first?-.29:-.196,first?-.245+high*.54+raise+clip((gy-1.45)*.14,.12)
            :-.147+.305*high+raise+clip((gy-1.45)*.118,.105)*(1-contact),drive);
        z=mix(first?1.02:.49,(first?1.125:.51)+clip((gz-.25)*.085,.048),drive);
        bank=hand*mix(first?1.02:1.22,(slam?1.37:.84)+(idle?0:clip(source.get(8),1.1)*.24),drive);
        torso=idle?0:hand*clip(source.get(5)*.25,.24)*drive;
        lean=idle?0:clip(source.get(6)*.16,.092)*drive;
        if(slam){
            double rear=slide(t,0,.07)*(1-slide(t,.414,.48));
            double push=slide(t,.41,.50)*(1-slide(t,.70,.97));
            if(!first){
                x=mix(x,hand*(.44-.26*high),rear);
                y=mix(y,-.29+.66*high,rear);
                z=mix(z,.21-.19*high,rear);
                x=mix(x,0,push);
                y=mix(y,-.14,push);
                z=mix(z,.55,push);
            }else{
                x+=hand*.17*rear;
                y-=.21*rear;
            }
            lean=mix(lean,.086,push);
        }
        if(swing&&!slam){

            double end=-side*hand;
            if(first)x=mix(x,end*.315,finish);
            else{
                double rear=slide(abs(azimuth),1.16,2.34);
                double shoulder=hand*side*(t<.60?1:-1);
                x=mix(x,shoulder*.514,rear);
                z=mix(z,.237,rear);
            }
            y=mix(y,first?-.267:-.105,finish);
            if(first)z=mix(z,1.09,finish);
            bank=mix(bank,hand*1.03,finish);
            torso=mix(torso,end*.147,finish);lean=mix(lean,-.027,finish);
            if(first&&attack){

                double outer=cameraSweep()*slide(abs(azimuth),.70,1.43);
                x=mix(x,copySign(.68,azimuth),outer);
                y=mix(y,-.32,outer);
                z=mix(z,.76,outer);
            }
        }
        if(casting){

            double back=slide(u,6.95,9.85)*(1-slide(u,12,26));
            double rise=slide(u,0,4.8)*(1-slide(u,7.3,10.15));
            azimuth=mix(hand*restYaw,hand*(-.51+.23*clip(source.get(0),.7)-.28*rise+.23*back),drive);
            elevation=mix(restPitch,.095+.16*rise+.105*back+.22*clip(source.get(1),.55),drive);
            x=mix(hand*(first?.417:.045),-hand*(first?.48:.315),drive);
            y=mix(first?-.29:-.196,(first?-.36:-.30)+.22*back,drive);
            z=mix(first?1.02:.49,(first?1.03:.40)+.21*back,drive);
            torso=hand*clip(torso*hand*.48-.20*rise+.19*back,.24);
            lean=clip(.075*rise-.06*back,.092);
            bend=hand*(.28*rise-.58*back)*drive;
        }
    }

    private static RelayMotion carry(int clip,double phase,int hand,boolean first,boolean alt){
        var m=new RelayMotion(phase,clip,hand,first,alt,0);
        var c=m.sampled;
        double yaw=c.get(0),pitch=c.get(1),gx=-c.get(2),gy=c.get(3),gz=c.get(4);
        if(yaw<0)yaw+=2*PI;
        double shoulder=slide(c.get(18),.25,1.1);
        m.torso=hand*clip(c.get(5)*.225,.24);
        m.lean=clip(c.get(6)*.35,.092);
        m.bank=hand*((first?1.05:1.18)+clip(c.get(8),.7)*.64-.17*shoulder);
        if(first){
            m.x=hand*(.556+clip((gx-.32)*.225,.079)+shoulder*.013);
            m.y=-.482+clip((gy-1.32)*.17,.10)-.072*shoulder;
            m.z=1.175+clip((gz-.38)*.16,.082);
            m.azimuth=hand*(.842-clip((yaw-2.53)*.098,.042)+.042*shoulder);
            m.elevation=-.009+clip(pitch*.36,.13)+.085*shoulder;
        }else{
            m.x=hand*(.215+clip((gx-.31)*.53,.15)+.26*shoulder);
            m.y=-.207+clip((gy-1.24)*.293,.39);
            m.z=.422+clip((gz-.39)*.29,.19)-.093*shoulder;
            m.azimuth=hand*yaw;
            m.elevation=pitch<0?max(-.104,pitch*.307):pitch;
        }
        return m;
    }
    private static double loop(double phase){return phase-floor(phase);}

    public static RelayMotion locomotion(double ticks,double stride,double move,double run,double guard,
            int main,boolean first,boolean alt,RelayMotion parked,double settle){
        double step=loop(stride),g=max(0,min(1,guard));
        int side=parked==null?main:(int)parked.hand;
        RelayMotion rest;
        if(parked!=null){
            rest=parked;
            if(first){
                double u=ease(settle);
                rest.x=mix(rest.x,side*.577,u);rest.y=mix(rest.y,-.50,u);
                rest.z=mix(rest.z,1.18,u);
                rest.azimuth=mix(rest.azimuth,side*.842,u);
                rest.elevation=mix(rest.elevation,.007,u);
            }
        }else{
            rest=carry(REST,loop(ticks*6/508),side,first,alt);
            if(g>0){
                var battle=carry(ALERT,loop(ticks*6/520),side,first,alt);
                rest=battle.follow(rest,g);
                if(g<1){

                    var bridge=carry(READY_IN,g,side,first,alt).follow(
                            carry(RELAX,(1-g)*.48,side,first,alt),g);
                    rest=bridge.follow(rest,.77*sin(PI*g));
                }
            }
        }
        double w=max(0,min(1,move))*ease(settle);
        if(w<=0)return rest;
        var walk=carry(MARCH,step,side,first,alt);
        if(w<1&&parked==null){

            var start=carry(START,.545+.293*w,side,first,alt);
            if(g>0)start=carry(READY_STEP,step,side,first,alt).follow(start,g);
            walk=walk.follow(start,w);
        }
        if(run>0){
            var home=carry(SPRINT,step,side,first,alt);
            if(run<1)home=home.follow(carry(HOME,step,side,first,alt),run);
            walk=home.follow(walk,run);
        }
        var pose=walk.follow(rest,w);

        if(first)pose.walk(stride/.106,.59+.15*run,w);
        return pose;
    }
    private double lateral(double f){
        if(slam)return 0;
        if(horizontal){
            if(!attack||f<=0||t==.60)return 0;

            double v=t<.60?t/.60:(t-.60)/.40;
            double delay=t<.60?.066*v*(1-pow(v,8)):.083*sin(PI*v);
            double old=sampled.yawAt(aaFrame(t-f*delay));
            double head=sampled.get(0);
            double delta=1.19*tanh((old-head)/1.19);
            return hand*drive*(projectYaw(head+delta)-projectYaw(head));
        }

        return bend*(f-.46)*1.25;
    }
    public double yaw(double f,boolean first){
        double d=lateral(f);
        return azimuth+(prior==null?d:mix(prior.yaw(f,first)-prior.azimuth,d,handover));
    }
    public double pitch(double f,boolean first){
        double d=0;
        if(slam&&t<.50&&t>0&&f>0){

            double u=max(0,t-.047*f*slide(t,0,.13)*(1-slide(t,.45,.50)));
            double earlier=qPitch(sampled.at(48*u/26,1));
            d=drive*(1-contact*.12)*1.12*tanh((earlier-qPitch(sampled.get(1)))/1.12);
        }else if(slam&&t>=.50&&t<.70){
            double delayed=t-.031*f*sin(PI*(t-.5)/.2);
            d=min(stopAngle,RelayPlunge.drop(t))-min(stopAngle,RelayPlunge.drop(delayed));
        }
        return elevation+(prior==null?d:mix(prior.pitch(f,first)-prior.elevation,d,handover));
    }
    public double linkYaw(int i){return yaw(s(i),false);}
    public double linkPitch(int i){return pitch(s(i),false);}
    public Vec3 point(Vec3 eye,Vec3 dir,double extent){
        Vec3 right=dir.cross(new Vec3(0,1,0)).normalize();
        if(right.lengthSqr()<.01)right=new Vec3(1,0,0);
        Vec3 up=right.cross(dir);
        double xx=x,yy=y,zz=z;
        double limit=max(0,min(extent,4.05));
        for(int i=0;i<LINK.length&&limit>LINK[i];i++){
            double ds=(min(limit,i+1<LINK.length?LINK[i+1]:4.05)-LINK[i])*scale*.9375;
            double yaw=linkYaw(i),pitch=linkPitch(i);
            double flat=cos(pitch)*ds;
            xx+=sin(yaw)*flat;yy+=sin(pitch)*ds;zz+=cos(yaw)*flat;
        }
        return eye.add(0,-.32,0).add(right.scale(xx)).add(up.scale(yy)).add(dir.scale(zz));
    }
}

package com.betterwhips.client;

import com.betterwhips.castlevania.CastlevaniaWhipKind;
import com.betterwhips.castlevania.CastlevaniaWhipMotion;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import java.util.*;

final class CastlevaniaTipTrail {
    private static final double LIFE=3,MIN_SPEED=CastlevaniaWhipKind.FREE_MIN_SPEED;
    private static final RenderType TYPE=WhipTrailRenderType.createTrail("castlevania_tip_trail");
    private record Sample(Vec3 position,double time,double speed,boolean linked){}
    private record Section(Vec3 position,Vec3 side,double width,int alpha,int color,boolean linked){}
    private static final class Trail {
        final CastlevaniaWhipKind kind;
        final InteractionHand hand;
        final ArrayDeque<Sample> samples=new ArrayDeque<>();
        long tick=Long.MIN_VALUE;
        Trail(CastlevaniaWhipKind kind,InteractionHand hand){this.kind=kind;this.hand=hand;}
    }
    private static final Map<Integer,Trail> TRAILS=new HashMap<>();
    private CastlevaniaTipTrail(){}
    static void clear(){TRAILS.clear();}
    static void retain(Set<Integer> seen){TRAILS.keySet().retainAll(seen);}
    private static Vec3 tip(CastlevaniaWhipMotion.Pose pose){return pose.points()[pose.points().length-1];}
    static void update(int id,CastlevaniaWhipKind kind,InteractionHand hand,CastlevaniaWhipMotion.State motion,long tick,boolean free,boolean ordinary){
        Trail t=TRAILS.get(id);
        if(t!=null&&(t.kind!=kind||t.hand!=hand||!motion.continuousFrames()||tick-t.tick>1)){TRAILS.remove(id);t=null;}
        if(!free){TRAILS.remove(id);t=null;}
        if(!free&&!(ordinary&&kind==CastlevaniaWhipKind.FLAME))return;
        if(free){if(t==null){t=new Trail(kind,hand);TRAILS.put(id,t);}t.tick=tick;prune(t,tick);}
        var frames=motion.frames();
        if(!motion.continuousFrames()||frames==null||frames.length<2)return;
        int n=frames.length-1;
        int particles=0;
        for(int i=1;i<=n;i++){
            Vec3 a=tip(frames[i-1]),b=tip(frames[i]);
            int lo=Math.max(0,i-3),hi=Math.min(n,i+2);
            double speed=tip(frames[lo]).distanceTo(tip(frames[hi]))*20*n/(hi-lo);
            double dist=a.distanceTo(b);
            if(!Double.isFinite(speed)||speed<MIN_SPEED||dist<MIN_SPEED/(20*n)||dist>1)continue;
            double time=tick-1+i/(double)n;
            if(free){
                Sample last=t.samples.peekLast();
                boolean linked=last!=null&&Math.abs(last.time-(time-1.0/n))<1e-6&&last.position.distanceToSqr(a)<1e-6;
                if(!linked)t.samples.add(new Sample(a,time-1.0/n,speed,false));
                t.samples.add(new Sample(b,time,speed,true));
            }
            if(kind==CastlevaniaWhipKind.FLAME&&particles<6&&i%Math.max(1,n/6)==0){
                var level=Minecraft.getInstance().level;
                if(level!=null){
                    Vec3 drift=b.subtract(a).scale(20.0*n*.018);
                    level.addParticle(ParticleTypes.FLAME,b.x,b.y,b.z,drift.x,drift.y+.025,drift.z);
                    particles++;
                }
            }
        }
        if(t!=null)while(t.samples.size()>192)t.samples.removeFirst();
    }
    private static void prune(Trail t,long now){while(!t.samples.isEmpty()&&t.samples.peekFirst().time<now-LIFE-2)t.samples.removeFirst();}
    static void render(PoseStack stack,MultiBufferSource.BufferSource buffers,Vec3 camera,float partial,long now){
        if(TRAILS.isEmpty())return;
        double time=now-1+Math.max(0,Math.min(1,partial));
        Matrix4f matrix=stack.last().pose();VertexConsumer out=null;
        for(Trail t:TRAILS.values()){
            List<Sample> points=new ArrayList<>();
            for(Sample p:t.samples){
                if(p.time<time-LIFE)continue;
                if(p.time>time){
                    if(p.linked&&!points.isEmpty()){
                        Sample a=points.get(points.size()-1);
                        if(p.time>a.time)points.add(new Sample(a.position.lerp(p.position,(time-a.time)/(p.time-a.time)),time,p.speed,true));
                    }
                    break;
                }
                points.add(p);
            }
            Section previous=null;
            for(int i=0;i<points.size();i++){
                Sample p=points.get(i),a=i>0&&p.linked?points.get(i-1):p,b=i+1<points.size()&&points.get(i+1).linked?points.get(i+1):p;
                Vec3 tangent=b.position.subtract(a.position).normalize();
                if(tangent.lengthSqr()<1e-9)tangent=p.position.subtract(a.position).normalize();
                if(tangent.lengthSqr()<1e-9){previous=null;continue;}
                Vec3 side=tangent.cross(camera.subtract(p.position)).normalize();
                if(side.lengthSqr()<1e-9)side=tangent.cross(Math.abs(tangent.y)<.9?new Vec3(0,1,0):new Vec3(1,0,0)).normalize();
                if(previous!=null&&p.linked&&side.dot(previous.side)<0)side=side.scale(-1);
                double fade=Math.max(0,Math.min(1,1-(time-p.time)/LIFE));
                double strength=Math.min(1,.35+(p.speed-MIN_SPEED)/50);
                int color=switch(t.kind){
                    case LEATHER->0xFFFFFF;
                    case THORN->0x73E55A;
                    case CHAIN->0xFFFFFF;
                    case MORNING_STAR->mix(0x1745B8,0x81C9FF,fade);
                    case FLAME->mix(0xEBA33C,0xFF5428,fade);
                };
                int maxAlpha=t.kind==CastlevaniaWhipKind.CHAIN?120:t.kind==CastlevaniaWhipKind.FLAME?135:89;
                Section current=new Section(p.position.subtract(camera),side,.06*Math.sqrt(fade)*strength,(int)(maxAlpha*fade*strength),color,p.linked);
                if(previous!=null&&current.linked){
                    if(out==null)out=buffers.getBuffer(TYPE);
                    band(out,matrix,previous,current,-1,1,.38);
                    band(out,matrix,previous,current,-.55,.55,.62);
                }
                previous=current;
            }
        }
        if(out!=null)buffers.endBatch(TYPE);
    }
    private static int mix(int a,int b,double f){
        int red=(int)((a>>16&255)*(1-f)+(b>>16&255)*f);
        int green=(int)((a>>8&255)*(1-f)+(b>>8&255)*f);
        int blue=(int)((a&255)*(1-f)+(b&255)*f);
        return red<<16|green<<8|blue;
    }
    private static void band(VertexConsumer out,Matrix4f matrix,Section a,Section b,double lo,double hi,double opacity){
        vertex(out,matrix,a,lo,opacity);vertex(out,matrix,a,hi,opacity);vertex(out,matrix,b,hi,opacity);vertex(out,matrix,b,lo,opacity);
    }
    private static void vertex(VertexConsumer out,Matrix4f matrix,Section p,double side,double opacity){
        Vec3 v=p.position.add(p.side.scale(p.width*side));
        out.vertex(matrix,(float)v.x,(float)v.y,(float)v.z).color(p.color>>16&255,p.color>>8&255,p.color&255,(int)Math.round(p.alpha*opacity)).endVertex();
    }
}

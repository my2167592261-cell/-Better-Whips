package com.betterwhips.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;

/** Shader-pack rendering path: reconstructs the original multi-strand lightning in geometry. */
final class LightningShaderpackMesh {
    private LightningShaderpackMesh() {}

    static void emit(PoseStack pose, VertexConsumer out, Vec3[] points, int seed,
                     float intensity, float thickness, LightningWhipVfx.Style style,
                     float[] visibility) {
        if (points == null || points.length < 2 || intensity <= .003F ||
                (visibility != null && visibility.length != points.length)) return;
        List<Vec3> path = new ArrayList<>();
        List<Float> alpha = new ArrayList<>();
        for (int i = 0; i < points.length; i++) {
            Vec3 p = points[i];
            if (p == null || !Double.isFinite(p.x) || !Double.isFinite(p.y) || !Double.isFinite(p.z)) return;
            if (i > 0) {
                Vec3 previous = points[i-1];
                double length = previous.distanceTo(p);
                if (length < 1.0E-7D) continue;
                int steps = Math.max(1, Math.min(12, (int)Math.ceil(length / .075D)));
                for (int j = 1; j < steps; j++) {
                    double t = j / (double)steps;
                    path.add(previous.lerp(p,t));
                    alpha.add(visibility == null ? 1F : (float)(visibility[i-1] + (visibility[i]-visibility[i-1])*t));
                }
            }
            path.add(p);
            alpha.add(visibility == null ? 1F : visibility[i]);
        }
        if (path.size() < 2) return;
        double[] u = new double[path.size()];
        for (int i=1;i<u.length;i++) u[i]=u[i-1]+path.get(i).distanceTo(path.get(i-1));
        double total=u[u.length-1];
        if (total < .001D || total > 31D) return;
        Minecraft mc = Minecraft.getInstance();
        double ticks = mc.level == null ? 0D : mc.level.getGameTime() + mc.getFrameTime();
        double clock = ticks * 1.1D;
        double pulseClock = ticks * 1.8D;
        Vec3[] normals = new Vec3[path.size()];
        Vec3[] binormals = new Vec3[path.size()];
        Vec3 frame=null;
        for (int i=0;i<path.size();i++) {
            Vec3 tangent=path.get(Math.min(path.size()-1,i+1)).subtract(path.get(Math.max(0,i-1)));
            if (tangent.lengthSqr()<1.0E-10D) tangent=new Vec3(0,1,0);
            tangent=tangent.normalize();
            if (frame!=null) frame=frame.subtract(tangent.scale(frame.dot(tangent)));
            if (frame==null || frame.lengthSqr()<1.0E-8D) {
                Vec3 reference=Math.abs(tangent.y)<.85D ? new Vec3(0,1,0) : new Vec3(1,0,0);
                frame=reference.subtract(tangent.scale(reference.dot(tangent)));
            }
            frame=frame.normalize();
            normals[i]=frame;
            binormals[i]=tangent.cross(frame).normalize();
        }
        boolean blockLash = style == LightningWhipVfx.Style.LASH
                && WhipModelAppearance.useBlocks(WhipModelAppearance.Weapon.LIGHTNING);
        int count = style == LightningWhipVfx.Style.WRAP ? 1 : (style == LightningWhipVfx.Style.LASH && total>.6D ? 7 : 3);
        for (int strand=0;strand<count;strand++) {
            int first=0,last=path.size()-1;
            if (strand>=3) {
                int branch=strand-3;
                double start=total*(.10D+branch*.21D+Math.floorMod(seed+branch*7,11)*.003D);
                double end=Math.min(total*.97D,start+Math.min(.95D,total*.18D));
                while (first<path.size()-2 && u[first]<start) first++;
                last=first+1;
                while (last<path.size()-1 && u[last]<end) last++;
                if (last-first<2) continue;
            }
            Vec3[] electric = new Vec3[last-first+1];
            for (int i=first;i<=last;i++) {
                double[] offset=displacement(u[i],u[first],u[last],total,seed,strand,
                        style==LightningWhipVfx.Style.LASH ? 0 : 1,clock);
                electric[i-first]=path.get(i).add(normals[i].scale(offset[0]*thickness))
                        .add(binormals[i].scale(offset[1]*thickness));
            }
            double width=strand==0 ? 1D : strand<3 ? .43D : .28D;
            int sides = blockLash ? 4 : strand == 0 ? 8 : 6;
            for (int i=0;i<electric.length-1;i++) {
                int index=first+i;
                Vec3 a=electric[i], b=electric[i+1];
                Vec3 tangent=b.subtract(a);
                if (tangent.lengthSqr()<1.0E-10D) continue;
                tangent=tangent.normalize();
                Vec3 n=normals[index].subtract(tangent.scale(normals[index].dot(tangent)));
                if (n.lengthSqr()<1.0E-8D) n=binormals[index];
                n=n.normalize();
                Vec3 binormal=tangent.cross(n).normalize();
                double p0=(u[index]-u[first])/Math.max(.001D,u[last]-u[first]);
                double p1=(u[index+1]-u[first])/Math.max(.001D,u[last]-u[first]);
                double taper0=taper(strand,style,p0),taper1=taper(strand,style,p1);
                double pulse0=.88D+.12D*Math.sin(u[index]*7D-pulseClock);
                double pulse1=.88D+.12D*Math.sin(u[index+1]*7D-pulseClock);
                double visibilityFloor=style==LightningWhipVfx.Style.LINK ? .82D : .0D;
                double fade0=clamp(Math.max(visibilityFloor,intensity*alpha.get(index))*pulse0*(strand>=3?.75D*(1D-smooth(.76D,1D,p0)):1D));
                double fade1=clamp(Math.max(visibilityFloor,intensity*alpha.get(index+1))*pulse1*(strand>=3?.75D*(1D-smooth(.76D,1D,p1)):1D));
                double core=.027D*width*thickness;
                double glow=.115D*Math.sqrt(width)*thickness;
                tubeQuad(pose,out,a,b,n,binormal,glow*.98D*taper0,glow*.98D*taper1,
                        sides,9,51,225,fade0*.025D,fade1*.025D);
                tubeQuad(pose,out,a,b,n,binormal,glow*.46D*taper0,glow*.46D*taper1,
                        sides,19,92,255,fade0*.078D,fade1*.078D);
                tubeQuad(pose,out,a,b,n,binormal,core*taper0,core*taper1,
                        sides,38,135,255,fade0*.94D,fade1*.94D);
            }
        }
    }

    private static double taper(int strand, LightningWhipVfx.Style style,double progress) {
        double result=style==LightningWhipVfx.Style.LASH ? 1D-.58D*progress : .85D;
        if(strand>=3) result*=1D-.95D*smooth(.60D,1D,progress);
        return result;
    }

    private static double[] displacement(double u,double start,double end,double total,int seed,int strand,int mode,double clock) {
        double edge=Math.min(.32D,Math.max(.04D,end*.25D));
        double root=smooth(0D,edge,u);
        root*=smooth(0D,mode!=0?edge:Math.min(.24D,Math.max(.07D,end*.028D)),end-u);
        double dx=field(u*6.2D,0D,seed,clock)*.100D+field(u*11.3D,17D,seed,clock)*.035D;
        double dy=field(u*6.7D,31D,seed,clock)*.100D+field(u*10.7D,59D,seed,clock)*.035D;
        if(strand==1 || strand==2) {
            dx+=field(u*7.3D,81D+strand*13D,seed,clock)*.115D;
            dy+=field(u*8.6D,139D+strand*17D,seed,clock)*.115D;
        } else if(strand>=3) {
            double t=clamp((u-start)/Math.max(.001D,end-start));
            double azimuth=hash(strand*41D,seed)*Math.PI*2D+field(.1D,151D+strand,seed,clock)*.7D;
            double drift=(.24D+.14D*hash(strand*9D,seed))*t;
            dx+=Math.cos(azimuth)*drift+field(u*12D,121D+strand,seed,clock)*.065D*t;
            dy+=Math.sin(azimuth)*drift+field(u*13D,201D+strand,seed,clock)*.065D*t;
        }
        return new double[]{dx*root,dy*root};
    }

    private static double field(double x,double offset,int seed,double clock) {
        double k=Math.floor(clock);
        double blend=smooth(0D,.35D,fract(clock));
        return jag(x,k+offset,seed)*(1D-blend)+jag(x,k+1D+offset,seed)*blend;
    }
    private static double jag(double x,double key,int seed) {
        double k=Math.floor(x), t=fract(x);
        return (hash(k+key*97D,seed)*(1D-t)+hash(k+1D+key*97D,seed)*t)*2D-1D;
    }
    private static double hash(double p,int seed) {return fract(Math.sin(p*127.1D+Math.floorMod(seed,251)*3.17D)*43758.5453D);}
    private static double fract(double n){return n-Math.floor(n);}
    private static double clamp(double n){return Math.max(0D,Math.min(1D,n));}
    private static double smooth(double a,double b,double x){double t=clamp((x-a)/Math.max(1.0E-8D,b-a));return t*t*(3D-2D*t);}

    private static void tubeQuad(PoseStack pose,VertexConsumer out,Vec3 a,Vec3 b,Vec3 n,Vec3 binormal,
                                 double ra,double rb,int sides,int red,int green,int blue,double alphaA,double alphaB) {
        if(alphaA<.002D && alphaB<.002D) return;
        for(int j=0;j<sides;j++) {
            double angle=j*Math.PI*2D/sides, next=(j+1)*Math.PI*2D/sides;
            Vec3 radial0=n.scale(Math.cos(angle)).add(binormal.scale(Math.sin(angle)));
            Vec3 radial1=n.scale(Math.cos(next)).add(binormal.scale(Math.sin(next)));
            vertex(pose,out,a.add(radial0.scale(ra)),red,green,blue,alphaA);
            vertex(pose,out,a.add(radial1.scale(ra)),red,green,blue,alphaA);
            vertex(pose,out,b.add(radial1.scale(rb)),red,green,blue,alphaB);
            vertex(pose,out,b.add(radial0.scale(rb)),red,green,blue,alphaB);
        }
    }

    private static void vertex(PoseStack pose,VertexConsumer out,Vec3 p,int r,int g,int b,double alpha) {
        out.vertex(pose.last().pose(),(float)p.x,(float)p.y,(float)p.z)
                .color(r,g,b,Math.max(0,Math.min(255,(int)Math.round(alpha*255D)))).endVertex();
    }
}

package com.betterwhips.client;

import com.betterwhips.client.LightningWhipVfx.Style;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.List;

final class LightningArcMesh {
    private LightningArcMesh() {}
    static void emit(PoseStack stack, VertexConsumer out, Vec3[] points, int seed,
            float intensity, float thickness, Style style) {
        emit(stack, out, points, seed, intensity, thickness, style, null);
    }

    static void emit(PoseStack stack, VertexConsumer out, Vec3[] points, int seed,
            float intensity, float thickness, Style style, float[] pointVisibility) {
        if (points.length < 2 || intensity <= .003f) return;
        if (pointVisibility != null && pointVisibility.length != points.length) return;
        List<Vec3> refined = new ArrayList<>();
        List<Float> refinedVisibility = pointVisibility == null ? null : new ArrayList<>();
        for (int i = 0; i < points.length; i++) {
            Vec3 p = points[i];
            if (p == null || !Double.isFinite(p.x + p.y + p.z)) return;
            if (i > 0) {
                double distance = points[i-1].distanceTo(p);
                if (distance < 1e-7) continue;
                int steps = style == Style.LASH ? Math.min(4, (int)Math.ceil(distance / .095)) : 1;
                for (int j = 1; j < steps; j++) {
                    double t = (double)j / steps;
                    refined.add(points[i-1].lerp(p, t));
                    if (refinedVisibility != null) {
                        refinedVisibility.add((float)(pointVisibility[i-1] +
                                (pointVisibility[i] - pointVisibility[i-1]) * t));
                    }
                }
            }
            refined.add(p);
            if (refinedVisibility != null) refinedVisibility.add(pointVisibility[i]);
        }
        if (refined.size() < 2) return;
        Matrix4f matrix = stack.last().pose();
        float scale = thickness * (float)Math.cbrt(Math.abs(matrix.determinant()));
        if (!Float.isFinite(scale) || scale < 1e-5f) return;
        int encodedScale = Math.max(1, Math.min(127, Math.round(64f + 8f * (float)(Math.log(scale)/Math.log(2)))));
        Knot[] knots = new Knot[refined.size()];
        Vec3 frame = null;
        float u = 0f;
        for (int i = 0; i < knots.length; i++) {
            Vec3 p = refined.get(i);
            if (i > 0) u += (float)p.distanceTo(refined.get(i-1));
            Vec3 tangent = refined.get(Math.min(i+1,knots.length-1)).subtract(refined.get(Math.max(0,i-1))).normalize();
            if (tangent.lengthSqr() < .1) tangent = new Vec3(0,1,0);
            if (frame != null) frame = frame.subtract(tangent.scale(frame.dot(tangent)));
            if (frame == null || frame.lengthSqr() < 1e-6) {
                Vec3 reference = Math.abs(tangent.y) < .85 ? new Vec3(0,1,0) : new Vec3(1,0,0);
                frame = reference.subtract(tangent.scale(reference.dot(tangent)));
            }
            frame = frame.normalize();
            Vector3f pos = matrix.transformPosition(p.toVector3f());
            Vector3f t = matrix.transformDirection(tangent.toVector3f()).normalize();
            Vector3f n = matrix.transformDirection(frame.toVector3f()).normalize();
            n.sub(new Vector3f(t).mul(n.dot(t))).normalize();
            int[] oct = octEncode(n);
            float localVisibility = refinedVisibility == null ? 1.0f :
                    Math.max(0.0f, Math.min(1.0f, refinedVisibility.get(i)));
            int localAlpha = Math.max(1, Math.min(255, Math.round(intensity * localVisibility * 255f)));
            knots[i] = new Knot(pos.x,pos.y,pos.z,t.x,t.y,t.z,oct[0],oct[1],u,localAlpha);
        }
        if (u < .001f || u > 31f) return;
        int mode = style == Style.LASH ? 0 : 16;
        boolean blockLash = style == Style.LASH
                && WhipModelAppearance.useBlocks(WhipModelAppearance.Weapon.LIGHTNING);
        int sides = blockLash ? 4 : style == Style.LASH ? 8 : 6;
        int strandSides = blockLash ? 4 : 6;
        int seedByte = Math.floorMod(seed, 251);
        tube(out,knots,0,knots.length-1,sides,seedByte,mode,encodedScale);
        if (style != Style.WRAP) {
            tube(out,knots,0,knots.length-1,strandSides,seedByte,mode+1,encodedScale);
            if (style == Style.LASH) tube(out,knots,0,knots.length-1,strandSides,seedByte,2,encodedScale);
        }
        if (style == Style.LASH && u > .6f) {
            for (int branch = 0; branch < 4; branch++) {
                float start = u * (.10f + branch*.21f + Math.floorMod(seed+branch*7,11)*.003f);
                float end = Math.min(u*.97f, start + Math.min(.95f,u*.18f));
                int first = 0;
                while (first < knots.length-2 && knots[first].u < start) first++;
                int last = first+1;
                while (last < knots.length-1 && knots[last].u < end) last++;
                tube(out,knots,first,last,strandSides,seedByte,3+branch,encodedScale);
            }
        }
    }
    private static void tube(VertexConsumer out, Knot[] knots, int first, int last, int sides,
            int seed, int strand, int scale) {
        int start = Math.round(knots[first].u*1000f), end = Math.round(knots[last].u*1000f);
        for (int layer = 0; layer < 2; layer++) {
            int code = scale + layer*128;
            for (int i = first; i < last; i++) {
                for (int side = 0; side < sides; side++) {
                    float a = (float)(Math.PI*2*side/sides), b = (float)(Math.PI*2*(side+1)/sides);
                    vertex(out,knots[i],a,seed,strand,code,start,end);
                    vertex(out,knots[i],b,seed,strand,code,start,end);
                    vertex(out,knots[i+1],b,seed,strand,code,start,end);
                    vertex(out,knots[i+1],a,seed,strand,code,start,end);
                }
            }

            for (int cap : new int[]{first,last}) {
                for (int side = 0; side < sides; side++) {
                    vertex(out,knots[cap],(float)(Math.PI*2*side/sides),seed,strand,code,start,end);
                    vertex(out,knots[cap],-1f,seed,strand,code,start,end);
                    vertex(out,knots[cap],-1f,seed,strand,code,start,end);
                    vertex(out,knots[cap],(float)(Math.PI*2*(side+1)/sides),seed,strand,code,start,end);
                }
            }
        }
    }

    static void emitCompat(PoseStack stack, VertexConsumer out, Vec3[] points, int seed,
            float intensity, float thickness, Style style) {
        emitCompat(stack, out, points, seed, intensity, thickness, style, null);
    }

    static void emitCompat(PoseStack stack, VertexConsumer out, Vec3[] points, int seed,
            float intensity, float thickness, Style style, float[] pointVisibility) {
        emitCompat(stack,out,points,seed,intensity,thickness,style,pointVisibility,false);
    }

    static void emitBlueArc(PoseStack stack, VertexConsumer out, Vec3[] points, int seed,
            float intensity, float thickness, Style style, float[] pointVisibility) {
        emitCompat(stack,out,points,seed,intensity,thickness,style,pointVisibility,true);
    }

    private static void emitCompat(PoseStack stack, VertexConsumer out, Vec3[] points, int seed,
            float intensity, float thickness, Style style, float[] pointVisibility, boolean bluePalette) {
        if (points.length < 2 || intensity <= .003f) return;
        if (pointVisibility != null && pointVisibility.length != points.length) return;
        List<Vec3> refined = new ArrayList<>();
        List<Float> refinedVisibility = new ArrayList<>();
        for (int i = 0; i < points.length; ++i) {
            Vec3 point = points[i];
            if (point == null || !Double.isFinite(point.x + point.y + point.z)) return;
            if (i > 0) {
                Vec3 previous = points[i - 1];
                double distance = previous.distanceTo(point);
                if (distance < 1.0E-7) continue;
                int steps = style == Style.LASH
                        ? Math.min(5, Math.max(1, (int)Math.ceil(distance / .095D)))
                        : Math.min(4, Math.max(1, (int)Math.ceil(distance / .15D)));
                for (int step = 1; step < steps; ++step) {
                    double t = step / (double)steps;
                    refined.add(previous.lerp(point, t));
                    refinedVisibility.add(pointVisibility == null ? 1.0F
                            : (float)(pointVisibility[i - 1]
                            + (pointVisibility[i] - pointVisibility[i - 1]) * t));
                }
            }
            refined.add(point);
            refinedVisibility.add(pointVisibility == null ? 1.0F : pointVisibility[i]);
        }
        if (refined.size() < 2) return;
        double totalLength = 0.0D;
        for (int i = 1; i < refined.size(); ++i) totalLength += refined.get(i).distanceTo(refined.get(i - 1));
        if (totalLength < .001D) return;
        float time = 0.0F;
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.level != null) time = mc.level.getGameTime() + mc.getFrameTime();
        Vec3[] electric = new Vec3[refined.size()];
        for (int i = 0; i < electric.length; ++i) {
            Vec3 p = refined.get(i);
            Vec3 tangent = refined.get(Math.min(i + 1, electric.length - 1))
                    .subtract(refined.get(Math.max(0, i - 1)));
            if (tangent.lengthSqr() < 1.0E-8D) tangent = new Vec3(0.0D, 1.0D, 0.0D);
            tangent = tangent.normalize();
            Vec3 reference = Math.abs(tangent.y) < .86D ? new Vec3(0.0D, 1.0D, 0.0D)
                    : new Vec3(1.0D, 0.0D, 0.0D);
            Vec3 normal = tangent.cross(reference);
            if (normal.lengthSqr() < 1.0E-8D) normal = tangent.cross(new Vec3(0.0D, 0.0D, 1.0D));
            normal = normal.normalize();
            Vec3 binormal = tangent.cross(normal).normalize();
            double u = i / (double)(electric.length - 1);
            double fade = Math.min(1.0D, Math.min(u * 12.0D, (1.0D - u) * 12.0D));
            double amplitude = (style == Style.LASH ? .105D : .075D) * Math.max(.35F, thickness) * fade;
            double phase = seed * .731D + time * 3.1D;
            double dx = Math.sin(i * 1.67D + phase) * .72D + Math.sin(i * 3.79D - phase * 1.31D) * .28D;
            double dy = Math.cos(i * 1.93D - phase * 1.17D) * .72D + Math.cos(i * 4.13D + phase) * .28D;
            electric[i] = p.add(normal.scale(dx * amplitude)).add(binormal.scale(dy * amplitude));
        }

        Vec3[] normals=null, binormals=null;
        if(style!=Style.WRAP){
            normals=new Vec3[electric.length];binormals=new Vec3[electric.length];
            for(int i=0;i<electric.length;i++){
                Vec3 tangent=electric[Math.min(i+1,electric.length-1)].subtract(electric[Math.max(0,i-1)]);
                if(tangent.lengthSqr()<1.0E-8D)tangent=new Vec3(0.0D,1.0D,0.0D);
                tangent=tangent.normalize();
                Vec3 reference=Math.abs(tangent.y)<.86D?new Vec3(0.0D,1.0D,0.0D):new Vec3(1.0D,0.0D,0.0D);
                Vec3 normal=tangent.cross(reference);
                if(normal.lengthSqr()<1.0E-8D)normal=tangent.cross(new Vec3(0.0D,0.0D,1.0D));
                normals[i]=normal.normalize();binormals[i]=tangent.cross(normals[i]).normalize();
            }
        }
        PoseStack.Pose pose = stack.last();
        float baseWidth = (style == Style.LASH ? .022F : .018F) * Math.max(.25F, thickness);
        emitCompatStrand(pose, out, electric, normals, binormals, refinedVisibility, 0, electric.length - 1,
                seed, time, baseWidth, intensity, 0, false, bluePalette);
        if (style != Style.WRAP) {
            emitCompatStrand(pose, out, electric, normals, binormals, refinedVisibility, 0, electric.length - 1,
                    seed + 13, time, baseWidth * .48F, intensity * .75F, 1, false, bluePalette);
            emitCompatStrand(pose, out, electric, normals, binormals, refinedVisibility, 0, electric.length - 1,
                    seed + 29, time, baseWidth * .43F, intensity * .70F, 2, false, bluePalette);
        }
        if (style == Style.LASH && totalLength > .6D) {
            for (int branch = 0; branch < 4; ++branch) {
                int first = Math.max(1, Math.min(electric.length - 2,
                        (int)(electric.length * (.10D + branch * .21D))));
                int last = Math.min(electric.length - 1,
                        first + Math.max(2, (int)(electric.length * .15D)));
                if (last - first < 2) continue;
                emitCompatStrand(pose, out, electric, normals, binormals, refinedVisibility, first, last,
                        seed + branch * 47, time, baseWidth * .34F, intensity * .72F, branch + 3, true, bluePalette);
            }
        }
    }

    private static void emitCompatStrand(PoseStack.Pose pose, VertexConsumer out,
            Vec3[] electric, Vec3[] normals, Vec3[] binormals, List<Float> visibility, int first, int last,
            int seed, float time, float width, float intensity, int strand, boolean branch, boolean bluePalette) {
        Vec3[] path = new Vec3[last - first + 1];
        for (int i = first; i <= last; ++i) {
            Vec3 point = electric[i];
            if (strand != 0) {
                Vec3 normal=normals[i],binormal=binormals[i];
                double u = (i - first) / (double)Math.max(1, last - first);
                double drift = branch ? (.10D + .24D * u) * u
                        : .075D * Math.sin(Math.PI * u);
                double phase = seed * .61D + time * (branch ? 2.1D : 2.8D);
                point = point.add(normal.scale(drift * Math.sin(phase + strand * 1.7D + i * .47D)))
                        .add(binormal.scale(drift * Math.cos(phase * .83D + strand * 2.1D + i * .61D)));
            }
            path[i - first] = point;
        }
        for (int i = 0; i < path.length - 1; ++i) {
            Vec3 start = path[i], end = path[i + 1];
            Vec3 tangent = end.subtract(start);
            if (tangent.lengthSqr() < 1.0E-8D) continue;
            tangent = tangent.normalize();
            Vec3 reference = Math.abs(tangent.y) < .86D ? new Vec3(0.0D, 1.0D, 0.0D)
                    : new Vec3(1.0D, 0.0D, 0.0D);
            Vec3 sideA = tangent.cross(reference);
            if (sideA.lengthSqr() < 1.0E-8D) sideA = tangent.cross(new Vec3(0.0D, 0.0D, 1.0D));
            sideA = sideA.normalize();
            Vec3 sideB = tangent.cross(sideA).normalize();
            float u0 = i / (float)Math.max(1, path.length - 1);
            float u1 = (i + 1) / (float)Math.max(1, path.length - 1);
            float pulse = .86F + .14F * (float)Math.sin(time * 11.0F + seed * .23F + i * .31F);
            float fade0 = branch ? 1.0F - (float)Math.pow(u0, 3.0D) : 1.0F;
            float fade1 = branch ? 1.0F - (float)Math.pow(u1, 3.0D) : 1.0F;
            int oa = compatAlpha(92.0F * intensity * visibility.get(first + i) * fade0 * pulse);
            int ob = compatAlpha(92.0F * intensity * visibility.get(first + i + 1) * fade1 * pulse);
            int ca = compatAlpha(238.0F * intensity * visibility.get(first + i) * fade0 * pulse);
            int cb = compatAlpha(238.0F * intensity * visibility.get(first + i + 1) * fade1 * pulse);
            if (bluePalette) {

                emitCompatRibbon(pose, out, start, end, sideA, width * 3.6F, 9, 64, 255, oa, ob);
                emitCompatRibbon(pose, out, start, end, sideB, width * 3.6F, 9, 48, 255, oa, ob);
                emitCompatRibbon(pose, out, start, end, sideA, width, 194, 230, 255, ca, cb);
                emitCompatRibbon(pose, out, start, end, sideB, width, 105, 176, 255, ca, cb);
            } else {
            emitCompatRibbon(pose, out, start, end, sideA, width * 3.6F, 40, 112, 255, oa, ob);
            emitCompatRibbon(pose, out, start, end, sideB, width * 3.6F, 32, 82, 255, oa, ob);
            emitCompatRibbon(pose, out, start, end, sideA, width, 210, 242, 255, ca, cb);
            emitCompatRibbon(pose, out, start, end, sideB, width, 152, 220, 255, ca, cb);
            }
        }
    }

    private static int compatAlpha(float value) {
        return Math.max(0, Math.min(255, Math.round(value)));
    }

    private static void emitCompatRibbon(PoseStack.Pose pose, VertexConsumer out,
            Vec3 start, Vec3 end, Vec3 side, float halfWidth,
            int red, int green, int blue, int startAlpha, int endAlpha) {
        Vec3 offset = side.scale(halfWidth);
        compatVertex(pose, out, start.subtract(offset), red, green, blue, startAlpha);
        compatVertex(pose, out, start.add(offset), red, green, blue, startAlpha);
        compatVertex(pose, out, end.add(offset), red, green, blue, endAlpha);
        compatVertex(pose, out, end.subtract(offset), red, green, blue, endAlpha);
    }

    private static void compatVertex(PoseStack.Pose pose, VertexConsumer out, Vec3 point,
            int red, int green, int blue, int alpha) {
        out.vertex(pose.pose(), (float)point.x, (float)point.y, (float)point.z)
                .color(red, green, blue, Math.max(0, Math.min(255, alpha))).endVertex();
    }

    private static int[] octEncode(Vector3f n) {
        float inverse = 1f/(Math.abs(n.x)+Math.abs(n.y)+Math.abs(n.z));
        float x=n.x*inverse,y=n.y*inverse;
        if (n.z < 0f) {
            float oldX=x;
            x=(1f-Math.abs(y))*(oldX>=0?1:-1);
            y=(1f-Math.abs(oldX))*(y>=0?1:-1);
        }
        return new int[]{Math.round(x*32767f),Math.round(y*32767f)};
    }
    private static void vertex(VertexConsumer out, Knot p, float angle, int seed, int strand,
            int scaleAndLayer, int start, int end) {

        out.vertex(p.x,p.y,p.z).color(seed,strand,scaleAndLayer,p.alpha)
            .uv(p.u,angle).overlayCoords(p.nx,p.ny).uv2(start,end).normal(p.tx,p.ty,p.tz).endVertex();
    }
    private record Knot(float x,float y,float z,float tx,float ty,float tz,int nx,int ny,float u,int alpha) {}
}

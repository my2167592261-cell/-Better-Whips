package com.betterwhips.client;

import com.betterwhips.client.mixin.WhipBufferFormatAccessor;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class FlameVertexBatch implements AutoCloseable {
    static int rgba(int rgb,int alpha){
        int packed=(rgb<<8)|(alpha&255);
        return ByteOrder.nativeOrder()==ByteOrder.LITTLE_ENDIAN?Integer.reverseBytes(packed):packed;
    }
    private static final int STRIDE=16, CAPACITY=65536;
    private static final class Scratch {
        final ByteBuffer bytes=ByteBuffer.allocateDirect(CAPACITY).order(ByteOrder.nativeOrder());
        final Vector4f vector=new Vector4f();
        boolean busy;
    }
    private static final ThreadLocal<Scratch> SCRATCH=ThreadLocal.withInitial(Scratch::new);
    private final VertexConsumer target;
    private final BufferBuilder builder;
    private final Scratch scratch;
    private boolean closed;
    private int vertices;

    FlameVertexBatch(VertexConsumer target, boolean spatial) {
        this.target=target;
        BufferBuilder candidate=null; Scratch lease=null;

        if(spatial && WhipRenderDiagnostics.bulkEnabled() && !ShaderCompat.isShaderPackInUse()
                && target instanceof BufferBuilder b && target instanceof WhipBufferFormatAccessor a
                && b.building() && a.betterWhips$format()==DefaultVertexFormat.POSITION_COLOR
                && a.betterWhips$mode()==VertexFormat.Mode.QUADS && a.betterWhips$elementIndex()==0
                && !a.betterWhips$indexOnly() && DefaultVertexFormat.POSITION_COLOR.getVertexSize()==STRIDE) {
            Scratch s=SCRATCH.get();
            if(!s.busy){s.busy=true;s.bytes.clear();candidate=b;lease=s;}
        }
        builder=candidate;scratch=lease;
    }
    void vertex(Matrix4f matrix,float x,float y,float z,int rgb,int alpha){
        if(scratch==null){target.vertex(matrix,x,y,z).color(rgb>>16&255,rgb>>8&255,rgb&255,alpha).endVertex();return;}

        Vector4f v=matrix.transform(scratch.vector.set(x,y,z,1));
        scratch.bytes.putFloat(v.x).putFloat(v.y).putFloat(v.z);
        scratch.bytes.putInt(rgba(rgb,alpha));
        vertices++;
        if(!scratch.bytes.hasRemaining())flush();
    }
    private void flush(){
        if(scratch==null||scratch.bytes.position()==0)return;

        long started=WhipRenderDiagnostics.start();
        scratch.bytes.flip();
        builder.putBulkData(scratch.bytes);
        scratch.bytes.clear();
        WhipRenderDiagnostics.bulkVertices(vertices);
        WhipRenderDiagnostics.end(WhipRenderDiagnostics.Kind.FLAME_BULK,started);
        vertices=0;
    }
    void finish(){flush();}
    @Override public void close(){
        if(closed)return;closed=true;

        if(scratch!=null){scratch.bytes.clear();scratch.busy=false;}
    }
}

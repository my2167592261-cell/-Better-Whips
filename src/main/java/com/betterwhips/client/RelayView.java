package com.betterwhips.client;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

final class RelayView {
    static void axes(Matrix4f out,WhipWorldRenderSpace.Capture view,Vec3 socket,Vec3 point){
        Vec3 x=view.toVertex(socket.add(-1,0,0)).subtract(point);
        Vec3 y=view.toVertex(socket.add(0,1,0)).subtract(point);
        Vec3 z=view.toVertex(socket.add(0,0,-1)).subtract(point);
        out.set((float)x.x,(float)x.y,(float)x.z,0,
                (float)y.x,(float)y.y,(float)y.z,0,
                (float)z.x,(float)z.y,(float)z.z,0,0,0,0,1);
    }
}

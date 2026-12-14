package com.betterwhips.client;

import com.betterwhips.relay.RelayPlunge;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

final class RelayStamp {
    static void transform(Matrix4f out, RelayPlunge.Mark frame, Vec3 origin, float height) {
        var x=frame.right().scale(frame.halfWidth()/200.);
        var y=frame.normal().scale(height);
        var z=frame.forward().scale(frame.length()/720.);
        out.set((float)x.x,(float)x.y,(float)x.z,0,
                (float)y.x,(float)y.y,(float)y.z,0,
                (float)z.x,(float)z.y,(float)z.z,0,
                (float)origin.x,(float)origin.y,(float)origin.z,1);
    }
}

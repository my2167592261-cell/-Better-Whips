package com.betterwhips.client.mixin;

import com.betterwhips.relay.RelayDomain;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.RelativeMovement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class RelayConnectionMixin {
    @Inject(method="teleport(DDDFFLjava/util/Set;)V",at=@At("HEAD"),cancellable=true,require=1)
    private void betterWhips$destination(double x,double y,double z,float yaw,float pitch,java.util.Set<RelativeMovement> flags,CallbackInfo ci){
        var c=(ServerGamePacketListenerImpl)(Object)this;
        var fixed=RelayDomain.correction(c.player,x,y,z,false);
        if(fixed!=null){
            c.teleport(fixed.x,fixed.y,fixed.z,yaw,pitch);
            ci.cancel();
        }
    }
}

package com.betterwhips.client.mixin;

import com.betterwhips.relay.RelayDomain;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class RelayBoundaryMixin {
    @ModifyVariable(method="move",at=@At("HEAD"),argsOnly=true,require=1)
    private Vec3 betterWhips$atWall(Vec3 step){
        return RelayDomain.constrain((Entity)(Object)this,step);
    }
    @Inject(method="setPosRaw",at=@At("HEAD"),cancellable=true,require=1)
    private void betterWhips$position(double x,double y,double z,CallbackInfo ci){
        Entity self=(Entity)(Object)this;
        Vec3 fixed=RelayDomain.correction(self,x,y,z,true);
        if(fixed!=null){
            self.setPosRaw(fixed.x,fixed.y,fixed.z);
            ci.cancel();
        }
    }
    @Inject(method="push(Lnet/minecraft/world/entity/Entity;)V",at=@At("HEAD"),cancellable=true,require=1)
    private void relay$push(Entity other,CallbackInfo ci){
        if(RelayDomain.separated((Entity)(Object)this,other))ci.cancel();
    }
}

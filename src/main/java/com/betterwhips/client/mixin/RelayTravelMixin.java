package com.betterwhips.client.mixin;

import com.betterwhips.relay.RelayDomain;
import net.minecraft.world.entity.*;
import net.minecraft.server.level.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(ServerPlayer.class)
public abstract class RelayTravelMixin {
    @Inject(method="teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDFF)V",at=@At("HEAD"),cancellable=true,require=1)
    private void betterWhips$world(ServerLevel level,double x,double y,double z,float yaw,float pitch,CallbackInfo ci){
        var p=(ServerPlayer)(Object)this;
        if(level!=p.level()&&RelayDomain.bound(p))ci.cancel();
    }
    @Inject(method="teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDLjava/util/Set;FF)Z",at=@At("HEAD"),cancellable=true,require=1)
    private void betterWhips$transfer(ServerLevel level,double x,double y,double z,java.util.Set<RelativeMovement> rel,float yaw,float pitch,CallbackInfoReturnable<Boolean> ci){
        var p=(ServerPlayer)(Object)this;
        if(level!=p.level()&&RelayDomain.bound(p))ci.setReturnValue(false);
    }
    @Inject(method="setCamera",at=@At("HEAD"),cancellable=true,require=1)
    private void betterWhips$follow(Entity other,CallbackInfo ci){
        var p=(ServerPlayer)(Object)this;
        if(other!=null&&p!=other&&(RelayDomain.bound(p)||RelayDomain.separated(p,other)))ci.cancel();
    }
}

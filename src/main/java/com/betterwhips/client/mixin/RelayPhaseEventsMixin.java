package com.betterwhips.client.mixin;

import com.betterwhips.relay.RelayDomain;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.world.level.gameevent.*;
import net.minecraft.world.phys.Vec3;
import java.util.Optional;

@Mixin(EuclideanGameEventListenerRegistry.class)
public abstract class RelayPhaseEventsMixin {
    @Inject(method="getPostableListenerPosition(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/level/gameevent/GameEventListener;)Ljava/util/Optional;",at=@At("HEAD"),cancellable=true,require=1)
    private static void relay$canHear(ServerLevel level,Vec3 pos,GameEventListener listener,CallbackInfoReturnable<Optional<Vec3>> ci){
        if(!RelayDomain.receives(level,listener.getListenerSource(),null))ci.setReturnValue(Optional.empty());
    }
}

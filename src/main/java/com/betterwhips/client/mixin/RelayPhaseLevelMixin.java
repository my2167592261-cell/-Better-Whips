package com.betterwhips.client.mixin;

import com.betterwhips.relay.RelayDomain;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.entity.Entity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.network.protocol.game.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.world.level.Level.class)
public abstract class RelayPhaseLevelMixin {
    @Inject(method="setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",at=@At("HEAD"),cancellable=true,require=1)
    private void relay$readOnly(CallbackInfoReturnable<Boolean> ci){
        if(RelayDomain.protectedWorld())ci.setReturnValue(false);
    }
    @Inject(method="destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z",at=@At("HEAD"),cancellable=true,require=1)
    private void relay$noDrops(net.minecraft.core.BlockPos pos,boolean drop,Entity actor,int depth,CallbackInfoReturnable<Boolean> ci){
        if(RelayDomain.protectedWorld()||RelayDomain.isolated(actor))ci.setReturnValue(false);
    }
    @ModifyVariable(method="getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;",at=@At("HEAD"),argsOnly=true,require=1)
    private java.util.function.Predicate<Entity> relay$adjacent(java.util.function.Predicate<Entity> test,
            Entity actor,net.minecraft.world.phys.AABB box,java.util.function.Predicate<Entity> original){
        return RelayDomain.select((net.minecraft.world.level.Level)(Object)this,actor,test);
    }
    @ModifyVariable(method="getEntities(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;Ljava/util/List;I)V",at=@At("HEAD"),argsOnly=true,require=1)
    private java.util.function.Predicate<Entity> relay$area(java.util.function.Predicate<Entity> test){
        return RelayDomain.select((net.minecraft.world.level.Level)(Object)this,null,test);
    }

    @Inject(method={"isDay()Z","isThundering()Z","isRaining()Z","isRainingAt(Lnet/minecraft/core/BlockPos;)Z"},at=@At("HEAD"),cancellable=true,require=4)
    private void relay$clear(CallbackInfoReturnable<Boolean> ci){
        if(RelayDomain.protectedWorld())ci.setReturnValue(false);
    }
    @Inject(method="isNight()Z",at=@At("HEAD"),cancellable=true,require=1)
    private void relay$night(CallbackInfoReturnable<Boolean> ci){
        if(RelayDomain.protectedWorld())ci.setReturnValue(true);
    }
    @Inject(method="getDayTime()J",at=@At("HEAD"),cancellable=true,require=1)
    private void relay$time(CallbackInfoReturnable<Long> ci){
        if(RelayDomain.protectedWorld())ci.setReturnValue(18000L);
    }
    @Inject(method="getSkyDarken()I",at=@At("HEAD"),cancellable=true,require=1)
    private void relay$dark(CallbackInfoReturnable<Integer> ci){
        if(RelayDomain.protectedWorld())ci.setReturnValue(15);
    }
    @Inject(method={"getRainLevel(F)F","getThunderLevel(F)F"},at=@At("HEAD"),cancellable=true,require=2)
    private void relay$weather(CallbackInfoReturnable<Float> ci){
        if(RelayDomain.protectedWorld()||((net.minecraft.world.level.Level)(Object)this).isClientSide&&
                com.betterwhips.client.RelayClient.localRealm())ci.setReturnValue(0F);
    }
}

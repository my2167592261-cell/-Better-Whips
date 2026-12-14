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

@Mixin(ServerPlayer.class)
public abstract class RelayPhasePlayerMixin {
    @WrapMethod(method="doTick()V")
    private void relay$tick(Operation<Void> original){
        RelayDomain.scoped((ServerPlayer)(Object)this,()->original.call());
    }
}

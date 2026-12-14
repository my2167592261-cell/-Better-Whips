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

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class RelayPhasePacketsMixin {
    @WrapMethod(method="handleMovePlayer(Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket;)V")
    private void relay$handleMovePlayer(ServerboundMovePlayerPacket packet,Operation<Void> original){
        RelayDomain.scoped(((ServerGamePacketListenerImpl)(Object)this).player,()->original.call(packet));
    }
    @WrapMethod(method="handlePlayerAction(Lnet/minecraft/network/protocol/game/ServerboundPlayerActionPacket;)V")
    private void relay$handlePlayerAction(ServerboundPlayerActionPacket packet,Operation<Void> original){
        RelayDomain.scoped(((ServerGamePacketListenerImpl)(Object)this).player,()->original.call(packet));
    }
    @WrapMethod(method="handleUseItem(Lnet/minecraft/network/protocol/game/ServerboundUseItemPacket;)V")
    private void relay$handleUseItem(ServerboundUseItemPacket packet,Operation<Void> original){
        RelayDomain.scoped(((ServerGamePacketListenerImpl)(Object)this).player,()->original.call(packet));
    }
    @WrapMethod(method="handleUseItemOn(Lnet/minecraft/network/protocol/game/ServerboundUseItemOnPacket;)V")
    private void relay$handleUseItemOn(ServerboundUseItemOnPacket packet,Operation<Void> original){
        RelayDomain.scoped(((ServerGamePacketListenerImpl)(Object)this).player,()->original.call(packet));
    }
    @WrapMethod(method="handleInteract(Lnet/minecraft/network/protocol/game/ServerboundInteractPacket;)V")
    private void relay$handleInteract(ServerboundInteractPacket packet,Operation<Void> original){
        RelayDomain.scoped(((ServerGamePacketListenerImpl)(Object)this).player,()->original.call(packet));
    }
    @Inject(method="send(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;)V",at=@At("HEAD"),cancellable=true,require=1)
    private void relay$ambient(net.minecraft.network.protocol.Packet<?> packet,net.minecraft.network.PacketSendListener callback,CallbackInfo ci){
        if(RelayDomain.mute(((ServerGamePacketListenerImpl)(Object)this).player,packet))ci.cancel();
    }
}

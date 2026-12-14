package com.betterwhips.network;

import com.betterwhips.castlevania.CastlevaniaWhipCombat;
import com.betterwhips.client.CastlevaniaWhipClient;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;

public final class CastlevaniaWhipNetwork {
    private CastlevaniaWhipNetwork() {}

    public static void register() {
        var registrar=ForgePacketBridge.registrar();
        registrar.playToServer(Request.TYPE,Request.CODEC,(m,c)->{
            if(c.player() instanceof ServerPlayer player) CastlevaniaWhipCombat.start(player,m.offhand?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND);
        });
        registrar.playToClient(Started.TYPE,Started.CODEC,() -> (m,c)->CastlevaniaWhipClient.accept(m));
        registrar.playToClient(NpcStarted.TYPE,NpcStarted.CODEC,() -> (m,c)->CastlevaniaWhipClient.acceptNpc(m));
        registrar.playToServer(FreeInput.TYPE,FreeInput.CODEC,(m,c)->{
            if(c.player() instanceof ServerPlayer player)CastlevaniaWhipCombat.freeInput(player,m);
        });
        registrar.playToClient(FreeState.TYPE,FreeState.CODEC,() -> (m,c)->CastlevaniaWhipClient.acceptFree(m));
    }

    public record FreeInput(boolean offhand,boolean active,double ax,double ay,double az,double fx,double fy,double fz) implements ForgePacketBridge.CustomPacketPayload {
        public static final Type<FreeInput> TYPE=new Type<>(new ResourceLocation("better_whips","castlevania_free_input"),FreeInput.class);
        public static final ForgePacketBridge.StreamCodec<FriendlyByteBuf,FreeInput> CODEC=ForgePacketBridge.StreamCodec.of((b,m)->{b.writeBoolean(m.offhand);b.writeBoolean(m.active);b.writeDouble(m.ax);b.writeDouble(m.ay);b.writeDouble(m.az);b.writeDouble(m.fx);b.writeDouble(m.fy);b.writeDouble(m.fz);},b->new FreeInput(b.readBoolean(),b.readBoolean(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble()));
        public Type<? extends ForgePacketBridge.CustomPacketPayload> type(){return TYPE;}
    }

    public record FreeState(int entityId,FreeInput input) implements ForgePacketBridge.CustomPacketPayload {
        public static final Type<FreeState> TYPE=new Type<>(new ResourceLocation("better_whips","castlevania_free_state"),FreeState.class);
        public static final ForgePacketBridge.StreamCodec<FriendlyByteBuf,FreeState> CODEC=ForgePacketBridge.StreamCodec.of((b,m)->{b.writeVarInt(m.entityId);FreeInput.CODEC.encode(b,m.input);},b->new FreeState(b.readVarInt(),FreeInput.CODEC.decode(b)));
        public Type<? extends ForgePacketBridge.CustomPacketPayload> type(){return TYPE;}
    }

    public record Request(boolean offhand) implements ForgePacketBridge.CustomPacketPayload {
        public static final Type<Request> TYPE=new Type<>(new ResourceLocation("better_whips","castlevania_request"),Request.class);
        public static final ForgePacketBridge.StreamCodec<FriendlyByteBuf,Request> CODEC=ForgePacketBridge.StreamCodec.of((b,m)->b.writeBoolean(m.offhand),b->new Request(b.readBoolean()));
        public Type<? extends ForgePacketBridge.CustomPacketPayload> type(){return TYPE;}
    }

    public record NpcStarted(int entityId,long tick,double x,double y,double z) implements ForgePacketBridge.CustomPacketPayload {
        public static final Type<NpcStarted> TYPE=new Type<>(new ResourceLocation("better_whips","castlevania_npc_started"),NpcStarted.class);
        public static final ForgePacketBridge.StreamCodec<FriendlyByteBuf,NpcStarted> CODEC=ForgePacketBridge.StreamCodec.of((b,m)->{b.writeVarInt(m.entityId);b.writeLong(m.tick);b.writeDouble(m.x);b.writeDouble(m.y);b.writeDouble(m.z);},b->new NpcStarted(b.readVarInt(),b.readLong(),b.readDouble(),b.readDouble(),b.readDouble()));
        public Type<? extends ForgePacketBridge.CustomPacketPayload> type(){return TYPE;}
    }

    public record Started(int entityId,int kind,boolean offhand,long tick,double x,double y,double z) implements ForgePacketBridge.CustomPacketPayload {
        public static final Type<Started> TYPE=new Type<>(new ResourceLocation("better_whips","castlevania_started"),Started.class);
        public static final ForgePacketBridge.StreamCodec<FriendlyByteBuf,Started> CODEC=ForgePacketBridge.StreamCodec.of((b,m)->{b.writeVarInt(m.entityId);b.writeVarInt(m.kind);b.writeBoolean(m.offhand);b.writeLong(m.tick);b.writeDouble(m.x);b.writeDouble(m.y);b.writeDouble(m.z);},b->new Started(b.readVarInt(),b.readVarInt(),b.readBoolean(),b.readLong(),b.readDouble(),b.readDouble(),b.readDouble()));
        public Type<? extends ForgePacketBridge.CustomPacketPayload> type(){return TYPE;}
    }
}

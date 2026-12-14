package com.betterwhips.network;
import com.betterwhips.BetterWhipsMod;
import com.betterwhips.item.DestructionWhipMining;
import com.betterwhips.client.DestructionMiningClient;
import com.betterwhips.network.ForgePacketBridge.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
public final class DestructionMiningNetwork {
    private DestructionMiningNetwork(){}
    public static void register(){var r=ForgePacketBridge.registrar();r.playToServer(Input.TYPE,Input.CODEC,(m,c)->{if(c.player() instanceof ServerPlayer p)DestructionWhipMining.input(p,m.held,m.start);});r.playToClient(State.TYPE,State.CODEC,() -> (m,c)->DestructionMiningClient.receive(m));}
    public static void input(boolean held,boolean start){ForgePacketBridge.sendToServer(new Input(held,start));}
    public static void broadcast(ServerLevel level,ServerPlayer p,boolean active,Vec3 tip,Vec3 dir,BlockPos target){State s=new State(p.getId(),active,tip.x,tip.y,tip.z,dir.x,dir.y,dir.z,target);for(ServerPlayer viewer:level.players())if(viewer==p||viewer.distanceToSqr(p)<=128*128)ForgePacketBridge.sendToPlayer(viewer,s);}
    public record Input(boolean held,boolean start) implements CustomPacketPayload{
        static final Type<Input> TYPE=new Type<>(new ResourceLocation(BetterWhipsMod.MOD_ID,"destruction_mining_input"),Input.class);
        static final StreamCodec<FriendlyByteBuf,Input> CODEC=StreamCodec.of((b,m)->{b.writeBoolean(m.held);b.writeBoolean(m.start);},b->new Input(b.readBoolean(),b.readBoolean()));
        public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    public record State(int owner,boolean active,double x,double y,double z,double dx,double dy,double dz,BlockPos target) implements CustomPacketPayload{
        static final Type<State> TYPE=new Type<>(new ResourceLocation(BetterWhipsMod.MOD_ID,"destruction_mining_state"),State.class);
        static final StreamCodec<FriendlyByteBuf,State> CODEC=StreamCodec.of((b,m)->{b.writeVarInt(m.owner);b.writeBoolean(m.active);b.writeDouble(m.x);b.writeDouble(m.y);b.writeDouble(m.z);b.writeDouble(m.dx);b.writeDouble(m.dy);b.writeDouble(m.dz);b.writeBlockPos(m.target);},b->new State(b.readVarInt(),b.readBoolean(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble(),b.readBlockPos()));
        public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
}

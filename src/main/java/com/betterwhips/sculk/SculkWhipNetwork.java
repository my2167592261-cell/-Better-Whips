package com.betterwhips.sculk;
import com.betterwhips.network.ForgePacketBridge;
import com.betterwhips.network.ForgePacketBridge.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.InteractionHand;

public final class SculkWhipNetwork {
    private SculkWhipNetwork() {}
    public static void register() {
        var r=ForgePacketBridge.registrar();
        r.playToServer(Swing.TYPE,Swing.CODEC,(msg,ctx)->{if(ctx.player() instanceof ServerPlayer p)SculkWhipCombat.attack(p,msg.hand(),msg.seed());});
        r.playToServer(Socket.TYPE,Socket.CODEC,(msg,ctx)->{if(ctx.player() instanceof ServerPlayer p)SculkWhipCombat.socket(p,msg.hand(),msg.offset(),msg.axis());});
        r.playToClient(Snapshot.TYPE,Snapshot.CODEC,() -> com.betterwhips.client.SculkWhipClient::receive);
    }
    public record Swing(InteractionHand hand,long seed) implements CustomPacketPayload {
        static final Type<Swing> TYPE=new Type<>(new ResourceLocation("better_whips","sculk_swing"),Swing.class);
        static final StreamCodec<FriendlyByteBuf,Swing> CODEC=StreamCodec.of((b,m)->{b.writeEnum(m.hand);b.writeLong(m.seed);},b->new Swing(b.readEnum(InteractionHand.class),b.readLong()));
        public Type<Swing> type(){return TYPE;}
    }
    public record Socket(InteractionHand hand,Vec3 offset,Vec3 axis) implements CustomPacketPayload {
        static final Type<Socket> TYPE=new Type<>(new ResourceLocation("better_whips","sculk_socket"),Socket.class);
        static final StreamCodec<FriendlyByteBuf,Socket> CODEC=StreamCodec.of((b,m)->{
            b.writeEnum(m.hand);b.writeFloat((float)m.offset.x);b.writeFloat((float)m.offset.y);b.writeFloat((float)m.offset.z);b.writeFloat((float)m.axis.x);b.writeFloat((float)m.axis.y);b.writeFloat((float)m.axis.z);
        },b->new Socket(b.readEnum(InteractionHand.class),new Vec3(b.readFloat(),b.readFloat(),b.readFloat()),new Vec3(b.readFloat(),b.readFloat(),b.readFloat())));
        public Type<Socket> type(){return TYPE;}
    }
    public record Snapshot(int entityId,InteractionHand hand,long tick,long pulse,long attack,long seed,float length,float open,int sign,float windup,boolean thrust,boolean thrustBlocked,Vec3 aim,Vec3[] points) implements CustomPacketPayload {
        static final Type<Snapshot> TYPE=new Type<>(new ResourceLocation("better_whips","sculk_state"),Snapshot.class);
        static final StreamCodec<FriendlyByteBuf,Snapshot> CODEC=StreamCodec.of((b,m)->{
            b.writeVarInt(m.entityId);b.writeEnum(m.hand);b.writeLong(m.tick);b.writeLong(m.pulse);b.writeLong(m.attack);b.writeLong(m.seed);b.writeFloat(m.length);b.writeFloat(m.open);b.writeByte(m.sign);b.writeFloat(m.windup);b.writeBoolean(m.thrust);b.writeBoolean(m.thrustBlocked);b.writeFloat((float)m.aim.x);b.writeFloat((float)m.aim.y);b.writeFloat((float)m.aim.z);
            Vec3 root=m.points[0];b.writeDouble(root.x);b.writeDouble(root.y);b.writeDouble(root.z);
            for(int i=1;i<SculkWhipSolver.POINTS;i++){Vec3 p=m.points[i].subtract(root);b.writeFloat((float)p.x);b.writeFloat((float)p.y);b.writeFloat((float)p.z);}
        },b->{int id=b.readVarInt();InteractionHand hand=b.readEnum(InteractionHand.class);long tick=b.readLong(),pulse=b.readLong(),attack=b.readLong(),seed=b.readLong();float l=b.readFloat(),open=b.readFloat();int sign=b.readByte();float windup=b.readFloat();boolean thrust=b.readBoolean(),thrustBlocked=b.readBoolean();Vec3 aim=new Vec3(b.readFloat(),b.readFloat(),b.readFloat());Vec3[] p=new Vec3[SculkWhipSolver.POINTS];p[0]=new Vec3(b.readDouble(),b.readDouble(),b.readDouble());for(int i=1;i<p.length;i++)p[i]=p[0].add(b.readFloat(),b.readFloat(),b.readFloat());return new Snapshot(id,hand,tick,pulse,attack,seed,l,open,sign,windup,thrust,thrustBlocked,aim,p);});
        public Type<Snapshot> type(){return TYPE;}
    }
}

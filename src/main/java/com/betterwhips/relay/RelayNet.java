package com.betterwhips.relay;

import com.betterwhips.network.ForgePacketBridge;
import com.betterwhips.network.ForgePacketBridge.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.FriendlyByteBuf;
import com.betterwhips.client.RelayClient;
import java.util.Map;
import java.util.LinkedHashMap;

public final class RelayNet {
    public static final int SWING=0,Q=1,W=2,R=3,BACK=4,HIT=5,SLAM=6,BARRIER=7,HEAL=8,BREAK=9,
        MARK=10,ENTER=11,EXIT=12,PARRY=13,DOWN=14,STOP=15,FOCUS=16,PARK=17,ALERT=18,AUX=19,DARKNESS=20,ECHO=21,CLEAR_ECHO=22;
    static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name, Class<T> cl){
        return new CustomPacketPayload.Type<>(new ResourceLocation("better_whips","relay_"+name),cl);
    }
    public record Stolen(net.minecraft.network.chat.Component target, boolean active, int remaining, double magic,
                         Map<ResourceLocation,Double> gains) implements CustomPacketPayload {
        public Stolen { gains=Map.copyOf(gains); }
        void write(FriendlyByteBuf b){
            b.writeComponent(target);b.writeBoolean(active);b.writeVarInt(remaining);b.writeDouble(magic);
            b.writeVarInt(gains.size());
            gains.forEach((id,value)->{b.writeResourceLocation(id);b.writeDouble(value);});
        }
        static Stolen read(FriendlyByteBuf b){
            var target=b.readComponent();
            boolean active=b.readBoolean();
            int ticks=b.readVarInt();
            double magic=b.readDouble();
            int count=b.readVarInt();
            if(count<0||count>16384)throw new IllegalArgumentException("Invalid attribute count");
            Map<ResourceLocation,Double> values=new LinkedHashMap<>();
            for(int i=0;i<count;i++){
                var id=b.readResourceLocation();
                double v=b.readDouble();
                if(v>0&&Double.isFinite(v))values.put(id,v);
            }
            return new Stolen(target,active,ticks,magic,values);
        }
        static final Type<Stolen> TYPE=RelayNet.type("tribute",Stolen.class);
        public Type<Stolen> type(){return TYPE;}
    }
    public record Input(int action) implements CustomPacketPayload {
        public static final Type<Input> TYPE=RelayNet.type("input",Input.class);
        public Type<Input> type(){return TYPE;}
    }
    public record Frame(int action,int owner,int target,long start,Vec3 at,Vec3 dir,int duration,float value) implements CustomPacketPayload {
        public static final Type<Frame> TYPE=RelayNet.type("frame",Frame.class);
        public Type<Frame> type(){return TYPE;}
        void write(FriendlyByteBuf b) {
            b.writeByte(action);b.writeVarInt(owner);b.writeVarInt(target);b.writeLong(start);
            b.writeDouble(at.x);b.writeDouble(at.y);b.writeDouble(at.z);
            b.writeFloat((float)dir.x);b.writeFloat((float)dir.y);b.writeFloat((float)dir.z);
            b.writeVarInt(duration);b.writeFloat(value);
        }
        Frame(FriendlyByteBuf b){this(b.readUnsignedByte(),b.readVarInt(),b.readVarInt(),b.readLong(),
            new Vec3(b.readDouble(),b.readDouble(),b.readDouble()),new Vec3(b.readFloat(),b.readFloat(),b.readFloat()),b.readVarInt(),b.readFloat());}
    }
    public record Meter(long now,float store,float shield,float cap,int swing,int q,int w,int r,int recast,int remain,RelayPower power) implements CustomPacketPayload {
        static final Type<Meter> TYPE=RelayNet.type("meter",Meter.class);
        public Type<Meter> type(){return TYPE;}
        void write(FriendlyByteBuf b){
            b.writeLong(now);b.writeFloat(store);b.writeFloat(shield);b.writeFloat(cap);b.writeVarInt(swing);b.writeVarInt(q);
            b.writeVarInt(w);b.writeVarInt(r);b.writeVarInt(recast);b.writeVarInt(remain);power.write(b);
        }
        Meter(FriendlyByteBuf b){this(b.readLong(),b.readFloat(),b.readFloat(),b.readFloat(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),RelayPower.read(b));}
    }
    public static void register(){
        var reg=ForgePacketBridge.registrar();
        reg.playToServer(Input.TYPE,StreamCodec.of((b,x)->b.writeByte(x.action),b->new Input(b.readUnsignedByte())),(x,c)->{
            if(c.player() instanceof ServerPlayer p) RelayDomain.scoped(p,()->RelayCombat.use(p,x.action));
        });
        reg.playToClient(Stolen.TYPE,StreamCodec.of((b,x)->x.write(b),Stolen::read),()->(x,c)->RelayClient.target(x));
        reg.playToClient(Frame.TYPE,StreamCodec.of((b,x)->x.write(b),Frame::new),()->(x,c)->RelayClient.receive(x));
        reg.playToClient(Meter.TYPE,StreamCodec.of((b,x)->x.write(b),Meter::new),()->(x,c)->RelayClient.meter(x));
    }
    public static void input(int action){ForgePacketBridge.sendToServer(new Input(action));}
    static void send(ServerLevel l,Frame f){
        var source=l.getEntity(f.owner());
        boolean transition=f.action()==ENTER||f.action()==EXIT||f.action()==DOWN;
        for(var p:l.players()){
            boolean participant=p.getId()==f.owner||p.getId()==f.target;
            if(transition?!participant:source==null||RelayDomain.separated(p,source))continue;
            if(participant||p.distanceToSqr(f.at)<128*128)ForgePacketBridge.sendToPlayer(p,f);
        }
    }
}

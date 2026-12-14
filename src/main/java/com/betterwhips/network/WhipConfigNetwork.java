package com.betterwhips.network;

import com.betterwhips.config.*;
import com.betterwhips.network.ForgePacketBridge.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

public final class WhipConfigNetwork {
    private WhipConfigNetwork() {}
    private static ResourceLocation id(String path) { return new ResourceLocation("better_whips",path); }
    private static void write(FriendlyByteBuf b,WhipConfigSnapshot s) {
        b.writeBoolean(s.allowEditing); b.writeBoolean(s.enchantable); b.writeBoolean(s.offhand); b.writeBoolean(s.mixedUse); b.writeBoolean(s.slow); b.writeBoolean(s.witherBreakBlocks);
        for(double v:s.values()) b.writeDouble(v);
    }
    private static WhipConfigSnapshot read(FriendlyByteBuf b) {
        boolean a=b.readBoolean(),e=b.readBoolean(),o=b.readBoolean(),m=b.readBoolean(),s=b.readBoolean(),w=b.readBoolean();
        double[] values=new double[WhipDamageConfig.allEntries().size()];
        for(int i=0;i<values.length;i++) values[i]=b.readDouble();
        return new WhipConfigSnapshot(a,e,o,m,s,w,values);
    }
    public static void register() {
        var r=ForgePacketBridge.registrar();
        r.playToServer(Query.TYPE,Query.CODEC,(p,c)->{if(c.player() instanceof ServerPlayer player) WhipWorldConfig.send(player,0);});
        r.playToServer(Edit.TYPE,Edit.CODEC,(p,c)->{if(c.player() instanceof ServerPlayer player) WhipWorldConfig.update(player,p.revision,p.values);});
        r.playToClient(State.TYPE,State.CODEC,() -> (p,c)-> com.betterwhips.client.WhipConfigClient.receive(p));
    }
    public static void query(){ForgePacketBridge.sendToServer(new Query());}
    public static void edit(long revision,WhipConfigSnapshot values){ForgePacketBridge.sendToServer(new Edit(revision,values));}
    public static void send(ServerPlayer player,WhipConfigSnapshot values,long revision,boolean editable,int result){ForgePacketBridge.sendToPlayer(player,new State(revision,editable,result,values));}
    public record Query() implements CustomPacketPayload {
        static final Type<Query> TYPE=new Type<>(id("config_query"),Query.class);
        static final StreamCodec<FriendlyByteBuf,Query> CODEC=StreamCodec.of((b,p)->{},b->new Query());
        public Type<Query> type(){return TYPE;}
    }
    public record Edit(long revision,WhipConfigSnapshot values) implements CustomPacketPayload {
        static final Type<Edit> TYPE=new Type<>(id("config_edit"),Edit.class);
        static final StreamCodec<FriendlyByteBuf,Edit> CODEC=StreamCodec.of((b,p)->{b.writeLong(p.revision);write(b,p.values);},b->new Edit(b.readLong(),read(b)));
        public Type<Edit> type(){return TYPE;}
    }
    public record State(long revision,boolean editable,int result,WhipConfigSnapshot values) implements CustomPacketPayload {
        static final Type<State> TYPE=new Type<>(id("config_state"),State.class);
        static final StreamCodec<FriendlyByteBuf,State> CODEC=StreamCodec.of((b,p)->{b.writeLong(p.revision);b.writeBoolean(p.editable);b.writeByte(p.result);write(b,p.values);},b->new State(b.readLong(),b.readBoolean(),b.readUnsignedByte(),read(b)));
        public Type<State> type(){return TYPE;}
    }
}

package com.betterwhips.network;

import com.betterwhips.client.SeaRippleWhipClientState;
import com.betterwhips.client.SeaRippleWhipEffects;
import com.betterwhips.item.SeaRippleWhipCombat;
import com.betterwhips.physics.SeaRippleWhipMotion;
import com.betterwhips.physics.SeaRippleWhipMotion.Stroke;
import net.minecraft.network.FriendlyByteBuf;
import com.betterwhips.network.ForgePacketBridge.StreamCodec;
import com.betterwhips.network.ForgePacketBridge.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import com.betterwhips.network.ForgePacketBridge;

import java.util.UUID;

public final class SeaRippleWhipNetwork {
    public static final int ATTACK=0, BLADE=1;
    private SeaRippleWhipNetwork() {}
    private static ResourceLocation id(String path) { return new ResourceLocation("better_whips",path); }
    public static void register() {
        var registrar=ForgePacketBridge.registrar();
        registrar.playToServer(Request.TYPE,Request.CODEC,(payload,context)->context.enqueueWork(()->{
            if(context.player() instanceof ServerPlayer player) SeaRippleWhipCombat.request(player,payload.action(),payload.sequence());
        }));
        registrar.playToClient(Snapshot.TYPE,Snapshot.CODEC,() -> (payload,context)->context.enqueueWork(()->SeaRippleWhipClientState.receive(payload)));
        registrar.playToClient(Impact.TYPE,Impact.CODEC,() -> (payload,context)->context.enqueueWork(()->SeaRippleWhipEffects.receive(payload)));
    }
    public static void request(int action,long sequence) { ForgePacketBridge.sendToServer(new Request(action,sequence)); }
    public static void nearby(ServerLevel level,Vec3 position,CustomPacketPayload packet) {
        for(ServerPlayer player:level.players()) if(player.distanceToSqr(position)<=9216)ForgePacketBridge.sendToPlayer(player,packet);
    }
    private static void vec(FriendlyByteBuf b,Vec3 p) { b.writeDouble(p.x);b.writeDouble(p.y);b.writeDouble(p.z); }
    private static Vec3 vec(FriendlyByteBuf b) {
        Vec3 p=new Vec3(b.readDouble(),b.readDouble(),b.readDouble());
        if(!SeaRippleWhipMotion.finite(p))throw new IllegalArgumentException("Non-finite sea VFX vector");return p;
    }
    private static void stroke(FriendlyByteBuf b,Stroke s) {
        b.writeByte(s.kind());b.writeLong(s.startTick());b.writeVarInt(s.duration());vec(b,s.origin());vec(b,s.aim());
        b.writeByte(s.handSign());b.writeBoolean(s.empowered());
    }
    private static Stroke stroke(FriendlyByteBuf b) {
        return new Stroke(b.readUnsignedByte(),b.readLong(),b.readVarInt(),vec(b),vec(b),b.readByte(),b.readBoolean());
    }
    public record Request(int action,long sequence) implements CustomPacketPayload {
        public static final Type<Request> TYPE=new Type<>(id("sea_blade_action"), Request.class);
        public Request { if(action<ATTACK || action>BLADE || sequence<=0)throw new IllegalArgumentException("Invalid sea action"); }
        public static final StreamCodec<FriendlyByteBuf,Request> CODEC=StreamCodec.of((b,p)->{b.writeByte(p.action);b.writeLong(p.sequence);},b->new Request(b.readUnsignedByte(),b.readLong()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Snapshot(int entityId,UUID uuid,ResourceLocation dimension,long serverTick,Stroke stroke,
            long nextAttack,long bladeReady,long empoweredUntil,long resolvedRequest,boolean accepted) implements CustomPacketPayload {
        public static final Type<Snapshot> TYPE=new Type<>(id("sea_blade_state"), Snapshot.class);
        public Snapshot {
            if(uuid==null || dimension==null || stroke==null)throw new IllegalArgumentException("Invalid sea state");
        }
        public static final StreamCodec<FriendlyByteBuf,Snapshot> CODEC=StreamCodec.of((b,p)->{
            b.writeVarInt(p.entityId);b.writeUUID(p.uuid);b.writeResourceLocation(p.dimension);b.writeLong(p.serverTick);
            SeaRippleWhipNetwork.stroke(b,p.stroke);b.writeLong(p.nextAttack);b.writeLong(p.bladeReady);b.writeLong(p.empoweredUntil);b.writeLong(p.resolvedRequest);b.writeBoolean(p.accepted);
        },b->new Snapshot(b.readVarInt(),b.readUUID(),b.readResourceLocation(),b.readLong(),SeaRippleWhipNetwork.stroke(b),b.readLong(),b.readLong(),b.readLong(),b.readLong(),b.readBoolean()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Impact(ResourceLocation dimension,Vec3 position,Vec3 direction,
            int entityId,UUID uuid,boolean empowered,float size,long seed) implements CustomPacketPayload {
        public static final Type<Impact> TYPE=new Type<>(id("sea_blade_impact"), Impact.class);
        public Impact {
            if(dimension==null || !SeaRippleWhipMotion.finite(position) || !SeaRippleWhipMotion.finite(direction)
                || uuid==null || !Float.isFinite(size) || size<0 || size>16)
                throw new IllegalArgumentException("Invalid sea impact");
        }
        public static final StreamCodec<FriendlyByteBuf,Impact> CODEC=StreamCodec.of((b,p)->{
            b.writeResourceLocation(p.dimension);vec(b,p.position);vec(b,p.direction);b.writeVarInt(p.entityId);
            b.writeUUID(p.uuid);b.writeBoolean(p.empowered);b.writeFloat(p.size);b.writeLong(p.seed);
        },b->new Impact(b.readResourceLocation(),vec(b),vec(b),b.readVarInt(),b.readUUID(),b.readBoolean(),b.readFloat(),b.readLong()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}

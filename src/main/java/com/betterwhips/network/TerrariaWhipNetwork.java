package com.betterwhips.network;

import com.betterwhips.BetterWhipsMod;
import com.betterwhips.client.TerrariaWhipClient;
import com.betterwhips.client.PossessionWhipHitEffects;
import com.betterwhips.terraria.TerrariaWhipCombat;
import com.betterwhips.terraria.TerrariaWhipMotion;
import com.betterwhips.terraria.DarkHarvestReapMotion;
import net.minecraft.network.FriendlyByteBuf;
import com.betterwhips.client.PossessionMarkVisuals;
import com.betterwhips.client.PossessionOmenVisuals;
import com.betterwhips.client.DarkHarvestParticles;
import net.minecraft.world.entity.LivingEntity;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

public final class TerrariaWhipNetwork {
    private TerrariaWhipNetwork(){}
    public static void register(){
        ForgePacketBridge.PayloadRegistrar registrar=ForgePacketBridge.registrar();
        registrar.playToServer(AttackRequest.TYPE,AttackRequest.CODEC,(message,ctx)->{
            if(ctx.player() instanceof ServerPlayer player)
                TerrariaWhipCombat.tryStart(player,message.offhand()?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND,message.seed());
        });
        registrar.playToClient(AttackStarted.TYPE,AttackStarted.CODEC,(message,ctx)->TerrariaWhipClient.accept(message));
        registrar.playToClient(PossessionHit.TYPE,PossessionHit.CODEC,(message,ctx)->
                PossessionWhipHitEffects.spawn(new Vec3(message.x(),message.y(),message.z()),
                        new Vec3(message.dx(),message.dy(),message.dz())));
        registrar.playToClient(PossessionMarkState.TYPE,PossessionMarkState.CODEC,(message,ctx)->
                PossessionMarkVisuals.accept(message.owner(), message.entityId(), message.ticks(), message.omen(), message.darkEnergy()));
        registrar.playToClient(SummonMarkTrigger.TYPE,SummonMarkTrigger.CODEC,(message,ctx)->
                PossessionMarkVisuals.trigger(message.entityId(), message.immunityTicks()));
        registrar.playToClient(OmenPhantomSpawn.TYPE,OmenPhantomSpawn.CODEC,(message,ctx)->
                PossessionOmenVisuals.spawnPhantom(message.id(), message.targetId(),
                        new Vec3(message.x(),message.y(),message.z())));
        registrar.playToClient(OmenBoltSpawn.TYPE,OmenBoltSpawn.CODEC,(message,ctx)->
                PossessionOmenVisuals.spawnBolt(message.id(), message.targetId(),
                        new Vec3(message.x(),message.y(),message.z()),
                        new Vec3(message.dx(),message.dy(),message.dz())));
        registrar.playToClient(OmenBoltImpact.TYPE,OmenBoltImpact.CODEC,(message,ctx)->
                PossessionOmenVisuals.impact(message.id(),new Vec3(message.x(),message.y(),message.z())));
        registrar.playToClient(DarkHarvestReap.TYPE,DarkHarvestReap.CODEC,(message,ctx)->
                DarkHarvestParticles.reap(message.id(),message.targetId(),new Vec3(message.x(),message.y(),message.z()),
                        new Vec3(message.tx(),message.ty(),message.tz()),message.seed()));
    }
    public static void request(InteractionHand hand,long seed){
        ForgePacketBridge.sendToServer(new AttackRequest(hand==InteractionHand.OFF_HAND,seed));
    }
    public static void broadcast(ServerLevel level,ServerPlayer attacker,TerrariaWhipMotion.Kind kind,
                                 InteractionHand hand,long seed,long started,Vec3 aim,int durationTicks){
        AttackStarted message=new AttackStarted(attacker.getId(),kind.networkId(),hand==InteractionHand.OFF_HAND,
                seed,started,aim.x,aim.y,aim.z,durationTicks);
        for(ServerPlayer player:level.players()){
            if(player==attacker||player.distanceToSqr(attacker)<128*128)
                ForgePacketBridge.sendToPlayer(player,message);
        }
    }
    /** Only successful server hits produce a visual strike. */
    public static void broadcastPossessionHit(ServerLevel level,Vec3 point,Vec3 direction){
        PossessionHit packet=new PossessionHit(point.x,point.y,point.z,direction.x,direction.y,direction.z);
        for(ServerPlayer viewer:level.players()){
            if(viewer.distanceToSqr(point)<80.0D*80.0D)
                ForgePacketBridge.sendToPlayer(viewer,packet);
        }
    }
    /** Mark is bound to a victim entity and a summoner. Zero ticks removes it immediately. */
    public static void broadcastSummonMark(ServerLevel level, UUID owner, LivingEntity victim, int ticks, boolean omen){
        broadcastSummonMark(level,owner,victim,ticks,omen,false);
    }
    public static void broadcastSummonMark(ServerLevel level, UUID owner, LivingEntity victim, int ticks,
                                           boolean omen,boolean darkEnergy){
        PossessionMarkState message=new PossessionMarkState(owner,victim.getId(),Math.max(0,ticks),omen,darkEnergy);
        for(ServerPlayer viewer:level.players()){
            if(viewer.distanceToSqr(victim)<80.0D*80.0D)
                ForgePacketBridge.sendToPlayer(viewer,message);
        }
    }
    public static void broadcastDarkHarvestReap(ServerLevel level,int id,int targetId,Vec3 from,Vec3 to,long seed){
        DarkHarvestReap message=new DarkHarvestReap(id,targetId,from.x,from.y,from.z,to.x,to.y,to.z,seed);
        for(ServerPlayer viewer:level.players())
            if(viewer.distanceToSqr(from)<96.0D*96.0D||viewer.distanceToSqr(to)<96.0D*96.0D)
                ForgePacketBridge.sendToPlayer(viewer,message);
    }
    public static void broadcastDarkHarvestHit(ServerLevel level,Vec3 point,Vec3 direction){
        // An independent six-glyph burst; never reuses or stops a tracking head.
        broadcastDarkHarvestReap(level,0,DarkHarvestReapMotion.WHIP_HIT_EVENT,
                point,point.add(direction),level.random.nextLong());
    }
    /** A pet activated the mark: speed boost lasts for the victim's remaining i-frames. */
    public static void broadcastSummonMarkTrigger(ServerLevel level, LivingEntity victim, int immunityTicks) {
        if (immunityTicks <= 0) return;
        SummonMarkTrigger packet = new SummonMarkTrigger(victim.getId(), immunityTicks);
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(victim) < 80.0D * 80.0D)
                ForgePacketBridge.sendToPlayer(viewer, packet);
        }
    }

    /** Authoritative omen visual events. Only the server drives the actual damage. */
    public static void broadcastOmenPhantom(ServerLevel level,int id,int targetId,Vec3 position){
        OmenPhantomSpawn msg=new OmenPhantomSpawn(id,targetId,position.x,position.y,position.z);
        for(ServerPlayer viewer:level.players())if(viewer.distanceToSqr(position)<96.0D*96.0D)
            ForgePacketBridge.sendToPlayer(viewer,msg);
    }
    public static void broadcastOmenBolt(ServerLevel level,int id,int targetId,Vec3 position,Vec3 direction){
        // The launch angle is server-authoritative: a moving victim must not
        // cause the client to choose a different initial arc on receipt.
        OmenBoltSpawn msg=new OmenBoltSpawn(id,targetId,position.x,position.y,position.z,
                direction.x,direction.y,direction.z);
        for(ServerPlayer viewer:level.players())if(viewer.distanceToSqr(position)<96.0D*96.0D)
            ForgePacketBridge.sendToPlayer(viewer,msg);
    }
    public static void broadcastOmenBoltImpact(ServerLevel level,int id,Vec3 position){
        OmenBoltImpact msg=new OmenBoltImpact(id,position.x,position.y,position.z);
        for(ServerPlayer viewer:level.players())if(viewer.distanceToSqr(position)<96.0D*96.0D)
            ForgePacketBridge.sendToPlayer(viewer,msg);
    }

    public record OmenPhantomSpawn(int id,int targetId,double x,double y,double z)
            implements ForgePacketBridge.CustomPacketPayload {
        public static final Type<OmenPhantomSpawn> TYPE=new Type<>(new ResourceLocation(BetterWhipsMod.MOD_ID,"omen_phantom_spawn"),OmenPhantomSpawn.class);
        public static final ForgePacketBridge.StreamCodec<FriendlyByteBuf,OmenPhantomSpawn> CODEC=ForgePacketBridge.StreamCodec.of(
                (b,m)->{b.writeVarInt(m.id);b.writeVarInt(m.targetId);b.writeDouble(m.x);b.writeDouble(m.y);b.writeDouble(m.z);},
                b->new OmenPhantomSpawn(b.readVarInt(),b.readVarInt(),b.readDouble(),b.readDouble(),b.readDouble()));
        @Override public Type<? extends ForgePacketBridge.CustomPacketPayload> type(){return TYPE;}
    }
    public record OmenBoltSpawn(int id,int targetId,double x,double y,double z,double dx,double dy,double dz)
            implements ForgePacketBridge.CustomPacketPayload {
        public static final Type<OmenBoltSpawn> TYPE=new Type<>(new ResourceLocation(BetterWhipsMod.MOD_ID,"omen_bolt_spawn"),OmenBoltSpawn.class);
        public static final ForgePacketBridge.StreamCodec<FriendlyByteBuf,OmenBoltSpawn> CODEC=ForgePacketBridge.StreamCodec.of(
                (b,m)->{b.writeVarInt(m.id);b.writeVarInt(m.targetId);
                    b.writeDouble(m.x);b.writeDouble(m.y);b.writeDouble(m.z);
                    b.writeDouble(m.dx);b.writeDouble(m.dy);b.writeDouble(m.dz);},
                b->new OmenBoltSpawn(b.readVarInt(),b.readVarInt(),b.readDouble(),b.readDouble(),b.readDouble(),
                        b.readDouble(),b.readDouble(),b.readDouble()));
        @Override public Type<? extends ForgePacketBridge.CustomPacketPayload> type(){return TYPE;}
    }
    public record OmenBoltImpact(int id,double x,double y,double z)
            implements ForgePacketBridge.CustomPacketPayload {
        public static final Type<OmenBoltImpact> TYPE=new Type<>(new ResourceLocation(BetterWhipsMod.MOD_ID,"omen_bolt_impact"),OmenBoltImpact.class);
        public static final ForgePacketBridge.StreamCodec<FriendlyByteBuf,OmenBoltImpact> CODEC=ForgePacketBridge.StreamCodec.of(
                (b,m)->{b.writeVarInt(m.id);b.writeDouble(m.x);b.writeDouble(m.y);b.writeDouble(m.z);},
                b->new OmenBoltImpact(b.readVarInt(),b.readDouble(),b.readDouble(),b.readDouble()));
        @Override public Type<? extends ForgePacketBridge.CustomPacketPayload> type(){return TYPE;}
    }

    public record SummonMarkTrigger(int entityId, int immunityTicks)
            implements ForgePacketBridge.CustomPacketPayload {
        public static final Type<SummonMarkTrigger> TYPE = new Type<>(new ResourceLocation(
                BetterWhipsMod.MOD_ID, "summon_mark_trigger"), SummonMarkTrigger.class);
        public static final ForgePacketBridge.StreamCodec<FriendlyByteBuf, SummonMarkTrigger> CODEC =
                ForgePacketBridge.StreamCodec.of(
                        (buffer, message) -> {
                            buffer.writeVarInt(message.entityId());
                            buffer.writeVarInt(message.immunityTicks());
                        },
                        buffer -> new SummonMarkTrigger(buffer.readVarInt(), buffer.readVarInt()));
        @Override public Type<? extends ForgePacketBridge.CustomPacketPayload> type() { return TYPE; }
    }

    public record DarkHarvestReap(int id,int targetId,double x,double y,double z,double tx,double ty,double tz,long seed)
            implements ForgePacketBridge.CustomPacketPayload {
        public static final Type<DarkHarvestReap> TYPE=new Type<>(new ResourceLocation(
                BetterWhipsMod.MOD_ID,"dark_harvest_reap"),DarkHarvestReap.class);
        public static final ForgePacketBridge.StreamCodec<FriendlyByteBuf,DarkHarvestReap> CODEC=ForgePacketBridge.StreamCodec.of(
                (b,m)->{b.writeVarInt(m.id);b.writeVarInt(m.targetId);b.writeDouble(m.x);b.writeDouble(m.y);b.writeDouble(m.z);
                    b.writeDouble(m.tx);b.writeDouble(m.ty);b.writeDouble(m.tz);b.writeLong(m.seed);},
                b->new DarkHarvestReap(b.readVarInt(),b.readVarInt(),b.readDouble(),b.readDouble(),b.readDouble(),
                        b.readDouble(),b.readDouble(),b.readDouble(),b.readLong()));
        @Override public Type<? extends ForgePacketBridge.CustomPacketPayload> type(){return TYPE;}
    }
    public record PossessionMarkState(UUID owner,int entityId,int ticks,boolean omen,boolean darkEnergy)
            implements ForgePacketBridge.CustomPacketPayload {
        public static final Type<PossessionMarkState> TYPE=new Type<>(new ResourceLocation(
                BetterWhipsMod.MOD_ID,"possession_mark_state"),PossessionMarkState.class);
        public static final ForgePacketBridge.StreamCodec<FriendlyByteBuf,PossessionMarkState> CODEC=ForgePacketBridge.StreamCodec.of(
                (b,m)->{b.writeUUID(m.owner());b.writeVarInt(m.entityId());b.writeVarInt(m.ticks());b.writeBoolean(m.omen());b.writeBoolean(m.darkEnergy());},
                b->new PossessionMarkState(b.readUUID(),b.readVarInt(),b.readVarInt(),b.readBoolean(),b.readBoolean()));
        @Override public Type<? extends ForgePacketBridge.CustomPacketPayload> type(){return TYPE;}
    }
    public record PossessionHit(double x,double y,double z,double dx,double dy,double dz)
            implements ForgePacketBridge.CustomPacketPayload {
        public static final Type<PossessionHit> TYPE=new Type<>(new ResourceLocation(
                BetterWhipsMod.MOD_ID,"possession_hit"),PossessionHit.class);
        public static final ForgePacketBridge.StreamCodec<FriendlyByteBuf,PossessionHit> CODEC=ForgePacketBridge.StreamCodec.of(
                (b,m)->{b.writeDouble(m.x());b.writeDouble(m.y());b.writeDouble(m.z());
                    b.writeDouble(m.dx());b.writeDouble(m.dy());b.writeDouble(m.dz());},
                b->new PossessionHit(b.readDouble(),b.readDouble(),b.readDouble(),
                        b.readDouble(),b.readDouble(),b.readDouble()));
        @Override public Type<? extends ForgePacketBridge.CustomPacketPayload> type(){return TYPE;}
    }
    public record AttackRequest(boolean offhand,long seed) implements ForgePacketBridge.CustomPacketPayload {
        public static final Type<AttackRequest> TYPE=new Type<>(new ResourceLocation(BetterWhipsMod.MOD_ID,"terraria_whip_request"),AttackRequest.class);
        public static final ForgePacketBridge.StreamCodec<FriendlyByteBuf,AttackRequest> CODEC=ForgePacketBridge.StreamCodec.of(
                (b,m)->{b.writeBoolean(m.offhand);b.writeLong(m.seed);},
                b->new AttackRequest(b.readBoolean(),b.readLong()));
        @Override public Type<? extends ForgePacketBridge.CustomPacketPayload> type(){return TYPE;}
    }
    public record AttackStarted(int entityId,int kind,boolean offhand,long seed,long started,double x,double y,double z,int durationTicks)
            implements ForgePacketBridge.CustomPacketPayload {
        public static final Type<AttackStarted> TYPE=new Type<>(new ResourceLocation(BetterWhipsMod.MOD_ID,"terraria_whip_started"),AttackStarted.class);
        public static final ForgePacketBridge.StreamCodec<FriendlyByteBuf,AttackStarted> CODEC=ForgePacketBridge.StreamCodec.of(
                (b,m)->{b.writeVarInt(m.entityId);b.writeVarInt(m.kind);b.writeBoolean(m.offhand);
                    b.writeLong(m.seed);b.writeLong(m.started);b.writeDouble(m.x);b.writeDouble(m.y);b.writeDouble(m.z);b.writeVarInt(m.durationTicks);},
                b->new AttackStarted(b.readVarInt(),b.readVarInt(),b.readBoolean(),b.readLong(),b.readLong(),b.readDouble(),b.readDouble(),b.readDouble(),b.readVarInt()));
        @Override public Type<? extends ForgePacketBridge.CustomPacketPayload> type(){return TYPE;}
    }
}

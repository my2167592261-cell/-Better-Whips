package com.betterwhips.network;

import com.betterwhips.BetterWhipsMod;
import com.betterwhips.client.CrystalProjectileVisuals;
import com.betterwhips.network.ForgePacketBridge.CustomPacketPayload;
import com.betterwhips.network.ForgePacketBridge.StreamCodec;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

public final class CrystalProjectileNetwork {
    private CrystalProjectileNetwork() {}

    public static void register() {
        ForgePacketBridge.registrar().playToClient(Impact.TYPE, Impact.CODEC,
                () -> (payload, context) -> context.enqueueWork(() -> CrystalProjectileVisuals.impact(
                        payload.emerald(), payload.seed(), new Vec3(payload.x(), payload.y(), payload.z()),
                        new Vec3(payload.vx(), payload.vy(), payload.vz()))));
    }

    public static void sendImpact(ServerLevel level, boolean emerald, long seed, Vec3 position, Vec3 velocity) {
        Impact packet = new Impact(emerald, seed, position.x, position.y, position.z,
                velocity.x, velocity.y, velocity.z);
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(position) <= 128.0D * 128.0D) {
                ForgePacketBridge.sendToPlayer(player, packet);
            }
        }
    }

    public record Impact(boolean emerald, long seed, double x, double y, double z,
                         double vx, double vy, double vz) implements CustomPacketPayload {
        public static final Type<Impact> TYPE = new Type<>(
                new ResourceLocation(BetterWhipsMod.MOD_ID, "crystal_projectile_impact"), Impact.class);
        public static final StreamCodec<FriendlyByteBuf, Impact> CODEC = StreamCodec.of(
                (buffer, payload) -> {
                    buffer.writeBoolean(payload.emerald());
                    buffer.writeLong(payload.seed());
                    buffer.writeDouble(payload.x());
                    buffer.writeDouble(payload.y());
                    buffer.writeDouble(payload.z());
                    buffer.writeDouble(payload.vx());
                    buffer.writeDouble(payload.vy());
                    buffer.writeDouble(payload.vz());
                }, buffer -> new Impact(buffer.readBoolean(), buffer.readLong(),
                        buffer.readDouble(), buffer.readDouble(), buffer.readDouble(),
                        buffer.readDouble(), buffer.readDouble(), buffer.readDouble()));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}

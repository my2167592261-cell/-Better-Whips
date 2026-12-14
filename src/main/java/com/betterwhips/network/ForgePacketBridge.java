package com.betterwhips.network;

import com.betterwhips.BetterWhipsMod;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

public final class ForgePacketBridge {
    private static final String VERSION = "18";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(BetterWhipsMod.MOD_ID, "whips"),
            () -> VERSION, VERSION::equals, VERSION::equals);
    private static int nextId;

    private ForgePacketBridge() {}

    public static PayloadRegistrar registrar() { return new PayloadRegistrar(); }

    public static void sendToServer(CustomPacketPayload message) { CHANNEL.sendToServer(message); }
    public static void sendToServer(CustomPacketPayload message, CustomPacketPayload... ignored) { sendToServer(message); }
    public static void sendToPlayer(ServerPlayer player, CustomPacketPayload message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }
    public static void sendToPlayer(ServerPlayer player, CustomPacketPayload message, CustomPacketPayload... ignored) {
        sendToPlayer(player, message);
    }

    public static final class PayloadRegistrar {
        public PayloadRegistrar versioned(String ignored) { return this; }

        public <T extends CustomPacketPayload> void playToServer(CustomPacketPayload.Type<T> type,
                StreamCodec<FriendlyByteBuf, T> codec, BiConsumer<T, IPayloadContext> handler) {
            register(type, codec, handler, NetworkDirection.PLAY_TO_SERVER);
        }

        public <T extends CustomPacketPayload> void playToClient(CustomPacketPayload.Type<T> type,
                StreamCodec<FriendlyByteBuf, T> codec, Supplier<BiConsumer<T, IPayloadContext>> clientHandler) {

            BiConsumer<T, IPayloadContext> handler = FMLEnvironment.dist == Dist.CLIENT
                    ? clientHandler.get() : (message, context) -> {};
            register(type, codec, handler, NetworkDirection.PLAY_TO_CLIENT);
        }

        private <T extends CustomPacketPayload> void register(CustomPacketPayload.Type<T> type,
                StreamCodec<FriendlyByteBuf, T> codec, BiConsumer<T, IPayloadContext> handler,
                NetworkDirection direction) {
            CHANNEL.registerMessage(nextId++, (Class<T>) type.payloadClass(),
                    (message, buffer) -> codec.encode(buffer, message), codec::decode,
                    (message, supplier) -> {
                        NetworkEvent.Context context = supplier.get();
                        context.enqueueWork(() -> handler.accept(message, new IPayloadContext(context)));
                        context.setPacketHandled(true);
                    }, java.util.Optional.of(direction));
        }
    }

    public interface CustomPacketPayload {
        Type<? extends CustomPacketPayload> type();
        record Type<T extends CustomPacketPayload>(ResourceLocation id, Class<T> payloadClass) {}
    }

    public record StreamCodec<B extends FriendlyByteBuf, T>(BiConsumer<B, T> writer, Function<B, T> reader) {
        public static <B extends FriendlyByteBuf, T> StreamCodec<B, T> of(BiConsumer<B, T> writer, Function<B, T> reader) {
            return new StreamCodec<>(writer, reader);
        }
        public void encode(B buffer, T message) { writer.accept(buffer, message); }
        public T decode(B buffer) { return reader.apply(buffer); }
    }

    public record IPayloadContext(NetworkEvent.Context forge) {
        public Player player() { return forge.getSender(); }
        public void enqueueWork(Runnable action) { forge.enqueueWork(action); }
    }
}

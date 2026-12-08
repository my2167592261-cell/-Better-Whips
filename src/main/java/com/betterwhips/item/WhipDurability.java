package com.betterwhips.item;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;

public final class WhipDurability {
    private static final Map<ServerPlayer, Use> PENDING = new IdentityHashMap<>();

    private WhipDurability() {}

    public static Use begin(Player player, InteractionHand hand) {
        if (!(player instanceof ServerPlayer serverPlayer)) return null;
        finishPending(serverPlayer);
        ItemStack stack = player.getItemInHand(hand);
        if (!WhipHandUtil.isWhip(stack) || !stack.isDamageableItem() || player.getAbilities().instabuild) return null;
        Use use = new Use(serverPlayer, hand, stack);
        if (stack.getMaxDamage() - stack.getDamageValue() <= 1) {
            use.pending = true;
            PENDING.put(serverPlayer, use);
        } else {
            use.damage();
        }
        return use;
    }

    private static void finishPending(ServerPlayer player) {
        Use use = PENDING.get(player);
        if (use != null) use.finish();
    }

    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) finishPending(player);
    }

    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) finishPending(player);
    }

    public static void onStopping(ServerStoppingEvent event) {
        for (ServerPlayer player : new ArrayList<>(PENDING.keySet())) {
            if (player.serverLevel().getServer() == event.getServer()) finishPending(player);
        }
    }

    public static final class Use {
        private final ServerPlayer owner;
        private final InteractionHand hand;
        private final ItemStack stack;
        private boolean pending;
        private boolean finished;

        private Use(ServerPlayer owner, InteractionHand hand, ItemStack stack) {
            this.owner = owner;
            this.hand = hand;
            this.stack = stack;
        }

        public boolean matches(Player player) {
            return !finished && owner == player && player.getItemInHand(hand) == stack && !stack.isEmpty();
        }

        private void damage() {
            if (!stack.isEmpty()) stack.hurtAndBreak(1, owner, player -> {
                for (InteractionHand current : InteractionHand.values()) {
                    if (player.getItemInHand(current) == stack) {
                        player.broadcastBreakEvent(current);
                        break;
                    }
                }
            });
        }

        public void finish() {
            if (finished) return;
            finished = true;
            if (pending) {
                pending = false;
                PENDING.remove(owner, this);
                damage();
            }
        }
    }
}

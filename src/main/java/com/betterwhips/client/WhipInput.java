package com.betterwhips.client;

import com.betterwhips.item.WhipHandUtil;
import com.betterwhips.config.WhipDamageConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.InputEvent;

public final class WhipInput {
    private WhipInput() {
    }

    public static boolean matches(InputEvent.InteractionKeyMappingTriggered event, InteractionHand hand) {
        Minecraft minecraft = Minecraft.getInstance();
        Player player = minecraft.player;
        SwingButton button = swingButton(player, hand);
        if (!matches(event, button, hand)) {
            return false;
        }
        event.setCanceled(true);
        event.setSwingHand(false);
        return true;
    }

    public static boolean held(Minecraft minecraft, InteractionHand hand) {
        if (minecraft == null || minecraft.player == null) {
            return false;
        }
        return switch (swingButton(minecraft.player, hand)) {
            case LEFT_CLICK -> minecraft.options.keyAttack.isDown();
            case RIGHT_CLICK -> minecraft.options.keyUse.isDown();
            case NONE -> false;
        };
    }

    public static boolean shouldBlockVanillaInput(InputEvent.InteractionKeyMappingTriggered event,
                                                   InteractionHand hand) {
        Minecraft minecraft = Minecraft.getInstance();
        SwingButton button = swingButton(minecraft.player, hand);
        if (!matches(event, button, hand)) {
            return false;
        }
        return false;
    }

    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack() && !event.isUseItem()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        Player player = minecraft.player;
        if (player == null) {
            return;
        }
        if (WhipHandUtil.hasWhipInBothHands(player)) {
            event.setCanceled(true);
            event.setSwingHand(false);
            return;
        }
        ItemStack main = player.getMainHandItem();
        if (event.isAttack() && (main.getItem() instanceof com.betterwhips.item.RoyalSlimeWhipItem || WhipHandUtil.isWhip(main))
                && WhipHandUtil.usableHand(player, main.getItem()) != InteractionHand.MAIN_HAND) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    public static boolean shouldSlowForWhip(Player player) {
        Minecraft mc = Minecraft.getInstance();
        if (player != null && player == mc.player && com.betterwhips.relay.RelayItem.held(player)) {
            var state = RelayClient.of(player);
            return player.isAlive() && !player.isSpectator() && !player.isSleeping()
                    && WhipDamageConfig.slowWhileUsingWhip() && state != null
                    && state.swinging(player.level().getGameTime());
        }
        return player != null && player == mc.player && mc.screen == null && !mc.isPaused()
                && mc.isWindowActive() && player.isAlive() && !player.isSpectator()
                && !player.isSleeping() && WhipDamageConfig.slowWhileUsingWhip()
                && (held(mc, InteractionHand.MAIN_HAND) || held(mc, InteractionHand.OFF_HAND));
    }

    public static boolean secondaryHeld(Minecraft mc, InteractionHand hand) {
        return switch (swingButton(mc.player, hand)) {
            case LEFT_CLICK -> mc.options.keyUse.isDown();
            case RIGHT_CLICK -> mc.options.keyAttack.isDown();
            case NONE -> false;
        };
    }

    private static SwingButton swingButton(Player player, InteractionHand hand) {
        if (player == null || hand == null || WhipHandUtil.hasWhipInBothHands(player)
                || !WhipHandUtil.isWhip(player.getItemInHand(hand))
                || WhipHandUtil.usableHand(player, player.getItemInHand(hand).getItem()) != hand) {
            return SwingButton.NONE;
        }
        if (hand == InteractionHand.MAIN_HAND) {
            return SwingButton.LEFT_CLICK;
        }

        ItemStack main = player.getMainHandItem();
        boolean leftOccupied = WhipHandUtil.reservesMainHandMelee(main);
        boolean rightOccupied = WhipHandUtil.reservesRightClick(player, main);
        if (leftOccupied && rightOccupied) {
            return SwingButton.NONE;
        }
        if (leftOccupied) {
            return SwingButton.RIGHT_CLICK;
        }
        if (rightOccupied) {
            return SwingButton.LEFT_CLICK;
        }
        return SwingButton.RIGHT_CLICK;
    }

    private static boolean matches(InputEvent.InteractionKeyMappingTriggered event, SwingButton button,
                                   InteractionHand hand) {
        return switch (button) {
            case LEFT_CLICK -> event.isAttack();
            case RIGHT_CLICK -> event.isUseItem() && event.getHand() == hand;
            case NONE -> false;
        };
    }

    private enum SwingButton {
        NONE,
        LEFT_CLICK,
        RIGHT_CLICK
    }
}

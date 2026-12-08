package com.betterwhips.sculk;

import com.betterwhips.registry.ModItems;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** A separate, irreversible challenge per attacker and Warden, saved with the Warden. */
@Mod.EventBusSubscriber(modid = "better_whips", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DeepDarkSoulDrops {
    private static final String ATTEMPTS = "better_whips_deep_dark_soul_attempts";
    private static final String LAST_CHECK = "better_whips_deep_dark_soul_last_check";
    private static final double HORIZONTAL_RANGE = 15.0;
    private static final double VERTICAL_RANGE = 20.0;
    private DeepDarkSoulDrops() {}

    private static boolean inRange(Warden warden, ServerPlayer player) {
        return player != null && player.isAlive() && !player.isSpectator()
                && player.level() == warden.level()
                && warden.closerThan(player, HORIZONTAL_RANGE, VERTICAL_RANGE);
    }

    /** Never remove failed attempts: re-entering the range or striking again cannot reset them. */
    private static void validate(Warden warden, ServerLevel level) {
        CompoundTag data = warden.getPersistentData();
        if (!data.contains(ATTEMPTS, Tag.TAG_COMPOUND)) return;
        CompoundTag attempts = data.getCompound(ATTEMPTS);
        long now = level.getGameTime();
        long last = data.getLong(LAST_CHECK);
        boolean gap = now < last || now - last > 1;
        for (String key : attempts.getAllKeys()) {
            if (!attempts.getBoolean(key)) continue;
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(java.util.UUID.fromString(key));
            if (gap || !inRange(warden, player)) attempts.putBoolean(key, false);
        }
        data.putLong(LAST_CHECK, now);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onAttack(LivingAttackEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0
                || !(event.getEntity() instanceof Warden warden)
                || !(warden.level() instanceof ServerLevel level)
                || !(event.getSource().getEntity() instanceof ServerPlayer player)) return;
        validate(warden, level);
        CompoundTag data = warden.getPersistentData();
        CompoundTag attempts = data.getCompound(ATTEMPTS);
        String key = player.getUUID().toString();
        if (!attempts.contains(key)) attempts.putBoolean(key, inRange(warden, player));
        data.put(ATTEMPTS, attempts);
        data.putLong(LAST_CHECK, level.getGameTime());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onTick(LivingEvent.LivingTickEvent event) {
        if (event.getEntity() instanceof Warden warden && warden.level() instanceof ServerLevel level)
            validate(warden, level);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDrops(LivingDropsEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof Warden warden)
                || !(warden.level() instanceof ServerLevel level)
                || !(event.getSource().getEntity() instanceof ServerPlayer player)
                || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT)) return;
        validate(warden, level);
        CompoundTag attempts = warden.getPersistentData().getCompound(ATTEMPTS);
        String key = player.getUUID().toString();
        if (!attempts.getBoolean(key) || !inRange(warden, player)) return;
        attempts.putBoolean(key, false); // one award, even if another hook re-enters
        ItemEntity soul = new ItemEntity(level, warden.getX(), warden.getY() + 0.5,
                warden.getZ(), new ItemStack(ModItems.DEEP_DARK_SOUL.get()));
        soul.setDefaultPickUpDelay();
        event.getDrops().add(soul);
    }
}

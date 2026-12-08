package com.betterwhips.item;

import com.betterwhips.config.WhipDamageConfig;
import com.betterwhips.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import java.util.List;

/** Retired concept: registry identity and inventory icon are retained. */
public final class RoyalSlimeWhipItem extends Item {
    public static final float BASE_DAMAGE = 1.0F;
    public static final int RIGHT_CHARGE_TICKS = 60;
    public RoyalSlimeWhipItem(Properties properties) { super(properties); }
    public static int attackPeriodTicks(Player player) {
        return WhipHandUtil.attackPeriodTicks(player, ModItems.ROYAL_SLIME_WHIP.get(), 1);
    }
    public static float damageForSpeed(double speedBlocksPerSecond) { return 0.0F; }
    @Override public boolean onLeftClickEntity(ItemStack stack, Player player, Entity entity) { return true; }
    @Override public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) { return false; }
    @Override public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.better_whips.royal_slime_whip.scrapped").withStyle(ChatFormatting.DARK_GRAY));
    }
}

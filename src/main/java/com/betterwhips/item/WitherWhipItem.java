package com.betterwhips.item;

import com.betterwhips.config.WhipDamageConfig;
import com.betterwhips.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import com.google.common.collect.Multimap;
import com.google.common.collect.ImmutableMultimap;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.common.ToolActions;
import net.minecraftforge.common.ToolAction;

import java.util.List;
import java.util.function.Consumer;

public final class WitherWhipItem extends WhipItem {

    public static final int RIGHT_CHARGE_TICKS = 20 * 3;
    public static final int WITHER_EFFECT_TICKS = 20 * 10;
    public static final int HEAD_REGEN_TICKS = 50;
    private static final String HEAD_REGEN_AT = "BetterWhipsWitherHeadRegenAt";

    // Per-item state, synchronized by vanilla ItemStack equipment/inventory updates.
    // An absolute game tick prevents switching hands or re-equipping from resetting the delay.
    public static boolean hasHead(ItemStack stack, long gameTime) {
        return stack.getTag() == null || gameTime >= stack.getTag().getLong(HEAD_REGEN_AT);
    }

    public static void consumeHead(ItemStack stack, long gameTime) {
        stack.getOrCreateTag().putLong(HEAD_REGEN_AT, gameTime + HEAD_REGEN_TICKS);
    }
    public static boolean blueForm(Player player) {
        return player != null && player.isShiftKeyDown();
    }

    public static boolean armorActive(Player player) {
        return player != null && player.isAlive() && !player.isSpectator()
                && player.getHealth() < player.getMaxHealth() * 0.5F
                && (player.getMainHandItem().is(ModItems.WITHER_WHIP.get())
                    || player.getOffhandItem().is(ModItems.WITHER_WHIP.get()));
    }

    private static final int ENCHANTMENT_VALUE = 9;
    private static final int MIN_ATTACK_PERIOD_TICKS = 1;

    public WitherWhipItem(Properties properties) {
        super(properties);
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getDefaultAttributeModifiers(EquipmentSlot slot) {
        if (slot != EquipmentSlot.MAINHAND) return super.getDefaultAttributeModifiers(slot);
        return ImmutableMultimap.<Attribute, AttributeModifier>builder()
                .put(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_UUID,
                        "Weapon modifier", -1.0D, AttributeModifier.Operation.ADDITION))
                .put(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_UUID,
                        "Weapon modifier", WhipDamageConfig.attackSpeedModifier(WhipDamageConfig.witherWhipAttackSpeed()), AttributeModifier.Operation.ADDITION))
                .build();
    }

    public static int attackPeriodTicks(Player player) {
        return WhipHandUtil.attackPeriodTicks(player, ModItems.WITHER_WHIP.get(), MIN_ATTACK_PERIOD_TICKS);
    }

    public static float damageForSpeed(double speedBlocksPerSecond) {
        double speed = Math.max(0.0D, speedBlocksPerSecond);
        return (float)(Math.floor(speed / 10.0D) * WhipDamageConfig.witherWhipDamage());
    }

    // Only the whip's own speed-based damage is multiplied; vanilla skull impacts are unchanged.
    public static float damageForSpeed(double speedBlocksPerSecond, Player player) {
        return damageForSpeed(speedBlocksPerSecond) * (blueForm(player) ? 3.0F : 1.0F);
    }

    @Override
    public int getEnchantmentValue() {
        return WhipDamageConfig.whipsEnchantable() ? ENCHANTMENT_VALUE : 0;
    }

    @Override
    public int getEnchantmentValue(ItemStack stack) {
        return WhipDamageConfig.whipsEnchantable() ? ENCHANTMENT_VALUE : 0;
    }

    @Override
    public boolean isEnchantable(ItemStack stack) {
        return WhipDamageConfig.whipsEnchantable() && stack.getCount() == 1;
    }

    @Override
    public boolean isValidRepairItem(ItemStack toRepair, ItemStack repair) {
        return false;
    }

    @Override
    public boolean canPerformAction(ItemStack stack, ToolAction itemAbility) {
        return itemAbility == ToolActions.SWORD_SWEEP || super.canPerformAction(stack, itemAbility);
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, net.minecraft.world.level.Level level,
                                List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        tooltipComponents.add(Component.translatable("tooltip.better_whips.wither_whip.left")
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltipComponents.add(Component.translatable("tooltip.better_whips.wither_whip.damage", WhipDamageConfig.format(WhipDamageConfig.witherWhipDamage()))
                .withStyle(ChatFormatting.WHITE));
        tooltipComponents.add(Component.translatable("tooltip.better_whips.wither_whip.knockback")
                .withStyle(ChatFormatting.GRAY));
        tooltipComponents.add(Component.translatable("tooltip.better_whips.wither_whip.passive")
                .withStyle(ChatFormatting.DARK_PURPLE));
        tooltipComponents.add(Component.translatable("tooltip.better_whips.wither_whip.head")
                .withStyle(ChatFormatting.DARK_PURPLE));
        tooltipComponents.add(Component.translatable("tooltip.better_whips.wither_whip.blue")
                .withStyle(ChatFormatting.AQUA));
        tooltipComponents.add(Component.translatable("tooltip.better_whips.wither_whip.held_armor").withStyle(ChatFormatting.BLUE));
        tooltipComponents.add(Component.translatable("tooltip.better_whips.wither_whip.armor")
                .withStyle(ChatFormatting.LIGHT_PURPLE));
        tooltipComponents.add(Component.translatable("tooltip.better_whips.wither_whip.infinite")
                .withStyle(ChatFormatting.GRAY));
        tooltipComponents.add(Component.translatable("tooltip.better_whips.whip.multi_hit")
                .withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        com.betterwhips.client.WhipClientExtensions.witherWhip(consumer);
    }
}

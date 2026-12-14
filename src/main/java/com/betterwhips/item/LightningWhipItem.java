package com.betterwhips.item;

import com.betterwhips.registry.ModItems;
import com.betterwhips.config.WhipDamageConfig;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import com.google.common.collect.Multimap;
import com.google.common.collect.ImmutableMultimap;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.common.ToolActions;
import net.minecraftforge.common.ToolAction;

public final class LightningWhipItem
extends WhipItem {
    public static final int RIGHT_CHARGE_TICKS = 60;

    private static final int ENCHANTMENT_VALUE = 12;

    public LightningWhipItem(Item.Properties properties) {
        super(properties);
    }

    public Multimap<Attribute, AttributeModifier> getDefaultAttributeModifiers(EquipmentSlot slot) {
        if (slot != EquipmentSlot.MAINHAND) return super.getDefaultAttributeModifiers(slot);
        return ImmutableMultimap.<Attribute, AttributeModifier>builder()
                .put(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_UUID,
                        "Weapon modifier", -1.0, AttributeModifier.Operation.ADDITION))
                .put(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_UUID,
                        "Weapon modifier", WhipDamageConfig.attackSpeedModifier(WhipDamageConfig.lightningWhipAttackSpeed()), AttributeModifier.Operation.ADDITION))
                .build();
    }

    public static int attackPeriodTicks(Player player) {
        return WhipHandUtil.attackPeriodTicks(player, ModItems.LIGHTNING_WHIP.get(), 1);
    }

    public static float damageForSpeed(double speedBlocksPerSecond) {
        double speed = Math.max(0.0, speedBlocksPerSecond);
        return (float)(Math.floor(speed / 10.0) * WhipDamageConfig.lightningWhipDamage());
    }

    public int getEnchantmentValue(ItemStack stack) {
        return WhipDamageConfig.whipsEnchantable() ? 12 : 0;
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public boolean isEnchantable(ItemStack stack) {
        return WhipDamageConfig.whipsEnchantable() && stack.getCount() == 1;
    }

    @Override
    public boolean isValidRepairItem(ItemStack toRepair, ItemStack repair) {
        return false;
    }

    public boolean canPerformAction(ItemStack stack, ToolAction itemAbility) {
        return itemAbility == ToolActions.SWORD_SWEEP || super.canPerformAction(stack, itemAbility);
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, net.minecraft.world.level.Level level, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        tooltipComponents.add(Component.translatable("tooltip.better_whips.lightning_whip.left").withStyle(ChatFormatting.GOLD));
        tooltipComponents.add(Component.translatable("tooltip.better_whips.lightning_whip.damage", WhipDamageConfig.format(WhipDamageConfig.lightningWhipDamage())).withStyle(ChatFormatting.WHITE));
        tooltipComponents.add(Component.translatable("tooltip.better_whips.lightning_whip.passive_streamflow").withStyle(ChatFormatting.AQUA));
        tooltipComponents.add(Component.translatable("tooltip.better_whips.lightning_whip.obtain").withStyle(ChatFormatting.DARK_AQUA));
    }

    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        if (net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT) com.betterwhips.client.WhipClientExtensions.lightningWhip(consumer);
    }
}

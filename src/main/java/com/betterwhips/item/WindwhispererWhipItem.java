package com.betterwhips.item;

import com.betterwhips.config.WhipDamageConfig;
import com.betterwhips.registry.ModItems;
import com.betterwhips.physics.WindwhispererWhipDimensions;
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
import java.util.Locale;
import java.util.function.Consumer;

public final class WindwhispererWhipItem extends WhipItem {

    public static final int RIGHT_CHARGE_TICKS = 20 * 3;
    private static final int ENCHANTMENT_VALUE = 12;

    public WindwhispererWhipItem(Properties properties) { super(properties); }

    @Override
    public Multimap<Attribute, AttributeModifier> getDefaultAttributeModifiers(EquipmentSlot slot) {
        if (slot != EquipmentSlot.MAINHAND) return super.getDefaultAttributeModifiers(slot);
        return ImmutableMultimap.<Attribute, AttributeModifier>builder()
                .put(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_UUID,
                        "Weapon modifier", -1.0D, AttributeModifier.Operation.ADDITION))
                .put(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_UUID,
                        "Weapon modifier", WhipDamageConfig.attackSpeedModifier(WhipDamageConfig.windwhispererWhipAttackSpeed()), AttributeModifier.Operation.ADDITION))
                .build();
    }

    public static int attackPeriodTicks(Player player) {
        return WhipHandUtil.attackPeriodTicks(player, ModItems.WINDWHISPERER_WHIP.get(), 1);
    }

    public static float damageForSpeed(double speedBlocksPerSecond) {
        return (float)(Math.floor(Math.max(0.0D, speedBlocksPerSecond) / 10.0D) * WhipDamageConfig.windwhispererWhipDamage());
    }

    @Override
    public int getEnchantmentValue() {
        return WhipDamageConfig.whipsEnchantable() ? ENCHANTMENT_VALUE : 0;
    }

    @Override public int getEnchantmentValue(ItemStack stack) {
        return WhipDamageConfig.whipsEnchantable() ? ENCHANTMENT_VALUE : 0;
    }
    @Override public boolean isEnchantable(ItemStack stack) { return WhipDamageConfig.whipsEnchantable() && stack.getCount() == 1; }
    @Override public boolean isValidRepairItem(ItemStack toRepair, ItemStack repair) { return false; }

    @Override
    public boolean canPerformAction(ItemStack stack, ToolAction itemAbility) {
        return itemAbility == ToolActions.SWORD_SWEEP || super.canPerformAction(stack, itemAbility);
    }

    @Override public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) { return true; }

    @Override
    public void appendHoverText(ItemStack stack, net.minecraft.world.level.Level level,
                                List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        tooltipComponents.add(Component.translatable("tooltip.better_whips.windwhisperer_whip.lore")
                .withStyle(ChatFormatting.DARK_GREEN));
        tooltipComponents.add(Component.translatable("tooltip.better_whips.windwhisperer_whip.range",
                        String.format(Locale.ROOT, "%.1f", WindwhispererWhipDimensions.deployedLength()))
                .withStyle(ChatFormatting.GRAY));
        tooltipComponents.add(Component.translatable("tooltip.better_whips.windwhisperer_whip.damage", WhipDamageConfig.format(WhipDamageConfig.windwhispererWhipDamage()))
                .withStyle(ChatFormatting.WHITE));
        tooltipComponents.add(Component.translatable("tooltip.better_whips.windwhisperer_whip.leaves")
                .withStyle(ChatFormatting.GREEN));
        tooltipComponents.add(Component.translatable("tooltip.better_whips.windwhisperer_whip.obtain")
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltipComponents.add(Component.translatable("tooltip.better_whips.whip.multi_hit")
                .withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        if (net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT) com.betterwhips.client.WhipClientExtensions.windwhispererWhip(consumer);
    }
}

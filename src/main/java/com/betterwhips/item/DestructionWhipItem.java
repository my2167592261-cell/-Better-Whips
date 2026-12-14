package com.betterwhips.item;

import com.betterwhips.registry.ModItems;
import com.betterwhips.config.WhipDamageConfig;
import com.betterwhips.physics.DestructionWhipDimensions;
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
import net.minecraftforge.common.TierSortingRegistry;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

public final class DestructionWhipItem extends WhipItem {

    public static final int RIGHT_CHARGE_TICKS = 20 * 3;
    private static final int ENCHANTMENT_VALUE = 15;

    public DestructionWhipItem(Properties properties) {
        super(properties);
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getDefaultAttributeModifiers(EquipmentSlot slot) {
        if (slot != EquipmentSlot.MAINHAND) return super.getDefaultAttributeModifiers(slot);
        return ImmutableMultimap.<Attribute, AttributeModifier>builder()
                .put(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_UUID,
                        "Weapon modifier", -1.0D, AttributeModifier.Operation.ADDITION))
                .put(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_UUID,
                        "Weapon modifier", WhipDamageConfig.attackSpeedModifier(WhipDamageConfig.destructionWhipAttackSpeed()), AttributeModifier.Operation.ADDITION))
                .build();
    }

    public static int attackPeriodTicks(Player player) {
        return WhipHandUtil.attackPeriodTicks(player, ModItems.DESTRUCTION_WHIP.get(), 1);
    }

    public static float damageForSpeed(double speedBlocksPerSecond) {
        double speed = Math.max(0.0D, speedBlocksPerSecond);
        return (float)(Math.floor(speed / 10.0D) * WhipDamageConfig.destructionWhipDamage());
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
    public boolean isFoil(ItemStack stack) {
        return false;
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
        return itemAbility == ToolActions.SWORD_SWEEP || itemAbility == ToolActions.PICKAXE_DIG
                || itemAbility == ToolActions.AXE_DIG || itemAbility == ToolActions.SHOVEL_DIG
                || super.canPerformAction(stack, itemAbility);
    }

    public static boolean miningTool(BlockState state) {
        return state.is(BlockTags.MINEABLE_WITH_PICKAXE) || state.is(BlockTags.MINEABLE_WITH_AXE)
                || state.is(BlockTags.MINEABLE_WITH_SHOVEL);
    }

    @Override
    public float getDestroySpeed(ItemStack stack, BlockState state) {
        return miningTool(state) ? Tiers.NETHERITE.getSpeed() * 2.0F : super.getDestroySpeed(stack, state);
    }

    @Override
    public boolean isCorrectToolForDrops(BlockState state) {
        return miningTool(state) && TierSortingRegistry.isCorrectTierForDrops(Tiers.NETHERITE, state);
    }

    @Override
    public boolean isCorrectToolForDrops(ItemStack stack, BlockState state) {
        return isCorrectToolForDrops(state);
    }

    @Override
    public boolean canApplyAtEnchantingTable(ItemStack stack, Enchantment enchantment) {
        return WhipDamageConfig.whipsEnchantable() && (enchantment.category == EnchantmentCategory.DIGGER
                || super.canApplyAtEnchantingTable(stack, enchantment));
    }

    @Override
    public boolean mineBlock(ItemStack stack, Level level, BlockState state, BlockPos pos, LivingEntity miner) {
        if (!level.isClientSide && state.getDestroySpeed(level, pos) != 0.0F) {
            stack.hurtAndBreak(1, miner, living -> living.broadcastBreakEvent(EquipmentSlot.MAINHAND));
        }
        return true;
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, net.minecraft.world.level.Level level,
                                List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        tooltipComponents.add(Component.translatable("tooltip.better_whips.destruction_whip.left")
                .withStyle(ChatFormatting.DARK_RED));
        tooltipComponents.add(Component.translatable("tooltip.better_whips.destruction_whip.damage", WhipDamageConfig.format(WhipDamageConfig.destructionWhipDamage()))
                .withStyle(ChatFormatting.WHITE));
        tooltipComponents.add(Component.translatable("tooltip.better_whips.destruction_whip.range",
                        String.format(Locale.ROOT, "%.0f", DestructionWhipDimensions.deployedLength()))
                .withStyle(ChatFormatting.GRAY));
        tooltipComponents.add(Component.translatable("tooltip.better_whips.destruction_whip.mining")
                .withStyle(ChatFormatting.GOLD));
        tooltipComponents.add(Component.translatable("tooltip.better_whips.destruction_whip.falloff")
                .withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        if (net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT) com.betterwhips.client.WhipClientExtensions.destructionWhip(consumer);
    }
}

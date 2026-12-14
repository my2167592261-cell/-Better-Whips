package com.betterwhips.item;

import com.betterwhips.config.WhipDamageConfig;
import com.betterwhips.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.level.Level;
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

public final class SeaRippleWhipItem extends WhipItem {

    public static final float BASE_ATTACK_DAMAGE = 5.0F;
    public static final int RIGHT_CHARGE_TICKS = 20 * 3;
    private static final int ENCHANTMENT_VALUE = 12;

    public SeaRippleWhipItem(Properties properties) { super(properties); }

    @Override
    public Multimap<Attribute, AttributeModifier> getDefaultAttributeModifiers(EquipmentSlot slot) {
        if (slot != EquipmentSlot.MAINHAND) return super.getDefaultAttributeModifiers(slot);
        return ImmutableMultimap.<Attribute, AttributeModifier>builder()
                .put(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_UUID,
                        "Weapon modifier", 4.0D, AttributeModifier.Operation.ADDITION))
                .put(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_UUID,
                        "Weapon modifier", WhipDamageConfig.attackSpeedModifier(WhipDamageConfig.untamedSeaWhipAttackSpeed()), AttributeModifier.Operation.ADDITION))
                .build();
    }

    public static int attackPeriodTicks(Player player) {
        return WhipHandUtil.attackPeriodTicks(player, ModItems.UNTAMED_SEA_WHIP.get(), 1);
    }

    public static float damageForSpeed(double speedBlocksPerSecond) {
        return (float)(Math.floor(Math.max(0.0D, speedBlocksPerSecond) / 10.0D) * WhipDamageConfig.untamedSeaWhipDamage());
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
    @Override public boolean canPerformAction(ItemStack stack, ToolAction ability) {
        return ability == ToolActions.SWORD_SWEEP || super.canPerformAction(stack, ability);
    }
    @Override public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) { return true; }

    @Override
    public void appendHoverText(ItemStack stack, net.minecraft.world.level.Level level,
                                List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.better_whips.untamed_sea_whip.attack", WhipDamageConfig.format(WhipDamageConfig.untamedSeaWhipDamage())).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.better_whips.untamed_sea_whip.blade").withStyle(ChatFormatting.BLUE));
        tooltip.add(Component.translatable("tooltip.better_whips.untamed_sea_whip.rain_speed").withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("tooltip.better_whips.untamed_sea_whip.protection").withStyle(ChatFormatting.WHITE));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return InteractionResultHolder.pass(player.getItemInHand(hand));
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        if (net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT) com.betterwhips.client.WhipClientExtensions.seaRippleWhip(consumer);
    }
}

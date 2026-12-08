package com.betterwhips.item;

import com.betterwhips.config.WhipDamageConfig;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.Enchantments;

public abstract class WhipItem extends Item {
    protected WhipItem(Properties properties) {
        super(properties);
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, net.minecraft.world.entity.LivingEntity target,
                             net.minecraft.world.entity.LivingEntity attacker) {
        return true;
    }

    @Override
    public boolean canApplyAtEnchantingTable(ItemStack stack, Enchantment enchantment) {
        return WhipDamageConfig.whipsEnchantable()
                && (enchantment.category == EnchantmentCategory.WEAPON
                || enchantment == Enchantments.VANISHING_CURSE
                || super.canApplyAtEnchantingTable(stack, enchantment));
    }
    @Override
    public boolean isBookEnchantable(ItemStack stack, ItemStack book) {
        return WhipDamageConfig.whipsEnchantable() && super.isBookEnchantable(stack, book);
    }

}

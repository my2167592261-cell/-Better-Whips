package com.betterwhips.castlevania;

import com.betterwhips.item.WhipItem;
import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import java.util.List;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import java.util.function.Consumer;

public final class CastlevaniaWhipItem extends WhipItem {
    private final CastlevaniaWhipKind kind;

    public CastlevaniaWhipItem(Properties properties, CastlevaniaWhipKind kind) {
        super(properties);
        this.kind = kind;
    }

    public CastlevaniaWhipKind kind() { return kind; }

    private void ensureFireAspect(ItemStack stack){
        if(kind==CastlevaniaWhipKind.FLAME&&stack.getEnchantmentLevel(Enchantments.FIRE_ASPECT)<2){
            var enchantments=EnchantmentHelper.getEnchantments(stack);
            enchantments.put(Enchantments.FIRE_ASPECT,2);
            EnchantmentHelper.setEnchantments(enchantments,stack);
        }
    }

    @Override
    public ItemStack getDefaultInstance(){
        ItemStack stack=super.getDefaultInstance();
        ensureFireAspect(stack);
        return stack;
    }

    @Override
    public void inventoryTick(ItemStack stack,Level level,Entity entity,int slot,boolean selected){
        super.inventoryTick(stack,level,entity,slot,selected);
        if(!level.isClientSide)ensureFireAspect(stack);
    }

    @Override
    public boolean isEnchantable(ItemStack stack) {
        return com.betterwhips.config.WhipDamageConfig.whipsEnchantable() && stack.getCount() == 1;
    }

    @Override
    public int getEnchantmentValue() {
        return com.betterwhips.config.WhipDamageConfig.whipsEnchantable() ? 12 : 0;
    }

    @Override
    public int getEnchantmentValue(ItemStack stack) { return getEnchantmentValue(); }

    @Override
    public Multimap<Attribute, AttributeModifier> getDefaultAttributeModifiers(EquipmentSlot slot) {
        if (slot != EquipmentSlot.MAINHAND) return super.getDefaultAttributeModifiers(slot);
        return ImmutableMultimap.<Attribute, AttributeModifier>builder()
                .put(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_UUID, "Weapon modifier", kind.damage() - 1.0D, AttributeModifier.Operation.ADDITION))
                .put(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_UUID, "Weapon modifier", kind.attackSpeed() - 4.0D, AttributeModifier.Operation.ADDITION))
                .build();
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {

        lines.add(Component.translatable("tooltip.better_whips." + kind.id + ".lore").withStyle(ChatFormatting.DARK_GRAY));
        lines.add(Component.translatable("tooltip.better_whips.castlevania.undead_slayer",
                com.betterwhips.config.WhipDamageConfig.format(kind.undeadDamage(20)),
                com.betterwhips.config.WhipDamageConfig.format(kind.undeadDamage(40)),
                com.betterwhips.config.WhipDamageConfig.format(kind.undeadDamage(60)),
                com.betterwhips.config.WhipDamageConfig.format(kind.undeadDamage(80)),
                com.betterwhips.config.WhipDamageConfig.format(kind.undeadDamage(81))).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.better_whips.castlevania.free_swing").withStyle(ChatFormatting.GRAY));
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        if (net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT) com.betterwhips.client.WhipClientExtensions.castlevaniaWhip(consumer);
    }
}

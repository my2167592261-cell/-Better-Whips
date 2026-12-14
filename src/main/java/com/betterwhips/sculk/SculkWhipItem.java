package com.betterwhips.sculk;

import com.betterwhips.item.WhipItem;
import com.betterwhips.config.WhipDamageConfig;
import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import java.util.List;
import java.util.function.Consumer;

public final class SculkWhipItem extends WhipItem {
    public SculkWhipItem(Properties props) { super(props); }
    @Override public Multimap<Attribute, AttributeModifier> getDefaultAttributeModifiers(EquipmentSlot slot) {
        if (slot != EquipmentSlot.MAINHAND) return super.getDefaultAttributeModifiers(slot);
        return ImmutableMultimap.<Attribute, AttributeModifier>builder()
                .put(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_UUID,"Weapon modifier",-1,AttributeModifier.Operation.ADDITION))
                .put(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_UUID,"Weapon modifier",WhipDamageConfig.sculkAttackSpeed()-4,AttributeModifier.Operation.ADDITION)).build();
    }
    @Override public int getEnchantmentValue() { return WhipDamageConfig.whipsEnchantable() ? 9 : 0; }
    @Override public boolean isEnchantable(ItemStack stack) { return WhipDamageConfig.whipsEnchantable() && stack.getCount()==1; }
    @Override public void initializeClient(Consumer<IClientItemExtensions> consumer) { if (net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT) com.betterwhips.client.WhipClientExtensions.sculkWhip(consumer); }
    @Override public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.better_whips.sculk_whip.lore").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        lines.add(Component.translatable("tooltip.better_whips.sculk_whip.range").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.better_whips.sculk_whip.listen").withStyle(ChatFormatting.DARK_AQUA));
        lines.add(Component.translatable("tooltip.better_whips.sculk_whip.damage", WhipDamageConfig.format(WhipDamageConfig.sculkMelee(0)), WhipDamageConfig.format(WhipDamageConfig.sculkMelee(1)), WhipDamageConfig.format(WhipDamageConfig.sculkMelee(2))).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.better_whips.sculk_whip.sonic", WhipDamageConfig.format(WhipDamageConfig.sculkSonic(0)), WhipDamageConfig.format(WhipDamageConfig.sculkSonic(1)), WhipDamageConfig.format(WhipDamageConfig.sculkSonic(2))).withStyle(ChatFormatting.DARK_AQUA));
        lines.add(Component.translatable("tooltip.better_whips.sculk_whip.experience").withStyle(ChatFormatting.DARK_AQUA));
    }
}

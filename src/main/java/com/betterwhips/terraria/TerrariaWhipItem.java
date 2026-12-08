package com.betterwhips.terraria;

import com.betterwhips.config.WhipDamageConfig;
import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import com.betterwhips.item.WhipItem;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.function.Consumer;

public final class TerrariaWhipItem extends WhipItem {
    private final TerrariaWhipMotion.Kind kind;
    private final TerrariaWhipDefinition definition;

    public TerrariaWhipItem(Properties properties, TerrariaWhipMotion.Kind kind) {
        this(properties, kind, TerrariaWhipDefinition.get(kind));
    }

    /** Reuse an implemented motion while supplying independent stats, mark and hit effects. */
    public TerrariaWhipItem(Properties properties, TerrariaWhipMotion.Kind kind, TerrariaWhipDefinition definition) {
        super(properties);
        this.kind=java.util.Objects.requireNonNull(kind);
        this.definition=java.util.Objects.requireNonNull(definition);
    }

    public static boolean usesMotion(ItemStack stack, TerrariaWhipMotion.Kind kind) {
        return !stack.isEmpty() && stack.getItem() instanceof TerrariaWhipItem item && item.kind() == kind;
    }

    public TerrariaWhipMotion.Kind kind(){return kind;}
    public TerrariaWhipDefinition definition(){return definition;}

    @Override
    public Multimap<Attribute,AttributeModifier> getDefaultAttributeModifiers(EquipmentSlot slot) {
        if(slot!=EquipmentSlot.MAINHAND)return super.getDefaultAttributeModifiers(slot);
        double speed=definition.attackSpeed().getAsDouble();
        return ImmutableMultimap.<Attribute,AttributeModifier>builder()
                .put(Attributes.ATTACK_DAMAGE,new AttributeModifier(BASE_ATTACK_DAMAGE_UUID,"Weapon modifier",-1.0,AttributeModifier.Operation.ADDITION))
                .put(Attributes.ATTACK_SPEED,new AttributeModifier(BASE_ATTACK_SPEED_UUID,"Weapon modifier",WhipDamageConfig.attackSpeedModifier(speed),AttributeModifier.Operation.ADDITION))
                .build();
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        com.betterwhips.client.WhipClientExtensions.terrariaWhip(consumer, kind);
    }

    @Override
    public boolean isEnchantable(ItemStack stack){return false;}
    @Override
    public int getEnchantmentValue(ItemStack stack){return 0;}
    @Override
    public int getEnchantmentValue(){return 0;}
    @Override
    public boolean canApplyAtEnchantingTable(ItemStack stack,Enchantment enchantment){return false;}
    @Override
    public boolean isBookEnchantable(ItemStack stack,ItemStack book){return false;}

    @Override
    public int getDefaultTooltipHideFlags(ItemStack stack){
        // Direct whip hits use the custom combat damage, not the zero-damage
        // vanilla melee attribute. Show the actual configured stats below.
        return ItemStack.TooltipPart.MODIFIERS.getMask();
    }

    @Override
    public void appendHoverText(ItemStack stack,Level level,List<Component> lines,TooltipFlag flag){
        definition.appendTooltip(lines);
    }
}

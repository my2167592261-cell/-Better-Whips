package com.betterwhips.relay;

import com.betterwhips.item.WhipItem;
import com.betterwhips.config.WhipDamageConfig;
import com.google.common.collect.*;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import java.util.List;

public final class RelayItem extends WhipItem {
    private static final Rarity LEGENDARY=Rarity.create("BETTER_WHIPS_LEGENDARY",ChatFormatting.GOLD);
    public RelayItem() {super(new Item.Properties().stacksTo(1).fireResistant().rarity(LEGENDARY));}
    @Override public Rarity getRarity(ItemStack stack){return LEGENDARY;}
    @Override public Component getName(ItemStack stack){return super.getName(stack).copy().withStyle(ChatFormatting.GOLD,ChatFormatting.BOLD);}
    public static boolean held(LivingEntity p) { return p!=null && p.getMainHandItem().getItem() instanceof RelayItem; }
    @Override public Multimap<Attribute,AttributeModifier> getDefaultAttributeModifiers(EquipmentSlot slot) {
        if(slot!=EquipmentSlot.MAINHAND) return super.getDefaultAttributeModifiers(slot);
        return ImmutableMultimap.of(Attributes.ATTACK_DAMAGE,new AttributeModifier(BASE_ATTACK_DAMAGE_UUID,"Relay damage",WhipDamageConfig.relayDamage()-1,AttributeModifier.Operation.ADDITION),
                Attributes.ATTACK_SPEED,new AttributeModifier(BASE_ATTACK_SPEED_UUID,"Relay speed",WhipDamageConfig.attackSpeedModifier(WhipDamageConfig.relaySpeed()),AttributeModifier.Operation.ADDITION));
    }
    @Override public void inventoryTick(ItemStack stack,Level level,Entity owner,int slot,boolean selected){
        super.inventoryTick(stack,level,owner,slot,selected);
        if(!level.isClientSide&&(!(owner instanceof net.minecraft.server.level.ServerPlayer player)||stack!=player.getMainHandItem()||player.isSpectator()))
            RelayCharge.clear(stack);
    }
    @Override public boolean isBarVisible(ItemStack stack){return RelayCharge.capacity(stack)>0;}
    @Override public int getBarWidth(ItemStack stack){
        float cap=RelayCharge.capacity(stack),value=RelayCharge.amount(stack);
        if(cap<=0||value<=0)return 0;
        return value>=cap?13:Math.min(12,Math.max(1,Math.round(13*value/cap)));
    }
    @Override public int getBarColor(ItemStack stack){
        return getBarWidth(stack)==13?0xFFADB7:0xEE2348;
    }
    @Override public boolean shouldCauseReequipAnimation(ItemStack oldStack,ItemStack newStack,boolean changed){
        return changed||!oldStack.is(newStack.getItem());
    }
    @Override public int getEnchantmentValue(){return WhipDamageConfig.whipsEnchantable()?16:0;}
    @Override public boolean isEnchantable(ItemStack stack){return WhipDamageConfig.whipsEnchantable();}
    @Override public boolean isValidRepairItem(ItemStack stack,ItemStack other){return false;}
    @Override public boolean canApplyAtEnchantingTable(ItemStack stack,net.minecraft.world.item.enchantment.Enchantment enchantment){
        if(!WhipDamageConfig.whipsEnchantable()||enchantment.category==net.minecraft.world.item.enchantment.EnchantmentCategory.BREAKABLE)return false;
        return super.canApplyAtEnchantingTable(stack,enchantment)
            ||enchantment.category.canEnchant(Items.IRON_SWORD);
    }
    @Override public boolean canAttackBlock(net.minecraft.world.level.block.state.BlockState state,Level level,net.minecraft.core.BlockPos pos,net.minecraft.world.entity.player.Player player){return false;}
    @Override public void appendHoverText(ItemStack stack,Level level,List<Component> lines,TooltipFlag flag) {
        lines.add(RelayLore.voice(stack).copy().withStyle(ChatFormatting.RED,ChatFormatting.ITALIC));
        lines.add(Component.translatable("tooltip.better_whips.relay.rarity").withStyle(ChatFormatting.GOLD,ChatFormatting.BOLD));
        lines.add(RelayLore.stats().copy().withStyle(ChatFormatting.GRAY));
        for(int i=0;i<5;i++){
            var color=i==3?ChatFormatting.AQUA:i==0||i==4?ChatFormatting.LIGHT_PURPLE:ChatFormatting.RED;
            lines.add(RelayLore.text(""+i).copy().append("   ").append(RelayLore.key(i)).withStyle(color));
            lines.add(RelayLore.body(i).copy().withStyle(ChatFormatting.GRAY));
            if(i==2)lines.add(RelayLore.text("bonus").copy().withStyle(ChatFormatting.GRAY));
            if(i==3&&RelayCharge.capacity(stack)>0)lines.add(Component.translatable("tooltip.better_whips.relay.charge",RelayLore.meter(stack)).withStyle(ChatFormatting.DARK_AQUA));
        }
    }
}

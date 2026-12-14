package com.betterwhips.relay;

import com.betterwhips.config.WhipDamageConfig;
import com.betterwhips.item.WhipEnchantmentCompat;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;

public record RelayPower(float attack,float base,float enchant,float speed,float knockback,
                         float undead,float arthropod,float sweep) {
    public static RelayPower read(Player heldBy,ItemStack stack){
        float base=(float)Attributes.ATTACK_DAMAGE.sanitizeValue(WhipDamageConfig.relayDamage());
        boolean enchanted=WhipEnchantmentCompat.enchantmentsEnabled(stack);
        float attack=heldBy==null?base:(float)heldBy.getAttributeValue(Attributes.ATTACK_DAMAGE);
        float speed=(float)(heldBy==null?WhipDamageConfig.relaySpeed():heldBy.getAttributeValue(Attributes.ATTACK_SPEED));
        var kb=heldBy==null?null:heldBy.getAttribute(Attributes.ATTACK_KNOCKBACK);
        int levels=!enchanted?0:heldBy!=null?EnchantmentHelper.getKnockbackBonus(heldBy)
                :EnchantmentHelper.getItemEnchantmentLevel(Enchantments.KNOCKBACK,stack);
        float common=enchanted?EnchantmentHelper.getDamageBonus(stack,MobType.UNDEFINED):0;
        return new RelayPower(attack,base,common,speed,(float)RelayRules.impulse(kb==null?0:kb.getValue(),levels),
                enchanted?EnchantmentHelper.getDamageBonus(stack,MobType.UNDEAD)-common:0,
                enchanted?EnchantmentHelper.getDamageBonus(stack,MobType.ARTHROPOD)-common:0,
                enchanted&&heldBy!=null?attack*EnchantmentHelper.getSweepingDamageRatio(heldBy):0);
    }
    public float normal(){return RelayRules.damage(attack,false,1,enchant,base);}
    public float smash(int count){return RelayRules.damage(attack,true,count,enchant,base);}
    void write(FriendlyByteBuf b){
        b.writeFloat(attack);b.writeFloat(base);b.writeFloat(enchant);b.writeFloat(speed);
        b.writeFloat(knockback);b.writeFloat(undead);b.writeFloat(arthropod);b.writeFloat(sweep);
    }
    static RelayPower read(FriendlyByteBuf b){
        return new RelayPower(b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat(),
                b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat());
    }
}

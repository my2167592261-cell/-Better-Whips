package com.betterwhips.client.mixin;
import com.betterwhips.config.WhipDamageConfig;
import com.betterwhips.item.DestructionWhipItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(Enchantment.class)
public abstract class DestructionToolEnchantmentMixin {
    @Inject(method="canEnchant", at=@At("HEAD"), cancellable=true, require=1)
    private void betterWhips$drillEnchant(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (stack.getItem() instanceof DestructionWhipItem
                && ((Enchantment)(Object)this).category == EnchantmentCategory.DIGGER) {
            cir.setReturnValue(WhipDamageConfig.whipsEnchantable());
        }
    }
}

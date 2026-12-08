package com.betterwhips.client.mixin;

import com.betterwhips.summon.ConfluenceSummonAdapter;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Pseudo
@Mixin(targets = "org.confluence.mod.common.summoner.minion.Minion", remap = false)
public abstract class ConfluenceMinionFocusMixin {
    @ModifyArg(method = "tick()V", at = @At(value = "INVOKE", target =
            "Lorg/confluence/mod/common/summoner/minion/Minion;setTarget(Lnet/minecraft/world/entity/LivingEntity;)V"),
            index = 0, require = 0)
    private LivingEntity betterWhips$preferMarkedTarget(LivingEntity current) {
        return ConfluenceSummonAdapter.preferMinionTarget(this, current);
    }
}

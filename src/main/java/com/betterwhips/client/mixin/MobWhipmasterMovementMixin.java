package com.betterwhips.client.mixin;

import com.betterwhips.castlevania.CastlevaniaWhipCombat;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mob.class)
public abstract class MobWhipmasterMovementMixin {
    @Inject(method="serverAiStep",at=@At("HEAD"),require=1)
    private void betterWhips$beforeAi(CallbackInfo ci) {
        if((Object)this instanceof Villager v)CastlevaniaWhipCombat.maintainNpcAttack(v);
    }
    @Inject(method="serverAiStep",at=@At("RETURN"),require=1)
    private void betterWhips$afterAi(CallbackInfo ci) {
        if((Object)this instanceof Villager v) {
            CastlevaniaWhipCombat.maintainNpcAttack(v);
            CastlevaniaWhipCombat.applyNpcMovement(v);
        }
    }
}

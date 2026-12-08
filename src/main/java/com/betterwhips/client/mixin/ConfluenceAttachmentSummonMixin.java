package com.betterwhips.client.mixin;

import com.betterwhips.summon.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Attribute copying is Confluence's shared minion-to-projectile creation path. */
@Pseudo
@Mixin(targets = "org.confluence.mod.common.summoner.attachmentEntity.AttachmentEntity", remap = false)
public abstract class ConfluenceAttachmentSummonMixin implements SummonCarrier {
    @Unique private SummonIdentity betterWhips$origin;
    @Override public SummonIdentity betterWhips$summonIdentity() { return betterWhips$origin; }

    @Inject(method = "copyAttributes(Lorg/confluence/mod/common/summoner/attachmentEntity/AttachmentEntity;)V",
            at = @At("TAIL"), require = 0)
    private void betterWhips$inheritSummon(@Coerce Object parent, CallbackInfo ci) {
        betterWhips$origin = ConfluenceSummonAdapter.identity(parent);
    }
}

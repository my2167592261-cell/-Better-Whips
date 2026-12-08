package com.betterwhips.client.mixin;

import com.betterwhips.summon.ConfluenceSummonAdapter;
import com.betterwhips.summon.SummonFramework;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import java.util.List;

@Pseudo
@Mixin(targets = "org.confluence.mod.common.summoner.attachment.TargetCache", remap = false)
public abstract class ConfluenceSummonTargetMixin {
    @Shadow @Final private ServerPlayer owner;
    @Shadow public abstract void record(LivingEntity target, int time);

    @Inject(method = "tick()V", at = @At("TAIL"), require = 0)
    private void betterWhips$allowMarkedThreat(CallbackInfo ci) {
        LivingEntity target = SummonFramework.preferredTarget(owner);
        if (target != null) record(target, 5);
    }

    @Inject(method = "getNewTarget(Lorg/confluence/mod/common/summoner/minion/Minion;Ljava/util/List;FZ)Lnet/minecraft/world/entity/LivingEntity;",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void betterWhips$preferMark(@Coerce Object minion, List<LivingEntity> candidates,
                                      float warningDistance, boolean selfCenter, CallbackInfoReturnable<LivingEntity> cir) {
        Player player = ConfluenceSummonAdapter.owner(minion);
        if (player == null) return;
        LivingEntity target = SummonFramework.preferredTarget(player);
        // Confluence already checked range, visibility and target eligibility.
        if (target != null && candidates.contains(target)) cir.setReturnValue(target);
    }
}

package com.betterwhips.terraria;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/** @deprecated Compatibility entry point; all marks are managed by TerrariaSummonMark. */
@Deprecated
public final class PossessionMark {
    private PossessionMark() {}

    public static void mark(ServerLevel level, Player owner, LivingEntity victim) {
        TerrariaSummonMark.mark(level, owner, victim, TerrariaWhipMotion.Kind.POSSESSION);
    }
}

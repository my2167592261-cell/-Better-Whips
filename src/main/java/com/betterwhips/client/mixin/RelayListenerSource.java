package com.betterwhips.client.mixin;

import com.mojang.datafixers.util.Either;
import java.util.UUID;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.gameevent.EntityPositionSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EntityPositionSource.class)
public interface RelayListenerSource {
    @Accessor("entityOrUuidOrId") Either<Entity,Either<UUID,Integer>> betterWhips$entity();
}

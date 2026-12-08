package com.betterwhips.client.mixin;

import com.betterwhips.sculk.SculkWhipSoundOrigin;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Entity.class)
public abstract class EntitySculkSoundOriginMixin {
    // Vanilla entity playSound often loses its emitter in the position overload.
    // Scope only this actual sound call, not the whole player action or tick.
    @Redirect(method = "playSound(Lnet/minecraft/sounds/SoundEvent;FF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;playSound(Lnet/minecraft/world/entity/player/Player;DDDLnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FF)V"),
            require = 0)
    private void betterWhips$markSculkSoundSource(Level level, Player excluded, double x, double y, double z,
                                                SoundEvent sound, SoundSource category, float volume, float pitch) {
        if (level.isClientSide) {
            level.playSound(excluded,x,y,z,sound,category,volume,pitch);
            return;
        }
        SculkWhipSoundOrigin.withSource((Entity)(Object)this,
                () -> level.playSound(excluded,x,y,z,sound,category,volume,pitch));
    }
}

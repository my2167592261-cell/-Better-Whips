package com.betterwhips.client.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(GameRenderer.class)
public interface GameRendererFovAccessor {
    @Invoker("getFov")
    double betterWhips$getFov(Camera camera, float partialTick, boolean useFovSetting);
}

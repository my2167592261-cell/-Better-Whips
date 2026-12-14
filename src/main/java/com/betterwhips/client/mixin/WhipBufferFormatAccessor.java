package com.betterwhips.client.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(BufferBuilder.class)
public interface WhipBufferFormatAccessor {
    @Accessor("format") VertexFormat betterWhips$format();
    @Accessor("mode") VertexFormat.Mode betterWhips$mode();
    @Accessor("elementIndex") int betterWhips$elementIndex();
    @Accessor("indexOnly") boolean betterWhips$indexOnly();
}

package com.betterwhips.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RegisterShadersEvent;

import java.io.IOException;

public final class LightningWhipVfx extends RenderType {
    private static volatile ShaderInstance shader;

    public enum Style { LASH, LINK, WRAP }

    public static final RenderType RENDER_TYPE = create(
            "better_whips_lightning_3d",
            DefaultVertexFormat.NEW_ENTITY,
            VertexFormat.Mode.QUADS,
            262144,
            false,
            false,
            CompositeState.builder()
                    .setShaderState(new ShaderStateShard(() -> shader))
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(COLOR_WRITE)
                    .setOutputState(MAIN_TARGET)
                    .createCompositeState(false));

    private static final RenderType SHADER_PACK_RENDER_TYPE = create(
            "better_whips_lightning_3d_shader_pack",
            DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS,
            262144,
            false,
            false,
            CompositeState.builder()
                    .setShaderState(new ShaderStateShard(GameRenderer::getPositionColorShader))
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(COLOR_WRITE)
                    .setOutputState(MAIN_TARGET)
                    .createCompositeState(false));

    private LightningWhipVfx(String name, VertexFormat format, VertexFormat.Mode mode, int size,
                             boolean crumbling, boolean sort, Runnable setup, Runnable clear) {
        super(name, format, mode, size, crumbling, sort, setup, clear);
    }

    private static boolean useCompatibilityMesh() {
        return ShaderCompat.isIrisShaderPackInUse()
                && !Boolean.getBoolean("betterwhips.lightning.experimentalShader");
    }

    public static RenderType renderType() {
        return useCompatibilityMesh() ? SHADER_PACK_RENDER_TYPE : RENDER_TYPE;
    }

    public static boolean ready() {
        return ShaderCompat.isIrisShaderPackInUse() || shader != null;
    }

    public static void registerShaders(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(
                    event.getResourceProvider(),
                    new ResourceLocation("better_whips", "lightning_whip"),
                    DefaultVertexFormat.NEW_ENTITY), loaded -> shader = loaded);
        } catch (IOException e) {
            throw new IllegalStateException("Could not load lightning whip shader", e);
        }
    }

    static final RenderType PIXEL_EFFECTS=WhipTrailRenderType.createTrail("better_whips_lightning_world_pixels");

    static final RenderType TIP_TRAIL=WhipTrailRenderType.createTrail("better_whips_lightning_tip_trail");
    static void renderTipArc(PoseStack stack,VertexConsumer out,Vec3[] points,int seed,float intensity,float thickness,Style style,float[] visibility) {
        long started=WhipRenderDiagnostics.start();
        try { LightningArcMesh.emitBlueArc(stack,out,points,seed,intensity,thickness,style,visibility); }
        finally { WhipRenderDiagnostics.end(WhipRenderDiagnostics.Kind.LIGHTNING_TIP,started); }
    }
    static void renderPixelArc(PoseStack stack,VertexConsumer out,Vec3[] points,int seed,float intensity,float thickness,Style style) {
        renderPixelArc(stack,out,points,seed,intensity,thickness,style,null);
    }
    static void renderPixelArc(PoseStack stack,VertexConsumer out,Vec3[] points,int seed,float intensity,float thickness,Style style,float[] visibility) {
        LightningArcMesh.emitBlueArc(stack,out,points,seed,intensity,thickness,style,visibility);
    }

    static void render(PoseStack stack, VertexConsumer out, Vec3[] points, int seed) {
        renderArc(stack, out, points, seed, 1.0F, 1.0F, Style.LASH);
    }

    static void renderFirstPerson(PoseStack stack, VertexConsumer out, Vec3[] points, int seed,
                                  float[] pointVisibility) {
        if (!ready()) return;
        if (useCompatibilityMesh()) {
            if (Boolean.getBoolean("betterwhips.lightning.simpleCompat")
                    && !WhipModelAppearance.useBlocks(WhipModelAppearance.Weapon.LIGHTNING)) {
                LightningArcMesh.emitCompat(stack, out, points, seed, 1.0F, 1.0F,
                        Style.LASH, pointVisibility);
            } else {
                LightningShaderpackMesh.emit(stack, out, points, seed, .88F, 1.0F,
                        Style.LASH, pointVisibility);
            }
        } else {
            LightningArcMesh.emit(stack, out, points, seed, 1.0F, 1.0F,
                    Style.LASH, pointVisibility);
        }
    }

    static void renderArc(PoseStack stack, VertexConsumer out, Vec3[] points, int seed,
                          float intensity, float thickness, Style style) {
        renderArc(stack, out, points, seed, intensity, thickness, style, null);
    }

    static void renderArc(PoseStack stack, VertexConsumer out, Vec3[] points, int seed,
                          float intensity, float thickness, Style style,
                          float[] pointVisibility) {
        if (!ready()) return;
        if (useCompatibilityMesh()) {
            if (Boolean.getBoolean("betterwhips.lightning.simpleCompat")
                    && !(style == Style.LASH && WhipModelAppearance.useBlocks(WhipModelAppearance.Weapon.LIGHTNING))) {
                LightningArcMesh.emitCompat(stack, out, points, seed, intensity, thickness,
                        style, pointVisibility);
            } else {
                LightningShaderpackMesh.emit(stack, out, points, seed, intensity * (style == Style.LINK ? .95F : .78F), thickness,
                        style, pointVisibility);
            }
        } else {
            LightningArcMesh.emit(stack, out, points, seed, intensity, thickness,
                    style, pointVisibility);
        }
    }
}

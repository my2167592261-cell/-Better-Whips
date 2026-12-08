package com.betterwhips.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import org.joml.Matrix3f;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

public final class CrystalProjectileVisuals {
    private static final RenderType EMERALD_FRAGMENTS = RenderType.entityCutoutNoCull(
            new ResourceLocation("minecraft", "textures/item/emerald.png"));
    private static final RenderType AMETHYST_FRAGMENTS = RenderType.entityCutoutNoCull(
            new ResourceLocation("minecraft", "textures/item/amethyst_shard.png"));
    private static final List<Fragment> FRAGMENTS = new ArrayList<>();
    private static final int MAX_FRAGMENTS = 1536;
    private static ClientLevel fragmentLevel;
    private static MultiBufferSource.BufferSource itemBuffers;

    private CrystalProjectileVisuals() {}

    static MultiBufferSource.BufferSource itemBuffers() {
        if (itemBuffers == null) itemBuffers = MultiBufferSource.immediate(new BufferBuilder(1024));
        return itemBuffers;
    }

    static Vec3 direction(Vec3 velocity) {
        return velocity.lengthSqr() > 1.0E-10D ? velocity.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
    }

    static void renderItem(PoseStack pose, MultiBufferSource buffers, Vec3 camera, Vec3 center,
                           Vec3 velocity, boolean emerald, float age, long seed) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 forward = direction(velocity);
        Quaternionf orientation;
        if (emerald) {
            orientation = new Quaternionf().rotationTo(0.0F, 1.0F, 0.0F,
                    (float) forward.x, (float) forward.y, (float) forward.z);
            orientation.rotateY(age * 0.48F + (seed & 1023L) * (Mth.TWO_PI / 1024.0F));
        } else {
            Vec3 normal = camera.subtract(center);
            normal = normal.subtract(forward.scale(normal.dot(forward)));
            if (normal.lengthSqr() < 1.0E-8D) {
                Vec3 reference = Math.abs(forward.y) > 0.9D ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
                normal = reference.subtract(forward.scale(reference.dot(forward)));
            }
            normal = normal.normalize();
            Vec3 right = forward.cross(normal).normalize();
            orientation = new Quaternionf().setFromNormalized(new Matrix3f()
                    .setColumn(0, right.toVector3f()).setColumn(1, forward.toVector3f())
                    .setColumn(2, normal.toVector3f()));
            orientation.rotateZ(Mth.PI / 4.0F);
        }
        pose.pushPose();
        try {
            pose.translate(center.x - camera.x, center.y - camera.y, center.z - camera.z);
            pose.mulPose(orientation);
            float scale = emerald ? 0.40F : 0.36F;
            pose.scale(scale, scale, scale);
            mc.getItemRenderer().renderStatic(new ItemStack(emerald ? Items.EMERALD : Items.AMETHYST_SHARD),
                    ItemDisplayContext.NONE, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                    pose, buffers, mc.level, (int) seed);
        } finally {
            pose.popPose();
        }
    }

    public static void impact(boolean emerald, long seed, Vec3 position, Vec3 velocity) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        checkLevel(level);
        if (emerald) EmeraldWhipProjectileEffects.impact(seed, position);
        else AmethystWhipProjectileEffects.impact(seed, position);
        Random random = new Random(seed ^ 0x68C2B6F3C0A4A121L);
        Vec3 inherited = velocity.scale(0.18D);
        for (int i = 0; i < 9; ++i) {
            Vec3 outward = direction(new Vec3(random.nextDouble() - 0.5D,
                    random.nextDouble() - 0.35D, random.nextDouble() - 0.5D));
            Vec3 motion = outward.scale(0.07D + random.nextDouble() * 0.13D).add(inherited);
            if (FRAGMENTS.size() >= MAX_FRAGMENTS) FRAGMENTS.remove(0);
            FRAGMENTS.add(new Fragment(emerald, position.add(outward.scale(0.035D)), motion, random));
        }
    }

    private static void checkLevel(ClientLevel level) {
        if (fragmentLevel != level) {
            FRAGMENTS.clear();
            fragmentLevel = level;
        }
    }

    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        checkLevel(mc.level);
        if (mc.level == null || mc.isPaused()) return;
        Iterator<Fragment> iterator = FRAGMENTS.iterator();
        while (iterator.hasNext()) {
            Fragment f = iterator.next();
            if (++f.age >= f.life) {
                iterator.remove();
                continue;
            }
            f.previous = f.position;
            f.velocity = f.velocity.scale(0.91D).add(0.0D, -0.018D, 0.0D);
            f.position = f.position.add(f.velocity);
        }
    }

    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        FRAGMENTS.clear();
        fragmentLevel = null;
    }

    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES
                || ShaderCompat.isIrisShadowPass() || FRAGMENTS.isEmpty()) return;
        checkLevel(Minecraft.getInstance().level);
        if (FRAGMENTS.isEmpty()) return;
        Vec3 camera = event.getCamera().getPosition();
        PoseStack pose = WhipWorldRenderSpace.pose(event);
        MultiBufferSource.BufferSource buffers = itemBuffers();
        float partial = Mth.clamp(event.getPartialTick(), 0.0F, 1.0F);
        for (Fragment f : FRAGMENTS) {
            Vec3 center = f.previous.lerp(f.position, partial);
            if (center.distanceToSqr(camera) > 128.0D * 128.0D) continue;
            float age = f.age + partial;
            float size = f.size * Mth.clamp((f.life - age) / 4.0F, 0.0F, 1.0F);
            VertexConsumer out = buffers.getBuffer(f.emerald ? EMERALD_FRAGMENTS : AMETHYST_FRAGMENTS);
            pose.pushPose();
            try {
                pose.translate(center.x - camera.x, center.y - camera.y, center.z - camera.z);
                pose.mulPose(event.getCamera().rotation());
                pose.mulPose(new Quaternionf().rotationZ(f.angle + f.spin * age));
                PoseStack.Pose matrix = pose.last();
                float u = f.u, v = f.v, span = 3.0F / 16.0F;
                vertex(matrix, out, -size, -size, u, v + span);
                vertex(matrix, out, size, -size, u + span, v + span);
                vertex(matrix, out, size, size, u + span, v);
                vertex(matrix, out, -size, size, u, v);
            } finally {
                pose.popPose();
            }
        }
        buffers.endBatch();
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer out, float x, float y, float u, float v) {
        out.vertex(pose.pose(), x, y, 0.0F).color(255, 255, 255, 255).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                .normal(pose.normal(), 0.0F, 0.0F, 1.0F).endVertex();
    }

    private static final class Fragment {
        final boolean emerald;
        final float u, v, size, angle, spin;
        final int life;
        Vec3 position, previous, velocity;
        int age;

        Fragment(boolean emerald, Vec3 position, Vec3 velocity, Random random) {
            this.emerald = emerald;
            this.position = this.previous = position;
            this.velocity = velocity;
            int column = 4 + random.nextInt(5);
            int row = emerald ? 4 + random.nextInt(5) : 13 - column + random.nextInt(3) - 1;
            this.u = column / 16.0F;
            this.v = row / 16.0F;
            this.size = 0.035F + random.nextFloat() * 0.025F;
            this.angle = random.nextFloat() * Mth.TWO_PI;
            this.spin = (random.nextFloat() - 0.5F) * 0.85F;
            this.life = 10 + random.nextInt(6);
        }
    }
}

package com.betterwhips.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;

import java.util.ArrayList;
import java.util.List;

/** One blade glint, followed by a brief texture-free white/green particle release. */
public final class PossessionWhipHitEffects {
    private record Mote(Vec3 offset, Vec3 velocity, float size, boolean white) {}
    private record Glint(Vec3 point, Vec3 direction, long tick, List<Mote> motes) {}
    private static final List<Glint> ACTIVE = new ArrayList<>();
    private static final int LIFE = 6;
    private static final int DISSOLVE_LIFE = 6;
    private static final int MOTE_COUNT = 24;
    private static ClientLevel activeLevel;
    private static final int MAX_ACTIVE = 256;
    private static final double MAX_DISTANCE_SQR = 80.0D * 80.0D;
    // Keep these in sync with the UV domain in possession_diamond_slash.fsh.
    private static final float QUAD_LENGTH = 1.55F;
    private static final float QUAD_WIDTH = 9.0F;

    private PossessionWhipHitEffects() {}

    public static void spawn(Vec3 point, Vec3 direction) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !finite(point)) return;
        if (activeLevel != mc.level) { ACTIVE.clear(); activeLevel = mc.level; }
        Vec3 axis = finite(direction) && direction.lengthSqr() > 1.0E-8D
                ? direction.normalize() : new Vec3(1.0D, 0.0D, 0.0D);
        if (ACTIVE.size() >= MAX_ACTIVE) ACTIVE.remove(0);
        long tick = mc.level.getGameTime();
        long seed = Double.doubleToLongBits(point.x) ^ Long.rotateLeft(Double.doubleToLongBits(point.y), 21)
                ^ Long.rotateLeft(Double.doubleToLongBits(point.z), 42) ^ tick;
        ACTIVE.add(new Glint(point, axis, tick, motes(axis, seed)));
    }

    private static List<Mote> motes(Vec3 axis, long seed) {
        RandomSource random = RandomSource.create(seed);
        Vec3 side = axis.cross(Math.abs(axis.y) < 0.9D ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
        Vec3 up = side.cross(axis).normalize();
        List<Mote> result = new ArrayList<>(MOTE_COUNT);
        for (int i = 0; i < MOTE_COUNT; i++) {
            double angle = random.nextDouble() * Math.PI * 2.0D;
            Vec3 radial = side.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
            boolean white = i % 4 == 0;
            // Sample the final small blade, with green grains near its edges.
            Vec3 offset = axis.scale((random.nextDouble() - 0.5D) * 0.70D)
                    .add(radial.scale(white ? 0.010D : 0.035D));
            double forward = 0.40D + random.nextDouble() * 0.42D;
            Vec3 velocity = axis.scale(forward)
                    .add(radial.scale(forward * (0.18D + random.nextDouble() * 0.42D)));
            result.add(new Mote(offset, velocity, 0.090F + random.nextFloat() * 0.060F, white));
        }
        return List.copyOf(result);
    }

    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || activeLevel != mc.level) {
            ACTIVE.clear();
            activeLevel = mc.level;
            return;
        }
        long now = mc.level.getGameTime();
        ACTIVE.removeIf(g -> now - g.tick >= LIFE + DISSOLVE_LIFE || now < g.tick);
    }

    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ACTIVE.clear();
        activeLevel = null;
    }

    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES
                || ShaderCompat.isIrisShadowPass() || ShaderCompat.isShaderPackInUse()) return;
        render(WhipWorldRenderSpace.pose(event), event.getCamera(), event.getPartialTick());
    }

    static boolean hasActiveEffects() { return !ACTIVE.isEmpty(); }

    static void render(PoseStack stack, Camera view, float partialTick) {
        if (ACTIVE.isEmpty() || !PossessionDiamondSlashRenderType.ready()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || activeLevel != mc.level) return;
        // Subtract the long game tick before converting to float. Absolute float
        // game time loses partial ticks after a long-running world has aged.
        long tick = mc.level.getGameTime();
        Vec3 camera = view.getPosition();
        PoseStack.Pose pose = stack.last();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        RenderType type = PossessionDiamondSlashRenderType.renderType();
        VertexConsumer consumer = buffers.getBuffer(type);
        for (Glint glint : ACTIVE) {
            if (glint.point.distanceToSqr(camera) <= MAX_DISTANCE_SQR) {
                float age = (float) (tick - glint.tick) + partialTick;
                draw(glint, age, camera, pose, consumer);
                drawMotes(glint, age - LIFE, view, pose, consumer);
            }
        }
        buffers.endBatch(type);
    }

    private static void drawMotes(Glint glint, float age, Camera camera,
                                  PoseStack.Pose pose, VertexConsumer consumer) {
        if (age < 0 || age >= DISSOLVE_LIFE) return;
        float remaining = 1.0F - age / DISSOLVE_LIFE;
        int alpha = Math.round(255.0F * smooth(age / 0.12F) * remaining);
        if (alpha == 0) return;
        var left = camera.getLeftVector();
        var upVector = camera.getUpVector();
        Vec3 right = new Vec3(-left.x(), -left.y(), -left.z());
        Vec3 up = new Vec3(upVector.x(), upVector.y(), upVector.z());
        Vec3 origin = glint.point.add(glint.direction.scale(0.12D));
        double travel = (1.0D - Math.exp(-0.20D * age)) / 0.20D;
        for (Mote mote : glint.motes) {
            Vec3 center = origin.add(mote.offset).add(mote.velocity.scale(travel)).subtract(camera.getPosition());
            // Project velocity onto the view plane: bright droplets visibly
            // streak along the cut instead of hovering as round points.
            Vec3 projected = right.scale(mote.velocity.dot(right)).add(up.scale(mote.velocity.dot(up)));
            Vec3 streak = projected.lengthSqr() > 1.0E-8D ? projected.normalize() : right;
            Vec3 across = right.scale(-streak.dot(up)).add(up.scale(streak.dot(right)));
            Vec3 x = streak.scale(mote.size * 2.2D), y = across.scale(mote.size * 0.65D);
            int r = mote.white ? 255 : 8, g = 255, b = mote.white ? 255 : 38;
            // UV x=2..3 selects the radial grain branch of the same shader.
            writeMote(consumer, pose, center.subtract(x).subtract(y), 2, 0, r, g, b, alpha);
            writeMote(consumer, pose, center.add(x).subtract(y), 3, 0, r, g, b, alpha);
            writeMote(consumer, pose, center.add(x).add(y), 3, 1, r, g, b, alpha);
            writeMote(consumer, pose, center.subtract(x).add(y), 2, 1, r, g, b, alpha);
        }
    }

    private static void writeMote(VertexConsumer v, PoseStack.Pose pose, Vec3 p,
                                  float u, float vv, int r, int g, int b, int alpha) {
        v.vertex(pose.pose(), (float) p.x, (float) p.y, (float) p.z)
                .uv(u, vv).color(r, g, b, alpha).endVertex();
    }

    private static void draw(Glint glint, float age, Vec3 camera,
                             PoseStack.Pose pose, VertexConsumer consumer) {
        if (age < 0.0F || age >= LIFE) return;
        float t = age / LIFE;
        // Mirror the growth and shrink about the exact lifetime midpoint.
        // Both dimensions use ONE scale, starting/ending at zero, so this is
        // visibly a small -> large -> small glint, not a light fading away.
        float envelope = smooth(1.0F - Math.abs(2.0F * t - 1.0F));
        float fade = smooth(Math.min(t, 1.0F - t) / 0.08F);
        if (fade <= 0.001F) return;

        Vec3 axis = glint.direction;
        Vec3 toCamera = camera.subtract(glint.point);
        Vec3 width = axis.cross(toCamera);
        if (width.lengthSqr() < 1.0E-8D) width = axis.cross(new Vec3(0.0D, 1.0D, 0.0D));
        if (width.lengthSqr() < 1.0E-8D) width = axis.cross(new Vec3(1.0D, 0.0D, 0.0D));
        width = width.normalize();

        float halfLength = 1.60F * envelope;
        float halfWidth = 0.085F * envelope;
        float remaining = 1.0F - t;
        float motion = 1.0F - remaining * remaining * remaining;
        Vec3 center = glint.point.add(axis.scale(Mth.lerp(motion, -3.05F, 0.12F)));
        Vec3 along = axis.scale(halfLength * QUAD_LENGTH);
        Vec3 across = width.scale(halfWidth * QUAD_WIDTH);
        int alpha = Mth.clamp(Math.round(fade * 255.0F), 0, 255);

        // Exactly one quad: taper, white-hot core, halo and optical streak
        // are generated by the fragment shader. No sprite or trail mesh.
        write(consumer, pose, center.subtract(along).subtract(across).subtract(camera), 0, 0, alpha);
        write(consumer, pose, center.add(along).subtract(across).subtract(camera), 1, 0, alpha);
        write(consumer, pose, center.add(along).add(across).subtract(camera), 1, 1, alpha);
        write(consumer, pose, center.subtract(along).add(across).subtract(camera), 0, 1, alpha);
    }

    private static void write(VertexConsumer v, PoseStack.Pose pose, Vec3 p,
                              float u, float vv, int alpha) {
        v.vertex(pose.pose(), (float) p.x, (float) p.y, (float) p.z)
                .uv(u, vv).color(255, 255, 255, alpha).endVertex();
    }

    private static boolean finite(Vec3 v) {
        return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }

    private static float smooth(float v) {
        v = Mth.clamp(v, 0.0F, 1.0F);
        return v * v * (3.0F - 2.0F * v);
    }
}

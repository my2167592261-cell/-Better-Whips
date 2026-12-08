package com.betterwhips.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Two thick opposed arcs with clean flat ends; drawn without depth testing through walls and mobs. */
public final class PossessionMarkVisuals {
    private record Key(UUID owner, int entityId) {}
    private static final class Mark {
        final long firstSeen;
        long until;
        boolean omen;
        boolean darkEnergy;
        double angle;
        double lastAngleTime;
        double speedUpUntil;

        Mark(long now, int ticks, boolean omen, boolean darkEnergy) {
            firstSeen = now;
            until = now + ticks;
            this.omen = omen;
            this.darkEnergy = darkEnergy;
            lastAngleTime = now;
        }

        // Integrate speed over time rather than multiplying the entire elapsed
        // angle by eight, which would produce a sudden jump on every hit.
        void advance(double now) {
            if (now <= lastAngleTime) return;
            double fastTicks = Math.max(0.0D,
                    Math.min(now, speedUpUntil) - lastAngleTime);
            angle += (2.0D * Math.PI / 80.0D)
                    * (now - lastAngleTime + fastTicks * 7.0D);
            lastAngleTime = now;
        }
    }
    private static final Map<Key, Mark> ACTIVE = new HashMap<>();
    private static ClientLevel activeLevel;
    private static final double MAX_RENDER_DISTANCE_SQR = 80.0D * 80.0D;
    private static final int ARC_SEGMENTS = 32;

    private PossessionMarkVisuals() {}

    public static void accept(UUID owner, int entityId, int ticks, boolean omen) {
        accept(owner,entityId,ticks,omen,false);
    }

    public static void accept(UUID owner, int entityId, int ticks, boolean omen, boolean darkEnergy) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (activeLevel != mc.level) { ACTIVE.clear(); activeLevel = mc.level; }
        Key key = new Key(owner, entityId);
        if (ticks <= 0) { ACTIVE.remove(key); return; }
        long now = mc.level.getGameTime();
        Mark previous = ACTIVE.get(key);
        if (previous == null) ACTIVE.put(key, new Mark(now, ticks, omen, darkEnergy));
        else {
            previous.until = now + ticks;
            previous.omen = omen;
            previous.darkEnergy = darkEnergy;
        }
    }

    /** Server sends the actual remaining target hurt-immunity ticks on minion contact. */
    public static void trigger(int entityId, int immunityTicks) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || immunityTicks <= 0 || activeLevel != mc.level) return;
        double now = mc.level.getGameTime();
        for (var entry : ACTIVE.entrySet()) {
            if (entry.getKey().entityId() != entityId) continue;
            Mark mark = entry.getValue();
            mark.advance(now);
            mark.speedUpUntil = Math.max(mark.speedUpUntil, now + immunityTicks);
        }
    }

    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (activeLevel != mc.level) { ACTIVE.clear(); activeLevel = mc.level; }
        if (mc.level == null) return;
        long time = mc.level.getGameTime();
        ACTIVE.entrySet().removeIf(entry -> entry.getValue().until <= time
                || !(mc.level.getEntity(entry.getKey().entityId()) instanceof LivingEntity living)
                || !living.isAlive());
    }

    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ACTIVE.clear();
        activeLevel = null;
    }

    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES
                || ShaderCompat.isIrisShadowPass() || ACTIVE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float now = mc.level.getGameTime() + event.getPartialTick();
        Vec3 camera = event.getCamera().getPosition();
        Vec3 right = new Vec3(event.getCamera().getLeftVector().x(),
                event.getCamera().getLeftVector().y(), event.getCamera().getLeftVector().z()).scale(-1.0D);
        Vec3 up = new Vec3(event.getCamera().getUpVector().x(),
                event.getCamera().getUpVector().y(), event.getCamera().getUpVector().z());
        PoseStack.Pose pose = WhipWorldRenderSpace.pose(event).last();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();

        // Multiple owners still share one visible ring: black dark energy,
        // then green unspent omen, then the ordinary white mark.
        Map<Integer, Mark> visible = new HashMap<>();
        for (var entry : ACTIVE.entrySet()) {
            Mark candidate = entry.getValue();
            if (candidate.until <= now) continue;
            int entityId = entry.getKey().entityId();
            Mark existing = visible.get(entityId);
            int priority=candidate.darkEnergy?2:candidate.omen?1:0;
            int previousPriority=existing==null?-1:existing.darkEnergy?2:existing.omen?1:0;
            if (priority>previousPriority
                    || (priority==previousPriority && candidate.until > existing.until))
                visible.put(entityId, candidate);
        }
        if (visible.isEmpty()) return;

        // Explicit NO_DEPTH_TEST is required: do not raytrace or occlude against
        // blocks, mobs, or the marked entity's own model.
        VertexConsumer glow = buffers.getBuffer(RoyalSlimeWhipHitRenderTypes.GLOW_THROUGH_WALLS);
        for (var entry : visible.entrySet()) {
            Entity entity = mc.level.getEntity(entry.getKey());
            if (entity instanceof LivingEntity living && living.isAlive())
                drawMark(glow, pose, camera, right, up, living, entry.getValue(), now,
                        event.getPartialTick(), true);
        }
        buffers.endBatch(RoyalSlimeWhipHitRenderTypes.GLOW_THROUGH_WALLS);
        VertexConsumer core = buffers.getBuffer(RoyalSlimeWhipHitRenderTypes.TRANSLUCENT_THROUGH_WALLS);
        for (var entry : visible.entrySet()) {
            Entity entity = mc.level.getEntity(entry.getKey());
            if (entity instanceof LivingEntity living && living.isAlive())
                drawMark(core, pose, camera, right, up, living, entry.getValue(), now,
                        event.getPartialTick(), false);
        }
        buffers.endBatch(RoyalSlimeWhipHitRenderTypes.TRANSLUCENT_THROUGH_WALLS);
    }

    private static void drawMark(VertexConsumer vc, PoseStack.Pose pose, Vec3 camera,
                                 Vec3 right, Vec3 up, LivingEntity victim,
                                 Mark mark, float now, float partialTick, boolean glow) {
        Vec3 center = new Vec3(Mth.lerp(partialTick, victim.xOld, victim.getX()),
                Mth.lerp(partialTick, victim.yOld, victim.getY()) + victim.getBbHeight() * 0.52D,
                Mth.lerp(partialTick, victim.zOld, victim.getZ()));
        double distanceSq = center.distanceToSqr(camera);
        if (distanceSq > MAX_RENDER_DISTANCE_SQR || distanceSq < 0.01D) return;
        float age = now - mark.firstSeen;
        float fadeIn = Mth.clamp(age / 2.0F, 0.0F, 1.0F);
        float fadeOut = Mth.clamp((mark.until - now) / 7.0F, 0.0F, 1.0F);
        float opacity = Math.min(fadeIn, fadeOut) * (mark.darkEnergy ? 0.85F : 0.65F);
        if (opacity <= 0.0F) return;

        double bodyRadius = Math.max(victim.getBbWidth() * 0.68D, victim.getBbHeight() * 0.31D);
        double radius = Mth.clamp((Math.max(bodyRadius, 0.43D) + Math.sqrt(distanceSq) * 0.006D)
                * 0.78D, 0.35D, 1.80D);
        mark.advance(now);
        double phase = mark.angle; // 8x speed only while hurt-immunity ticks remain
        // Two separated 155-degree brush strokes with clean flat ends. Their gaps
        // remain on opposite diagonals throughout rotation, matching the reference.
        for (int stroke = 0; stroke < 2; stroke++) {
            double start = phase + Math.toRadians(14.0D) + stroke * Math.PI;
            drawArc(vc, pose, camera, center, right, up, radius, start,
                    Math.toRadians(155.0D), glow, opacity, mark.omen,mark.darkEnergy);
        }
    }

    private static void drawArc(VertexConsumer vc, PoseStack.Pose pose, Vec3 camera,
                                Vec3 center, Vec3 right, Vec3 up, double radius,
                                double start, double sweep, boolean glow, float opacity, boolean omen,
                                boolean darkEnergy) {
        if(glow && darkEnergy)return;
        double halfWidth = radius * (glow ? 0.137D : 0.108D);
        int r = darkEnergy ? 0 : omen ? (glow ? 34 : 80) : 255;
        int g = darkEnergy ? 0 : omen ? 245 : 255;
        int b = darkEnergy ? 0 : omen ? (glow ? 63 : 105) : 255;
        int alpha = Math.round((glow ? 27.0F : darkEnergy ? 255.0F : 210.0F) * opacity);
        for (int i = 0; i < ARC_SEGMENTS; i++) {
            double a0 = start + sweep * i / ARC_SEGMENTS;
            double a1 = start + sweep * (i + 1) / ARC_SEGMENTS;
            Vec3 p0 = point(center, right, up, a0, radius - halfWidth).subtract(camera);
            Vec3 p1 = point(center, right, up, a0, radius + halfWidth).subtract(camera);
            Vec3 p2 = point(center, right, up, a1, radius + halfWidth).subtract(camera);
            Vec3 p3 = point(center, right, up, a1, radius - halfWidth).subtract(camera);
            quad(vc, pose, p0, p1, p2, p3, r, g, b, alpha);
        }
    }

    private static Vec3 point(Vec3 center, Vec3 right, Vec3 up, double angle, double radius) {
        return center.add(right.scale(Math.cos(angle) * radius)).add(up.scale(Math.sin(angle) * radius));
    }

    private static void quad(VertexConsumer vc, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                             int r, int g, int blue, int alpha) {
        vertex(vc, pose, a, 0, 0, r, g, blue, alpha);
        vertex(vc, pose, b, 1, 0, r, g, blue, alpha);
        vertex(vc, pose, c, 1, 1, r, g, blue, alpha);
        vertex(vc, pose, d, 0, 1, r, g, blue, alpha);
    }

    private static void vertex(VertexConsumer vc, PoseStack.Pose pose, Vec3 point,
                               float u, float v, int red, int green, int blue, int alpha) {
        vc.vertex(pose.pose(), (float) point.x, (float) point.y, (float) point.z)
                .uv(u, v).color(red, green, blue, Mth.clamp(alpha, 0, 255)).endVertex();
    }
}

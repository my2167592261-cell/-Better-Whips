package com.betterwhips.client;

import com.betterwhips.registry.ModParticles;
import com.betterwhips.terraria.DarkHarvestReapMotion;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/** Atlas-batched 3x trail glyphs and six 4x glyphs per serial harvest head. */
public final class DarkHarvestParticles {
    private static SpriteSet reapingSprites;
    private static final int GROUP_COUNT = 6;
    private static final float TRACKING_QUAD_SIZE = 0.1125F * 1.15F * 4.0F;
    private static final double GROUP_JITTER = 0.04D;
    // GIF alpha bounds: 20/22 long, at most 16/22 wide. Including jitter,
    // (5 gaps + visible length) / visible width is approximately 2:1.
    private static final double TRACKING_SPACING =
            (2.0D * (TRACKING_QUAD_SIZE * 2.0D * 16.0D / 22.0D + GROUP_JITTER * 2.0D)
                    - TRACKING_QUAD_SIZE * 2.0D * 20.0D / 22.0D) / (GROUP_COUNT - 1);
    private static final Map<Integer, TrackingGroup> TRACKING = new HashMap<>();
    private static ClientLevel activeLevel;

    private DarkHarvestParticles() {}

    public static void registerProviders(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(ModParticles.DARK_HARVEST_SPARK.get(), sprites ->
                (type, level, x, y, z, vx, vy, vz) ->
                        new DarkParticle(level, x, y, z, sprites, false));
        event.registerSpriteSet(ModParticles.DARK_HARVEST_REAPING.get(), sprites -> {
            reapingSprites = sprites;
            return (type, level, x, y, z, vx, vy, vz) ->
                    new DarkParticle(level, x, y, z, sprites, true);
        });
    }

    public static Vec3 randomOffset(RandomSource random, double radius) {
        double z = random.nextDouble() * 2.0D - 1.0D;
        double angle = random.nextDouble() * Math.PI * 2.0D;
        double planar = Math.sqrt(Math.max(0.0D, 1.0D - z * z));
        double length = radius * Math.cbrt(random.nextDouble());
        return new Vec3(planar * Math.cos(angle) * length, z * length,
                planar * Math.sin(angle) * length);
    }

    public static boolean spark(Vec3 position, boolean purple) {
        Particle particle = Minecraft.getInstance().particleEngine.createParticle(
                ModParticles.DARK_HARVEST_SPARK.get(), position.x, position.y, position.z, 0, 0, 0);
        if (particle == null) return false;
        tint(particle, purple);
        return true;
    }

    public static void reaping(Vec3 position) {
        Minecraft.getInstance().particleEngine.createParticle(ModParticles.DARK_HARVEST_REAPING.get(),
                position.x, position.y, position.z, 0, 0, 0);
    }

    /** A repeated id retargets one head; impacts release its six glyphs. */
    public static void reap(int id, int targetId, Vec3 from, Vec3 to, long seed) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || reapingSprites == null) return;
        if (activeLevel != level) clear(level);
        if (targetId == DarkHarvestReapMotion.WHIP_HIT_EVENT) {
            Vec3 direction = to.subtract(from);
            if (direction.lengthSqr() < 1.0E-8D) direction = new Vec3(1, 0, 0);
            TrackingGroup burst = new TrackingGroup(from, direction.normalize());
            spawnTrackingGroup(level, burst, seed);
            burst.burst(from);
            return;
        }
        if (targetId == DarkHarvestReapMotion.IMPACT_EVENT) {
            TrackingGroup group = TRACKING.remove(id);
            if (group == null) {
                group = new TrackingGroup(to, new Vec3(1, 0, 0));
                spawnTrackingGroup(level, group, seed);
            }
            group.burst(to);
            return;
        }
        if (targetId < 0) {
            TrackingGroup group = TRACKING.remove(id);
            if (group != null) group.finished = true;
            return;
        }
        TrackingGroup existing = TRACKING.get(id);
        if (existing != null) { existing.retarget(targetId, from, to); return; }
        Vec3 delta = to.subtract(from);
        Vec3 direction = delta.lengthSqr() < 1.0E-8D ? new Vec3(1, 0, 0) : delta.normalize();
        TrackingGroup group = new TrackingGroup(from, direction);
        group.retarget(targetId, from, to);
        TRACKING.put(id, group);
        spawnTrackingGroup(level, group, seed);
    }

    private static void spawnTrackingGroup(ClientLevel level, TrackingGroup group, long seed) {
        RandomSource random = RandomSource.create(seed);
        for (int i = 0; i < GROUP_COUNT; i++) {
            Vec3 offset = i == 0 ? Vec3.ZERO : randomOffset(random, GROUP_JITTER);
            TrackingParticle particle = new TrackingParticle(level, group, i, offset);
            tint(particle, random.nextBoolean());
            Minecraft.getInstance().particleEngine.add(particle);
        }
    }

    public static void onClientTick(TickEvent.ClientTickEvent event) {
        // Advance the shared head before ParticleEngine ticks its six followers.
        if (event.phase != TickEvent.Phase.START) return;
        Minecraft mc = Minecraft.getInstance();
        if (activeLevel != mc.level) clear(mc.level);
        if (mc.level == null || mc.isPaused()) return;
        TRACKING.values().removeIf(group -> {
            if (++group.age > DarkHarvestReapMotion.MAX_CHAIN_TICKS + 10) {
                group.finished = true;
                return true;
            }
            Entity entity = mc.level.getEntity(group.targetId);
            Vec3 target = entity instanceof LivingEntity living && living.isAlive()
                    ? living.getBoundingBox().getCenter() : group.fallback;
            group.hopAge++;
            group.position = DarkHarvestReapMotion.advance(group.position, target);
            group.append(group.position);
            return false;
        });
    }

    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) { clear(null); }

    private static void clear(ClientLevel level) {
        for (TrackingGroup group : TRACKING.values()) group.finished = true;
        TRACKING.clear(); activeLevel = level;
    }

    private static final class TrackingGroup {
        final ArrayList<Vec3> history = new ArrayList<>();
        Vec3 position, fallback;
        int targetId, hopAge, age;
        boolean finished;
        Vec3 burstAt, burstForward;

        TrackingGroup(Vec3 from, Vec3 direction) {
            position = from;
            history.add(from);
            history.add(from.subtract(direction.scale(TRACKING_SPACING * (GROUP_COUNT - 1))));
        }

        void burst(Vec3 center) {
            burstForward = forward(0);
            burstAt = center;
            finished = true;
        }

        void retarget(int targetId, Vec3 from, Vec3 to) {
            this.targetId = targetId; fallback = to; hopAge = 0;
            position = from; append(from);
        }

        void append(Vec3 point) {
            if (history.get(0).distanceToSqr(point) > 1.0E-12D) history.add(0, point);
            while (history.size() > 64) history.remove(history.size() - 1);
        }

        Vec3 point(double distance) {
            if (distance <= 0) return position;
            for (int i = 1; i < history.size(); i++) {
                Vec3 front = history.get(i - 1), back = history.get(i);
                double length = front.distanceTo(back);
                if (length > 1.0E-8D && distance <= length) return front.lerp(back, distance / length);
                distance -= length;
            }
            return history.get(history.size() - 1);
        }

        Vec3 forward(double distance) {
            Vec3 tangent = point(Math.max(0, distance - 0.15D)).subtract(point(distance + 0.15D));
            return tangent.lengthSqr() > 1.0E-10D ? tangent.normalize() : new Vec3(1, 0, 0);
        }
    }

    private static void tint(Particle particle, boolean purple) {
        if (purple) particle.setColor(0.58F, 0.20F, 0.86F);
        else particle.setColor(0.025F, 0.018F, 0.035F);
    }

    private static class DarkParticle extends TextureSheetParticle {
        protected final SpriteSet sprites;
        private final boolean glyph;
        protected final Vec3 departure;
        protected Vec3 direction;

        DarkParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites, boolean glyph) {
            this(level, x, y, z, sprites, glyph, glyph ? 3.0F : 1.0F);
        }

        DarkParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites,
                     boolean glyph, float sizeMultiplier) {
            super(level, x, y, z);
            this.sprites = sprites;
            this.glyph = glyph;
            // Multipliers are relative to the previous GIF size, not cumulative.
            this.quadSize *= 0.75F * (glyph ? 1.15F : 1.0F) * sizeMultiplier;
            this.lifetime = glyph ? 10 : 10 + random.nextInt(3);
            this.hasPhysics = false;
            this.gravity = 0.0F;
            this.departure = randomOffset(random, 1.0D).normalize()
                    .scale(0.045D + random.nextDouble() * 0.045D);
            this.direction = departure;
            this.roll = this.oRoll = random.nextFloat() * (float) (Math.PI * 2.0D);
            tint(this, random.nextBoolean());
            setSpriteFromAge(sprites);
        }

        @Override public ParticleRenderType getRenderType() { return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT; }
        @Override protected int getLightColor(float partialTick) { return 0x00F000F0; }

        @Override public void tick() {
            xo = x; yo = y; zo = z;
            if (++age >= lifetime) { remove(); return; }
            double fade = Mth.clamp((age - 3) / (double) Math.max(1, lifetime - 3), 0, 1);
            double speed = age < 3 ? 0.0D : 0.25D + fade * 1.4D;
            move(departure.x * speed, departure.y * speed, departure.z * speed);
            alpha = (float) ((1.0D - fade) * (1.0D - fade));
            if (glyph) setSprite(sprites.get(Math.min(5, age * 5 / Math.max(1, lifetime - 1)), 5));
            else setSpriteFromAge(sprites);
        }

        @Override public void render(VertexConsumer consumer, Camera camera, float partialTick) {
            if (glyph) {
                var left = camera.getLeftVector();
                var up = camera.getUpVector();
                double screenRight = -(direction.x * left.x() + direction.y * left.y() + direction.z * left.z());
                double screenUp = direction.x * up.x() + direction.y * up.y() + direction.z * up.z();
                if (screenRight * screenRight + screenUp * screenUp > 1.0E-9D)
                    roll = oRoll = (float) -Math.atan2(screenUp, screenRight);
            }
            super.render(consumer, camera, partialTick);
        }
    }

    private static final class TrackingParticle extends DarkParticle {
        final TrackingGroup group;
        final int index;
        final Vec3 offset;
        int fadeAge;
        Vec3 burstVelocity;

        TrackingParticle(ClientLevel level, TrackingGroup group, int index, Vec3 offset) {
            super(level, group.point(index * TRACKING_SPACING).x + offset.x,
                    group.point(index * TRACKING_SPACING).y + offset.y,
                    group.point(index * TRACKING_SPACING).z + offset.z, reapingSprites, true, 4.0F);
            this.group = group; this.index = index; this.offset = offset;
            // Stable size keeps the six-glyph group's aspect ratio predictable.
            quadSize = TRACKING_QUAD_SIZE;
            direction = group.forward(index * TRACKING_SPACING);
            lifetime = DarkHarvestReapMotion.MAX_CHAIN_TICKS + 20;
        }

        @Override public void tick() {
            xo = x; yo = y; zo = z;
            ++age;
            if (group.burstAt != null) {
                if (fadeAge == 0) {
                    Vec3 forward = group.burstForward;
                    Vec3 side = forward.cross(Math.abs(forward.y) < 0.9D
                            ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
                    Vec3 up = side.cross(forward).normalize();
                    // Three opposing pairs spread across the whole sphere.
                    Vec3 axis = switch (index / 2) {
                        case 0 -> forward;
                        case 1 -> side;
                        default -> up;
                    };
                    burstVelocity = axis.scale((index % 2 == 0 ? 1 : -1)
                            * (0.24D + random.nextDouble() * 0.08D));
                    Vec3 start = group.burstAt.add(forward.scale(
                            ((GROUP_COUNT - 1) * 0.5D - index) * TRACKING_SPACING)).add(offset);
                    setPos(start.x, start.y, start.z);
                    xo = x; yo = y; zo = z;
                }
                if (++fadeAge >= 9) { remove(); return; }
                direction = burstVelocity.normalize();
                move(burstVelocity.x, burstVelocity.y, burstVelocity.z);
                burstVelocity = burstVelocity.scale(0.88D);
                alpha = (1.0F - fadeAge / 9.0F) * (1.0F - fadeAge / 9.0F);
            } else if (age >= lifetime || group.finished) {
                if (++fadeAge >= 4) { remove(); return; }
                alpha = (1.0F - fadeAge / 4.0F) * (1.0F - fadeAge / 4.0F);
                move(departure.x * 0.5D, departure.y * 0.5D, departure.z * 0.5D);
            } else {
                Vec3 target = group.point(index * TRACKING_SPACING).add(offset);
                move(target.x - x, target.y - y, target.z - z);
                direction = group.forward(index * TRACKING_SPACING);
                alpha = 1.0F;
            }
            setSprite(sprites.get((age % 10) * 5 / 9, 5));
        }
    }
}

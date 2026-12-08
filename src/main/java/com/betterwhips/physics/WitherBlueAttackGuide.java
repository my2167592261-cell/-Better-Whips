package com.betterwhips.physics;

import com.betterwhips.item.WhipFriendlySupport;
import com.betterwhips.summon.SummonFramework;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Destruction's tip-led sampled path, adapted to the full-length 50-bone Wither lash.
 * The actual Verlet positions/velocities are never reset by this controller. */
public final class WitherBlueAttackGuide {
    public static final double REACH = 150.0D / 16.0D;
    private static final double RELEASE = 0.30D;
    private Vec3[] startOffsets;
    private Vec3[] lastDesired;
    private LivingEntity target;
    private long seed;
    private boolean thrustActive;

    public boolean thrustActive() { return thrustActive; }

    public void begin(Player player, Vec3[] points, Vec3 aim) {
        thrustActive = false;
        Vec3 root = points[0];
        startOffsets = new Vec3[points.length];
        lastDesired = new Vec3[points.length];
        for (int i = 0; i < points.length; i++) startOffsets[i] = points[i].subtract(root);
        seed = player.getUUID().getLeastSignificantBits();
        target = null;
        Vec3 eye = player.getEyePosition();
        Vec3 view = aim.normalize();
        double best = Double.POSITIVE_INFINITY;
        for (LivingEntity candidate : player.level().getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(REACH + 1.0D), e -> e != player && e.isAlive() && e.isPickable() && !e.isSpectator())) {
            Vec3 center = candidate.getBoundingBox().getCenter();
            Vec3 delta = center.subtract(eye);
            double distance = root.distanceToSqr(center);
            if (distance > REACH * REACH || distance >= best || delta.lengthSqr() < 1.0E-8D
                    || delta.normalize().dot(view) < Math.cos(Math.toRadians(15.0D))
                    || !player.hasLineOfSight(candidate) || friendly(player, candidate)) continue;
            best = distance;
            target = candidate;
        }
    }

    private static boolean friendly(Player player, LivingEntity entity) {
        return SummonFramework.isFriendly(player, entity)
                || (player.level() instanceof ServerLevel server
                && WhipFriendlySupport.classify(server, player, entity).friendly());
    }

    public void apply(Player player, Vec3[] points, Vec3[] previous, Vec3 aim,
                      double rawProgress, double dt) {
        if (startOffsets == null) begin(player, points, aim);
        Vec3 root = points[0];
        Vec3[] startNodes = new Vec3[points.length];
        for (int i = 0; i < points.length; i++) startNodes[i] = root.add(startOffsets[i]);
        Vec3 startTip = startNodes[points.length - 1];
        Vec3 endpoint = DestructionWhipAttackPath.crosshairEndpoint(player.getEyePosition(), root, aim, REACH);
        Vec3 targetPoint = target != null && target.isAlive() && !target.isRemoved()
                && target.getBoundingBox().getCenter().distanceToSqr(root) <= REACH * REACH
                ? target.getBoundingBox().getCenter() : null;
        Vec3 launch = startTip.subtract(startNodes[points.length - 2]);
        var leader = DestructionWhipAttackPath.sample(startTip, targetPoint, endpoint, targetPoint != null, seed, launch);
        // A fully extended initial pose can already be at the aim endpoint. In
        // that case the tip must physically draw back before making its thrust.
        double retreatLength = 0.0D;
        if (startTip.distanceToSqr(endpoint) < 1.21D) {
            Vec3 drawBack = startTip.lerp(root, 0.30D);
            var retreat = DestructionWhipAttackPath.sample(startTip, null, drawBack, false, seed, launch);
            var thrust = DestructionWhipAttackPath.sample(drawBack, targetPoint, endpoint,
                    targetPoint != null, seed, endpoint.subtract(drawBack));
            retreatLength = retreat.totalLength();
            leader = DestructionWhipAttackPath.prependPolyline(retreat.positions(), thrust);
        }
        var history = DestructionWhipAttackPath.prependPolyline(startNodes, leader);
        double outward = DestructionWhipAttackPath.outwardProgress(rawProgress, RELEASE);
        // Ease at the ends, retaining the actual momentum through acceleration, not pose assignment.
        double progress = outward * outward * (3.0D - 2.0D * outward);
        double traveled = leader.lengthAtProgress(progress);
        thrustActive = rawProgress > 0.0D && rawProgress <= RELEASE
                && traveled > retreatLength + 1.0E-6D;
        double tipCoordinate = history.cumulative()[points.length - 1] + traveled;
        double envelope = Math.min(1.0D, Math.max(0.0D, outward * 9.0D));
        for (int i = 1; i < points.length; i++) {
            double taper = i / (double)(points.length - 1);
            double remaining = (1.0D - taper) * REACH;
            Vec3 desired = history.pointAtLength(Math.max(0.0D, tipCoordinate - remaining));
            Vec3 error = desired.subtract(points[i]);
            Vec3 velocity = points[i].subtract(previous[i]).scale(1.0D / dt);
            Vec3 desiredVelocity = lastDesired[i] == null ? velocity : desired.subtract(lastDesired[i]).scale(1.0D / dt);
            lastDesired[i] = desired;
            // Damped spring forces steer the actual whip rather than overwrite its
            // momentum. Limit both the acceleration and the path feed-forward speed.
            if (desiredVelocity.lengthSqr() > 6400.0D) desiredVelocity = desiredVelocity.normalize().scale(80.0D);
            double gain = (700.0D + 2300.0D * taper * taper) * envelope;
            double damping = (18.0D + 24.0D * taper) * envelope;
            Vec3 acceleration = error.scale(gain).add(desiredVelocity.subtract(velocity).scale(damping));
            double cap = (1600.0D + 4400.0D * taper) * envelope;
            if (cap <= 0.0D) continue;
            if (acceleration.lengthSqr() > cap * cap) acceleration = acceleration.normalize().scale(cap);
            // No assignment to previous[]: preserve Verlet momentum when switching forms.
            points[i] = points[i].add(acceleration.scale(dt * dt));
        }
    }
}

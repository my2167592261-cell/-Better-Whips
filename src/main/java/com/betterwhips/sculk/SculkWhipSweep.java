package com.betterwhips.sculk;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** GoldenHeavyWhipCombat swept capsule contact, shared by sculk material links. */
public final class SculkWhipSweep {
    private SculkWhipSweep() {}
    public record SegmentProjectileCollider(int segmentIndex,
                                             Vec3 beforeStart, Vec3 beforeEnd,
                                             Vec3 afterStart, Vec3 afterEnd,
                                             double radius) {
        private static final double[] MATERIAL_SAMPLES = {
                0.0D, 0.125D, 0.25D, 0.375D, 0.50D,
                0.625D, 0.75D, 0.875D, 1.0D
        };

        public double averageMaterialSpeed(double dtSeconds) {
            double dt = Math.max(1.0E-6D, dtSeconds);
            double startSpeed = beforeStart.distanceTo(afterStart) / dt;
            double endSpeed = beforeEnd.distanceTo(afterEnd) / dt;
            return (startSpeed + endSpeed) * 0.5D;
        }

        public ProjectileContact findContact(AABB target) {
            AABB swept = new AABB(beforeStart, beforeEnd)
                    .minmax(new AABB(afterStart, afterEnd))
                    .inflate(radius + 0.006D);
            if (!overlapsInclusive(swept, target)) {
                return null;
            }
            AABB expanded = target.inflate(radius + 0.006D);
            ProjectileContact best = null;

            double beforeEntry = segmentAabbEntry(beforeStart, beforeEnd, expanded);
            if (Double.isFinite(beforeEntry)) {
                Vec3 contact = beforeStart.lerp(beforeEnd, beforeEntry);
                return new ProjectileContact(beforeStart, contact, 0.0D);
            }
            double currentEntry = segmentAabbEntry(afterStart, afterEnd, expanded);
            if (Double.isFinite(currentEntry)) {
                Vec3 contact = afterStart.lerp(afterEnd, currentEntry);
                ProjectileContact current = new ProjectileContact(afterStart, contact, 1.0D);
                if (best == null || current.score < best.score) {
                    best = current;
                }
            }

            for (double sample : MATERIAL_SAMPLES) {
                Vec3 from = beforeStart.lerp(beforeEnd, sample);
                Vec3 to = afterStart.lerp(afterEnd, sample);
                double entry = segmentAabbEntry(from, to, expanded);
                if (!Double.isFinite(entry)) {
                    continue;
                }
                Vec3 contact = from.lerp(to, entry);
                if (entry <= 0.0D) {
                    return new ProjectileContact(from, contact, 0.0D);
                }
                if (best == null || entry < best.score) {
                    best = new ProjectileContact(from, contact, entry);
                }
            }

            double endpointTravel = Math.max(
                    beforeStart.distanceTo(afterStart), beforeEnd.distanceTo(afterEnd));
            double sliceSpacing = Math.max(0.035D, radius * 0.85D);
            int temporalSlices = Mth.clamp((int)Math.ceil(endpointTravel / sliceSpacing), 1, 10);
            for (int slice = 1; slice < temporalSlices; ++slice) {
                double t = slice / (double)temporalSlices;
                if (best != null && best.score <= t) {
                    break;
                }
                Vec3 start = beforeStart.lerp(afterStart, t);
                Vec3 end = beforeEnd.lerp(afterEnd, t);
                double entry = segmentAabbEntry(start, end, expanded);
                if (!Double.isFinite(entry)) {
                    continue;
                }
                Vec3 contact = start.lerp(end, entry);
                if (best == null || t < best.score) {
                    best = new ProjectileContact(start, contact, t);
                }
            }
            return best;
        }
    }

    public record ProjectileContact(Vec3 traceStart, Vec3 contact, double score) {}

    private static boolean overlapsInclusive(AABB a, AABB b) {
        return a.maxX >= b.minX && a.minX <= b.maxX
                && a.maxY >= b.minY && a.minY <= b.maxY
                && a.maxZ >= b.minZ && a.minZ <= b.maxZ;
    }

    private static double segmentAabbEntry(Vec3 start, Vec3 end, AABB box) {
        double[] range = {0.0D, 1.0D};
        Vec3 delta = end.subtract(start);
        if (!clipAxis(start.x, delta.x, box.minX, box.maxX, range)
                || !clipAxis(start.y, delta.y, box.minY, box.maxY, range)
                || !clipAxis(start.z, delta.z, box.minZ, box.maxZ, range)) {
            return Double.NaN;
        }
        return range[0];
    }

    private static boolean clipAxis(double start, double delta, double minimum, double maximum,
                                    double[] range) {
        if (Math.abs(delta) < 1.0E-10D) {
            return start >= minimum && start <= maximum;
        }
        double first = (minimum - start) / delta;
        double second = (maximum - start) / delta;
        if (first > second) {
            double swap = first;
            first = second;
            second = swap;
        }
        range[0] = Math.max(range[0], first);
        range[1] = Math.min(range[1], second);
        return range[0] <= range[1];
    }

}

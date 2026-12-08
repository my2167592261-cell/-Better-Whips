package com.betterwhips.client;

import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Continuous ribbon geometry; input positions track the CENTER of the 2-block body. */
public final class OmenAfterimagePath {
    public static final double BODY_LENGTH = 2.0D;
    public static final double TOTAL_LENGTH = 6.0D;
    public static final double TRAIL_START_OFFSET = BODY_LENGTH * 0.5D;
    public static final double MAX_TRAIL_DISTANCE = TOTAL_LENGTH - TRAIL_START_OFFSET;
    private static final double MAX_SEGMENT = 0.10D;

    public record Section(Vec3 low, Vec3 high, float u) {}

    private OmenAfterimagePath() {}

    /** Oldest -> newest. Trim AFTER smoothing, 5-block center-to-tail arc: 1 block overlaps the body, 4 extend behind it. */
    public static List<Vec3> ribbon(List<Vec3> history) {
        List<Vec3> result = new ArrayList<>();
        if (history.isEmpty()) return result;
        result.add(history.get(history.size() - 1));
        double budget = MAX_TRAIL_DISTANCE;
        for (int i = history.size() - 1; i > 0 && budget > 1.0E-8D; i--) {
            Vec3 recent = history.get(i), older = history.get(i - 1);
            double length = recent.distanceTo(older);
            if (length < 1.0E-8D) continue;
            double take = Math.min(length, budget);
            int steps = Math.max(1, (int) Math.ceil(take / MAX_SEGMENT));
            for (int j = 1; j <= steps; j++) {
                result.add(recent.lerp(older, (take / length) * j / steps));
            }
            budget -= take;
        }
        Collections.reverse(result);
        return result;
    }

    /** One shared edge pair per path point: neighboring quads cannot split. */
    public static List<Section> sections(List<Vec3> path, Vec3 camera, double width, Vec3 headDirection) {
        List<Section> result = new ArrayList<>();
        if (path.size() < 2) return result;
        double total = 0.0D;
        for (int i = 1; i < path.size(); i++) total += path.get(i).distanceTo(path.get(i - 1));
        if (total < 1.0E-8D) return result;
        double walked = 0.0D;
        Vec3 previousSide = null;
        for (int i = 0; i < path.size(); i++) {
            Vec3 center = path.get(i);
            if (i > 0) walked += center.distanceTo(path.get(i - 1));
            Vec3 tangent = i == path.size() - 1 && headDirection != null ? headDirection
                    : path.get(Math.min(path.size() - 1, i + 1))
                            .subtract(path.get(Math.max(0, i - 1)));
            if (tangent.lengthSqr() < 1.0E-10D) tangent = new Vec3(0, 1, 0);
            tangent = tangent.normalize();
            Vec3 side = tangent.cross(camera.subtract(center));
            if (side.lengthSqr() < 1.0E-10D) side = tangent.cross(new Vec3(0, 1, 0));
            if (side.lengthSqr() < 1.0E-10D) side = tangent.cross(new Vec3(1, 0, 0));
            side = side.normalize();
            if (previousSide != null && previousSide.dot(side) < 0.0D) side = side.scale(-1.0D);
            previousSide = side;
            Vec3 offset = side.scale(width * 0.5D);
            result.add(new Section(center.subtract(offset), center.add(offset), (float) (walked / total)));
        }
        return result;
    }
}

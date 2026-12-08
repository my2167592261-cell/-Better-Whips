package com.betterwhips.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayDeque;

public final class WhipWorldRenderSpace {
    private static final ThreadLocal<ArrayDeque<EntityView>> ENTITY_VIEWS = new ThreadLocal<>();

    private WhipWorldRenderSpace() {}

    public static PoseStack pose(RenderLevelStageEvent event) {
        PoseStack supplied = event.getPoseStack();
        return supplied != null ? supplied : new PoseStack();
    }

    public static void beginEntity(Player player, double cameraX, double cameraY, double cameraZ, PoseStack pose) {
        ArrayDeque<EntityView> views = ENTITY_VIEWS.get();
        if (views == null) {
            views = new ArrayDeque<>();
            ENTITY_VIEWS.set(views);
        }
        // Before the dispatcher translates to the entity, this matrix maps camera-relative
        // world coordinates to the same vertex coordinates as the held model.
        views.push(new EntityView(player, new Vec3(cameraX, cameraY, cameraZ), new Matrix4f(pose.last().pose())));
    }

    public static void endEntity() {
        ArrayDeque<EntityView> views = ENTITY_VIEWS.get();
        if (views != null) {
            views.pop();
            if (views.isEmpty()) ENTITY_VIEWS.remove();
        }
    }

    static Capture capture(Player player, Camera camera, boolean firstPerson) {
        if (firstPerson) return new HandView(camera, camera.getPosition());

        ArrayDeque<EntityView> views = ENTITY_VIEWS.get();
        EntityView view = views != null ? views.peek() : null;
        return view != null && view.player == player && !ShaderCompat.isIrisShadowPass() ? view.capture() : null;
    }

    interface Capture {
        Vec3 toWorld(Vec3 vertexPoint);
        Vec3 toVertex(Vec3 worldPoint);
    }

    private static final class EntityView {
        private final Player player;
        private final Vec3 origin;
        private final Matrix4f worldToVertex;
        private WorldView capture;

        private EntityView(Player player, Vec3 origin, Matrix4f worldToVertex) {
            this.player = player;
            this.origin = origin;
            this.worldToVertex = worldToVertex;
        }

        private Capture capture() {
            if (capture == null) {
                float det = worldToVertex.determinant();
                if (!Float.isFinite(det) || Math.abs(det) < 1.0E-8F) return null;
                capture = new WorldView(origin, worldToVertex, new Matrix4f(worldToVertex).invert());
            }
            return capture;
        }
    }

    private record WorldView(Vec3 origin, Matrix4f worldToVertex, Matrix4f vertexToWorld) implements Capture {
        @Override
        public Vec3 toWorld(Vec3 vertexPoint) {
            return origin.add(transform(vertexToWorld, vertexPoint));
        }

        @Override
        public Vec3 toVertex(Vec3 worldPoint) {
            return transform(worldToVertex, worldPoint.subtract(origin));
        }

        private static Vec3 transform(Matrix4f matrix, Vec3 point) {
            Vector3f result = matrix.transformPosition(point.toVector3f());
            return new Vec3(result.x, result.y, result.z);
        }
    }

    private record HandView(Camera camera, Vec3 origin) implements Capture {
        @Override
        public Vec3 toWorld(Vec3 vertexPoint) {
            Vec3 relative = WhipFirstPersonFov.cameraVectorToWorld(vertexPoint, camera);
            return origin.add(WhipFirstPersonFov.removeFromCapturedWorldVector(relative, camera));
        }

        @Override
        public Vec3 toVertex(Vec3 worldPoint) {
            return WhipFirstPersonFov.firstPersonRenderVector(worldPoint.subtract(origin), camera);
        }
    }
}

package com.betterwhips.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.betterwhips.client.mixin.GameRendererFovAccessor;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class WhipFirstPersonFov {
    private static final float VANILLA_HAND_FOV_DEGREES = 70.0F;
    static final float EPSILON = 1.0E-4F;

    private WhipFirstPersonFov() {}

    static float projectionScale() {
        Minecraft minecraft = Minecraft.getInstance();
        double handFov = VANILLA_HAND_FOV_DEGREES;
        double worldFov = minecraft.options == null
                ? VANILLA_HAND_FOV_DEGREES : minecraft.options.fov().get();
        if (minecraft.gameRenderer instanceof GameRendererFovAccessor accessor) {
            Camera camera = minecraft.gameRenderer.getMainCamera();
            float partialTick = minecraft.getFrameTime();
            handFov = accessor.betterWhips$getFov(camera, partialTick, false);
            worldFov = accessor.betterWhips$getFov(camera, partialTick, true);
        }
        double handTan = Math.tan(Math.toRadians(Mth.clamp(handFov, 1.0D, 179.0D) * 0.5D));
        double worldTan = Math.tan(Math.toRadians(Mth.clamp(worldFov, 1.0D, 179.0D) * 0.5D));
        if (!Double.isFinite(worldTan) || Math.abs(worldTan) < 1.0E-8D) {
            return 1.0F;
        }
        return (float) (handTan / worldTan);
    }

    public static void applyToViewModel(PoseStack stack) {
        float scale = projectionScale();
        if (Math.abs(scale - 1.0F) <= EPSILON) {
            return;
        }

        stack.scale(scale, scale, 1.0F);
    }

    static Quaternionf viewToWorldRotation(Camera camera) {
        return new Quaternionf().rotationYXZ(
                -(camera.getYRot() + 180.0F) * Mth.DEG_TO_RAD,
                -camera.getXRot() * Mth.DEG_TO_RAD, 0.0F);
    }

    static Vec3 worldVectorToCamera(Vec3 worldVector, Camera camera) {
        Quaternionf worldToCamera = viewToWorldRotation(camera).conjugate();
        Vector3f view = worldVector.toVector3f();
        view.rotate(worldToCamera);
        return new Vec3(view.x, view.y, view.z);
    }

    static Vec3 cameraVectorToWorld(Vec3 cameraVector, Camera camera) {
        Quaternionf cameraToWorld = viewToWorldRotation(camera);
        Vector3f world = cameraVector.toVector3f();
        world.rotate(cameraToWorld);
        return new Vec3(world.x, world.y, world.z);
    }

    static Vec3 worldVectorToViewModel(Vec3 worldVector, Camera camera) {
        float scale = projectionScale();
        Vector3f view = worldVectorToCamera(worldVector, camera).toVector3f();
        view.x *= scale;
        view.y *= scale;
        return new Vec3(view.x, view.y, view.z);
    }

    static Vec3 firstPersonRenderVector(Vec3 worldVector, Camera camera) {
        var view=WhipWorldRenderSpace.currentItemView();
        return view!=null?view.toVertex(camera.getPosition().add(worldVector)):worldVectorToViewModel(worldVector, camera);
    }

    static Vec3 removeFromCapturedWorldVector(Vec3 compensatedWorldVector, Camera camera) {
        float scale = projectionScale();
        if (Math.abs(scale - 1.0F) <= EPSILON || Math.abs(scale) < 1.0E-6F) {
            return compensatedWorldVector;
        }
        Quaternionf cameraToWorld = viewToWorldRotation(camera);
        Quaternionf worldToCamera = new Quaternionf(cameraToWorld).conjugate();
        Vector3f view = compensatedWorldVector.toVector3f();
        view.rotate(worldToCamera);
        view.x /= scale;
        view.y /= scale;
        view.rotate(cameraToWorld);
        return new Vec3(view.x, view.y, view.z);
    }
}

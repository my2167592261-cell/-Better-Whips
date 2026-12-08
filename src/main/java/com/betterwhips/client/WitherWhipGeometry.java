package com.betterwhips.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class WitherWhipGeometry {
    private static final ThreadLocal<Boolean> ARMOR_PASS = ThreadLocal.withInitial(() -> false);

    static void renderArmor(Runnable draw) {
        boolean previous = ARMOR_PASS.get();
        ARMOR_PASS.set(true);
        try { draw.run(); } finally { ARMOR_PASS.set(previous); }
    }

    static final int SEGMENT_COUNT = 50;
    static final float MODEL_UNIT = 1.0F / 16.0F;
    static final float TEXTURE_SIZE = 256.0F;
    static final float CHAIN_PIVOT_Y = 7.5F * MODEL_UNIT;
    static final float[] AUTHORED_PIVOT_Z = {
            0.0F, -3.0F, -6.0F, -9.0F, -12.0F, -15.0F, -18.0F, -21.0F, -24.0F, -27.0F, -30.0F, -33.0F, -36.0F, -39.0F, -42.0F, -45.0F, -48.0F, -51.0F, -54.0F, -57.0F, -60.0F, -63.0F, -66.0F, -69.0F, -72.0F, -75.0F, -78.0F, -81.0F, -84.0F, -87.0F, -90.0F, -93.0F, -96.0F, -99.0F, -102.0F, -105.0F, -108.0F, -111.0F, -114.0F, -117.0F, -120.0F, -123.0F, -126.0F, -129.0F, -132.0F, -135.0F, -138.0F, -141.0F, -144.0F, -147.0F, -150.0F
    };
    static final float[] REST_LENGTHS = buildRestLengths();

    static final double[] SEGMENT_COLLIDER_RADIUS = {
            0.164062D, 0.195312D, 0.195312D, 0.156250D, 0.156250D, 0.140625D, 0.140625D, 0.117188D, 0.109375D, 0.109375D, 0.101562D, 0.101562D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D, 0.093750D
    };

    private static final String MODEL_RESOURCE =
            "/assets/better_whips/models/entity/wither_whip.bbmodel";
    static final WitherWhipGeometry INSTANCE = load(MODEL_RESOURCE);

    static final WitherWhipGeometry BLUE = load("/assets/better_whips/models/entity/wither_whip_blue.bbmodel");

    static WitherWhipGeometry renderModel(net.minecraft.world.entity.LivingEntity holder) {
        Boolean override = WitherFormPulse.modelOverride();
        if (override != null) return override ? BLUE : INSTANCE;
        return holder instanceof net.minecraft.world.entity.player.Player player
                && com.betterwhips.item.WitherWhipItem.blueForm(player) ? BLUE : INSTANCE;
    }

    private final List<CubeGeometry> handle;
    private final List<List<CubeGeometry>> segments;
    private final List<CubeGeometry> tip;
    private final List<CubeGeometry> head;
    private final boolean blocky;

    private WitherWhipGeometry(List<CubeGeometry> handle,
                              List<List<CubeGeometry>> segments,
                              List<CubeGeometry> tip, List<CubeGeometry> head, boolean blocky) {
        this.handle = handle;
        this.segments = segments;
        this.tip = tip;
        this.head = head;
        this.blocky = blocky;
    }

    void renderHandle(PoseStack stack, VertexConsumer consumer, int light, int overlay) {
        render(handle, false, stack, consumer, light, overlay);
    }

    void renderAuthoredLash(PoseStack stack, VertexConsumer consumer, int light, int overlay,
                            boolean showHead) {
        stack.pushPose();
        stack.translate(0.0F, CHAIN_PIVOT_Y, 0.0F);
        stack.mulPose(Axis.XP.rotationDegrees(90.0F));
        stack.translate(0.0F, -CHAIN_PIVOT_Y, 0.0F);
        for (List<CubeGeometry> segment : segments) {
            render(segment, false, stack, consumer, light, overlay);
        }
        render(tip, false, stack, consumer, light, overlay);
        if (showHead) render(head, false, stack, consumer, light, overlay);
        stack.popPose();
    }

    void renderStoredCoil(PoseStack stack, VertexConsumer consumer, int light, int overlay,
                          boolean showHead) {
        renderAuthoredLash(stack, consumer, light, overlay, showHead);
    }

    void renderDynamicSegment(int index, PoseStack stack, VertexConsumer consumer,
                              int light, int overlay) {
        renderDynamicSegment(index, stack, consumer, light, overlay, 255, 255, 255, 255, true);
    }

    void renderDynamicSegment(int index, PoseStack stack, VertexConsumer consumer,
                              int light, int overlay, int red, int green, int blue, int alpha,
                              boolean showHead) {
        if (index < 0 || index >= segments.size()) {
            return;
        }
        render(segments.get(index), true, stack, consumer, light, overlay,
                red, green, blue, alpha);
        if (index == SEGMENT_COUNT - 1) {
            stack.pushPose();
            stack.translate(0.0D, 0.0D, -REST_LENGTHS[index]);
            render(tip, true, stack, consumer, light, overlay, red, green, blue, alpha);
            if (showHead) render(head, true, stack, consumer, light, overlay, red, green, blue, alpha);
            stack.popPose();
        }
    }

    private void render(List<CubeGeometry> cubes, boolean relative,
                               PoseStack stack, VertexConsumer consumer, int light, int overlay) {
        render(cubes, relative, stack, consumer, light, overlay, 255, 255, 255, 255);
    }

    private void render(List<CubeGeometry> cubes, boolean relative,
                               PoseStack stack, VertexConsumer consumer, int light, int overlay,
                               int red, int green, int blue, int alpha) {
        for (int detailIndex = 0; detailIndex < cubes.size(); ++detailIndex) {
            if (!blocky && !WhipPerformanceTuning.shouldRenderDetailElement(detailIndex, cubes.size())) {
                continue;
            }
            CubeGeometry cube = cubes.get(detailIndex);
            cube.render(relative, stack, consumer, light, overlay, red, green, blue, alpha);
        }
    }

    private static WitherWhipGeometry load(String resource) {
        try (var stream = WitherWhipGeometry.class.getResourceAsStream(resource)) {
            if (stream == null) {
                throw new IllegalStateException("Missing Wither Whip model: " + resource);
            }
            JsonObject root = JsonParser.parseReader(
                    new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();

            Map<String, GroupInfo> groups = new HashMap<>();
            for (JsonElement raw : root.getAsJsonArray("groups")) {
                JsonObject group = raw.getAsJsonObject();
                String name = group.get("name").getAsString();
                float[] origin = vec(group.getAsJsonArray("origin"));
                float[] rotation = group.has("rotation")
                        ? vec(group.getAsJsonArray("rotation"))
                        : new float[]{0.0F, 0.0F, 0.0F};
                groups.put(group.get("uuid").getAsString(),
                        new GroupInfo(name, origin, rotation));
            }
            validateAuthoredBones(groups);

            Map<String, GroupInfo> elementGroups = new HashMap<>();
            for (JsonElement node : root.getAsJsonArray("outliner")) {
                mapOutliner(node, null, groups, elementGroups);
            }

            List<CubeGeometry> handle = new ArrayList<>();
            List<CubeGeometry> tip = new ArrayList<>();
            List<CubeGeometry> head = new ArrayList<>();
            List<List<CubeGeometry>> segments = new ArrayList<>(SEGMENT_COUNT);
            for (int i = 0; i < SEGMENT_COUNT; ++i) {
                segments.add(new ArrayList<>());
            }

            for (JsonElement raw : root.getAsJsonArray("elements")) {
                JsonObject element = raw.getAsJsonObject();
                if (!"cube".equals(element.get("type").getAsString())) {
                    continue;
                }
                GroupInfo group = elementGroups.get(element.get("uuid").getAsString());
                if (group == null) {
                    continue;
                }
                CubeGeometry cube = readCube(element, group.origin);
                if ("handle".equals(group.name)) {
                    handle.add(cube);
                    continue;
                }
                if ("whip_tip".equals(group.name)) {
                    if ("Wither boss central head".equals(element.get("name").getAsString())) head.add(cube);
                    else tip.add(cube);
                    continue;
                }
                int index = segmentIndex(group.name);
                if (index >= 0) {
                    segments.get(index).add(cube);
                }
            }

            if (handle.isEmpty()) {
                throw new IllegalStateException("Blockbench handle bone has no cubes");
            }
            if (head.isEmpty()) {
                throw new IllegalStateException("Blockbench terminal skull cube is missing");
            }
            if (tip.isEmpty()) {
                throw new IllegalStateException("Blockbench terminal tip bone has no cubes");
            }
            for (int i = 0; i < SEGMENT_COUNT; ++i) {
                if (segments.get(i).isEmpty()) {
                    throw new IllegalStateException("Blockbench lash bone " + i + " has no cubes");
                }
            }

            List<List<CubeGeometry>> immutableSegments = new ArrayList<>(SEGMENT_COUNT);
            for (List<CubeGeometry> segment : segments) {
                immutableSegments.add(List.copyOf(segment));
            }
            return new WitherWhipGeometry(List.copyOf(handle), List.copyOf(immutableSegments), List.copyOf(tip), List.copyOf(head),
                    true);
        } catch (Exception exception) {
            throw new IllegalStateException("Failed to load Wither Whip Blockbench geometry",
                    exception);
        }
    }

    private static void mapOutliner(JsonElement node, GroupInfo inherited,
                                    Map<String, GroupInfo> groups,
                                    Map<String, GroupInfo> elementGroups) {
        if (node.isJsonPrimitive()) {
            if (inherited != null) {
                elementGroups.put(node.getAsString(), inherited);
            }
            return;
        }
        if (!node.isJsonObject()) {
            return;
        }
        JsonObject object = node.getAsJsonObject();
        GroupInfo current = inherited;
        if (object.has("uuid")) {
            GroupInfo own = groups.get(object.get("uuid").getAsString());
            if (own != null) {
                current = own;
            }
        }
        if (object.has("children")) {
            for (JsonElement child : object.getAsJsonArray("children")) {
                mapOutliner(child, current, groups, elementGroups);
            }
        }
    }

    private static int segmentIndex(String name) {
        if (!name.startsWith("whip_segment_")) {
            return -1;
        }
        try {
            int authored = Integer.parseInt(name.substring("whip_segment_".length()));
            return authored >= 1 && authored <= SEGMENT_COUNT ? authored - 1 : -1;
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private static void validateAuthoredBones(Map<String, GroupInfo> groups) {
        GroupInfo chain = findGroup(groups, "whip_chain");
        requireVector(chain.origin, 0.0F, 7.5F, 0.0F, "whip_chain pivot");
        requireVector(chain.rotation, 90.0F, 0.0F, 0.0F, "whip_chain rotation");

        for (int i = 0; i < SEGMENT_COUNT; ++i) {
            String name = String.format(java.util.Locale.ROOT, "whip_segment_%02d", i + 1);
            GroupInfo group = findGroup(groups, name);
            requireVector(group.origin, 0.0F, 7.5F, AUTHORED_PIVOT_Z[i], name + " pivot");
        }
        GroupInfo tipGroup = findGroup(groups, "whip_tip");
        requireVector(tipGroup.origin, 0.0F, 7.5F, AUTHORED_PIVOT_Z[SEGMENT_COUNT], "whip_tip pivot");
    }

    private static GroupInfo findGroup(Map<String, GroupInfo> groups, String name) {
        for (GroupInfo group : groups.values()) {
            if (name.equals(group.name)) {
                return group;
            }
        }
        throw new IllegalStateException("Missing Blockbench bone " + name);
    }

    private static void requireVector(float[] value, float x, float y, float z, String label) {
        if (Math.abs(value[0] - x) > 1.0E-4F
                || Math.abs(value[1] - y) > 1.0E-4F
                || Math.abs(value[2] - z) > 1.0E-4F) {
            throw new IllegalStateException(label + " changed: [" + value[0] + ", "
                    + value[1] + ", " + value[2] + "]");
        }
    }

    private static CubeGeometry readCube(JsonObject element, float[] pivot) {
        List<FaceGeometry> faces = new ArrayList<>();
        for (WhipBlockbenchCube.McQuad quad : WhipBlockbenchCube.readMc(element, pivot, 1024.0F, 512.0F)) {
            VertexData[] absolute = new VertexData[4];
            VertexData[] relative = new VertexData[4];
            for (int i = 0; i < 4; i++) {
                float[] p = quad.corners()[i];
                float[] uv = quad.uv()[i];
                relative[i] = new VertexData(p[0], p[1], p[2], uv[0], uv[1]);
                absolute[i] = new VertexData(p[0] + pivot[0] * MODEL_UNIT, p[1] + pivot[1] * MODEL_UNIT,
                        p[2] + pivot[2] * MODEL_UNIT, uv[0], uv[1]);
            }
            faces.add(new FaceGeometry(absolute, relative, quad.nx(), quad.ny(), quad.nz()));
        }
        return new CubeGeometry(List.copyOf(faces));
    }

    private static FaceGeometry cubeFace(String side, float[] a, float[] b,
                                         float[] pivot, float[] elementOrigin,
                                         float[] elementRotation, float[] uv) {
        float x0 = a[0] * MODEL_UNIT;
        float y0 = a[1] * MODEL_UNIT;
        float z0 = a[2] * MODEL_UNIT;
        float x1 = b[0] * MODEL_UNIT;
        float y1 = b[1] * MODEL_UNIT;
        float z1 = b[2] * MODEL_UNIT;
        float[][] points;
        switch (side) {
            case "north" -> points = new float[][]{
                    {x1, y0, z0}, {x0, y0, z0}, {x0, y1, z0}, {x1, y1, z0}};
            case "south" -> points = new float[][]{
                    {x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}};
            case "west" -> points = new float[][]{
                    {x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}, {x0, y1, z0}};
            case "east" -> points = new float[][]{
                    {x1, y0, z1}, {x1, y0, z0}, {x1, y1, z0}, {x1, y1, z1}};
            case "up" -> points = new float[][]{
                    {x0, y1, z1}, {x1, y1, z1}, {x1, y1, z0}, {x0, y1, z0}};
            case "down" -> points = new float[][]{
                    {x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1}};
            default -> throw new IllegalArgumentException("Unknown cube face " + side);
        }

        if (hasRotation(elementRotation)) {
            for (float[] point : points) {
                rotatePointAroundOrigin(point, elementOrigin, elementRotation);
            }
        }

        float u0 = uv[0] / TEXTURE_SIZE;
        float v0 = uv[1] / TEXTURE_SIZE;
        float u1 = uv[2] / TEXTURE_SIZE;
        float v1 = uv[3] / TEXTURE_SIZE;
        VertexData[] absolute = new VertexData[4];
        VertexData[] relative = new VertexData[4];
        for (int i = 0; i < 4; ++i) {
            float u = i == 0 || i == 3 ? u1 : u0;
            float v = i < 2 ? v1 : v0;
            absolute[i] = new VertexData(points[i][0], points[i][1], points[i][2], u, v);
            relative[i] = new VertexData(
                    points[i][0] - pivot[0] * MODEL_UNIT,
                    points[i][1] - pivot[1] * MODEL_UNIT,
                    points[i][2] - pivot[2] * MODEL_UNIT,
                    u, v);
        }
        Vector3f absoluteNormal = normal(absolute[0], absolute[1], absolute[2]);
        return new FaceGeometry(absolute, relative,
                absoluteNormal.x, absoluteNormal.y, absoluteNormal.z);
    }

    private static boolean hasRotation(float[] rotation) {
        return Math.abs(rotation[0]) > 1.0E-5F
                || Math.abs(rotation[1]) > 1.0E-5F
                || Math.abs(rotation[2]) > 1.0E-5F;
    }

    private static void rotatePointAroundOrigin(float[] point, float[] origin,
                                                float[] rotationDegrees) {
        float ox = origin[0] * MODEL_UNIT;
        float oy = origin[1] * MODEL_UNIT;
        float oz = origin[2] * MODEL_UNIT;
        Vector3f local = new Vector3f(point[0] - ox, point[1] - oy, point[2] - oz);
        Quaternionf rotation = new Quaternionf().rotationXYZ(
                (float) Math.toRadians(rotationDegrees[0]),
                (float) Math.toRadians(rotationDegrees[1]),
                (float) Math.toRadians(rotationDegrees[2]));
        rotation.transform(local);
        point[0] = local.x + ox;
        point[1] = local.y + oy;
        point[2] = local.z + oz;
    }

    private static Vector3f normal(VertexData a, VertexData b, VertexData c) {
        Vector3f edgeA = new Vector3f(b.x - a.x, b.y - a.y, b.z - a.z);
        Vector3f edgeB = new Vector3f(c.x - a.x, c.y - a.y, c.z - a.z);
        Vector3f normal = edgeA.cross(edgeB);
        return normal.lengthSquared() < 1.0E-8F
                ? new Vector3f(0.0F, 1.0F, 0.0F)
                : normal.normalize();
    }

    private static float[] vec(JsonArray array) {
        return new float[]{array.get(0).getAsFloat(), array.get(1).getAsFloat(),
                array.get(2).getAsFloat()};
    }

    private static float[] uvRect(JsonArray array) {
        return new float[]{array.get(0).getAsFloat(), array.get(1).getAsFloat(),
                array.get(2).getAsFloat(), array.get(3).getAsFloat()};
    }

    private static float[] buildRestLengths() {
        float[] result = new float[SEGMENT_COUNT];
        for (int i = 0; i < SEGMENT_COUNT; ++i) {
            result[i] = Math.abs(AUTHORED_PIVOT_Z[i + 1] - AUTHORED_PIVOT_Z[i]) * MODEL_UNIT;
        }
        return result;
    }

    private record GroupInfo(String name, float[] origin, float[] rotation) {}

    private record CubeGeometry(List<FaceGeometry> faces) {
        void render(boolean relative, PoseStack stack, VertexConsumer consumer,
                    int light, int overlay) {
            render(relative, stack, consumer, light, overlay, 255, 255, 255, 255);
        }

        void render(boolean relative, PoseStack stack, VertexConsumer consumer,
                    int light, int overlay, int red, int green, int blue, int alpha) {
            for (FaceGeometry face : faces) {
                face.render(relative, stack, consumer, light, overlay, red, green, blue, alpha);
            }
        }
    }

    private record FaceGeometry(VertexData[] absolute, VertexData[] relative,
                                float nx, float ny, float nz) {
        void render(boolean useRelative, PoseStack stack, VertexConsumer consumer,
                    int light, int overlay, int red, int green, int blue, int alpha) {
            PoseStack.Pose pose = stack.last();
            VertexData[] vertices = useRelative ? relative : absolute;
            boolean armor = ARMOR_PASS.get();
            float inflate = armor ? 0.018F : 0.0F;
            for (VertexData vertex : vertices) {
                consumer.vertex(pose.pose(), vertex.x + nx * inflate,
                                vertex.y + ny * inflate, vertex.z + nz * inflate)
                        .color(armor ? 128 : red, armor ? 128 : green, armor ? 128 : blue, alpha)
                        .uv(armor ? vertex.u * 4.0F : vertex.u, armor ? vertex.v * 4.0F : vertex.v)
                        .overlayCoords(overlay)
                        .uv2(light)
                        .normal(pose.normal(), nx, ny, nz).endVertex();
            }
        }
    }

    private record VertexData(float x, float y, float z, float u, float v) {}
}

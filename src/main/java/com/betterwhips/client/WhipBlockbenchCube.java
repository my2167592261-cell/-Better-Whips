package com.betterwhips.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/** Decodes unrotated Blockbench cuboids for the two renderers that also accept authored meshes. */
final class WhipBlockbenchCube {
    record Quad(float[][] corners, float[] uv, int texture, float nx, float ny, float nz) {}

    private WhipBlockbenchCube() {}

    static List<Quad> read(JsonObject element, float[] pivot, float textureWidth, float textureHeight) {
        JsonArray lower = element.getAsJsonArray("from");
        JsonArray upper = element.getAsJsonArray("to");
        float x0 = (lower.get(0).getAsFloat() - pivot[0]) / 16.0F;
        float y0 = (lower.get(1).getAsFloat() - pivot[1]) / 16.0F;
        float z0 = (lower.get(2).getAsFloat() - pivot[2]) / 16.0F;
        float x1 = (upper.get(0).getAsFloat() - pivot[0]) / 16.0F;
        float y1 = (upper.get(1).getAsFloat() - pivot[1]) / 16.0F;
        float z1 = (upper.get(2).getAsFloat() - pivot[2]) / 16.0F;
        List<Quad> quads = new ArrayList<>(6);
        for (var entry : element.getAsJsonObject("faces").entrySet()) {
            JsonObject face = entry.getValue().getAsJsonObject();
            if (!face.has("uv") || !face.has("texture") || face.get("texture").isJsonNull()) {
                continue;
            }
            JsonArray rect = face.getAsJsonArray("uv");
            float[] uv = {rect.get(0).getAsFloat() / textureWidth, rect.get(1).getAsFloat() / textureHeight,
                    rect.get(2).getAsFloat() / textureWidth, rect.get(3).getAsFloat() / textureHeight};
            int texture = face.get("texture").getAsInt();
            Quad quad = switch (entry.getKey()) {
                case "north" -> new Quad(new float[][] {
                        {x1,y0,z0},{x0,y0,z0},{x0,y1,z0},{x1,y1,z0}}, uv, texture, 0, 0, -1);
                case "south" -> new Quad(new float[][] {
                        {x0,y0,z1},{x1,y0,z1},{x1,y1,z1},{x0,y1,z1}}, uv, texture, 0, 0, 1);
                case "west" -> new Quad(new float[][] {
                        {x0,y0,z0},{x0,y0,z1},{x0,y1,z1},{x0,y1,z0}}, uv, texture, -1, 0, 0);
                case "east" -> new Quad(new float[][] {
                        {x1,y0,z1},{x1,y0,z0},{x1,y1,z0},{x1,y1,z1}}, uv, texture, 1, 0, 0);
                case "up" -> new Quad(new float[][] {
                        {x0,y1,z1},{x1,y1,z1},{x1,y1,z0},{x0,y1,z0}}, uv, texture, 0, 1, 0);
                case "down" -> new Quad(new float[][] {
                        {x0,y0,z0},{x1,y0,z0},{x1,y0,z1},{x0,y0,z1}}, uv, texture, 0, -1, 0);
                default -> throw new IllegalArgumentException("Unknown cuboid face " + entry.getKey());
            };
            quads.add(quad);
        }
        return quads;
    }
    record McQuad(float[][] corners, float[][] uv, float nx, float ny, float nz) {}

    static List<McQuad> readMc(JsonObject element, float[] pivot, float textureWidth, float textureHeight) {
        List<Quad> source = read(element, new float[3], textureWidth, textureHeight);
        JsonArray origin = element.getAsJsonArray("origin");
        float[] center = new float[3];
        if (origin != null) for (int i = 0; i < 3; i++) center[i] = origin.get(i).getAsFloat() / 16.0F;
        JsonArray angles = element.getAsJsonArray("rotation");
        double x = angles == null ? 0 : Math.toRadians(angles.get(0).getAsDouble());
        double y = angles == null ? 0 : Math.toRadians(angles.get(1).getAsDouble());
        double z = angles == null ? 0 : Math.toRadians(angles.get(2).getAsDouble());
        double cx = Math.cos(x), sx = Math.sin(x), cy = Math.cos(y), sy = Math.sin(y), cz = Math.cos(z), sz = Math.sin(z);
        double[][] matrix = {
                {cz * cy, cz * sy * sx - sz * cx, cz * sy * cx + sz * sx},
                {sz * cy, sz * sy * sx + cz * cx, sz * sy * cx - cz * sx},
                {-sy, cy * sx, cy * cx}
        };
        List<McQuad> result = new ArrayList<>(source.size());
        int index = 0;
        for (var entry : element.getAsJsonObject("faces").entrySet()) {
            JsonObject face = entry.getValue().getAsJsonObject();
            if (!face.has("uv") || !face.has("texture") || face.get("texture").isJsonNull()) continue;
            Quad quad = source.get(index++);
            float[][] points = new float[4][3];
            for (int i = 0; i < 4; i++) {
                float[] point = quad.corners()[i];
                float[] rotated = transform(matrix, point[0] - center[0], point[1] - center[1], point[2] - center[2]);
                for (int j = 0; j < 3; j++) points[i][j] = rotated[j] + center[j] - pivot[j] / 16.0F;
            }
            float[] uv = quad.uv();
            float[][] corners = {{uv[0], uv[3]}, {uv[2], uv[3]}, {uv[2], uv[1]}, {uv[0], uv[1]}};
            int turns = face.has("rotation") ? Math.floorMod(face.get("rotation").getAsInt() / 90, 4) : 0;
            float[][] vertexUv = new float[4][];
            for (int i = 0; i < 4; i++) vertexUv[i] = corners[(i + turns) % 4];
            float[] normal = transform(matrix, quad.nx(), quad.ny(), quad.nz());
            result.add(new McQuad(points, vertexUv, normal[0], normal[1], normal[2]));
        }
        return result;
    }

    private static float[] transform(double[][] m, float x, float y, float z) {
        return new float[]{(float)(m[0][0] * x + m[0][1] * y + m[0][2] * z),
                (float)(m[1][0] * x + m[1][1] * y + m[1][2] * z),
                (float)(m[2][0] * x + m[2][1] * y + m[2][2] * z)};
    }
}

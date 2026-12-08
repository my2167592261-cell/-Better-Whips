package com.betterwhips.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceProvider;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Cached colored geometry for shader packs which replace mod fragment programs.
 * Consumes the SAME blade/ribbon quads, so motion, width and trail length agree.
 * No generated textures, GL state changes, frame-buffer binds or per-frame reads.
 */
final class PossessionShaderpackMesh implements VertexConsumer {
    private record Sample(double u, double v, float r, float g, float b, float a) { }
    private record Cell(Sample a, Sample b, Sample c, Sample d) { }
    private record BeamData(List<Cell> row, List<Cell> halo, List<Cell> body) { }
    private interface Light { float[] at(double u, double v); }

    private static final List<Cell> BLADE = blade();
    private static final List<Cell> WHITE_GRAINS = grain(true);
    private static final List<Cell> GREEN_GRAINS = grain(false);
    private static volatile BeamData beamData = new BeamData(List.of(), List.of(), List.of());
    private final VertexConsumer output;
    private final boolean beam;
    private final double[][] quad = new double[4][9];
    private int vertex;

    private PossessionShaderpackMesh(VertexConsumer output, boolean beam) {
        this.output = output; this.beam = beam;
    }
    static VertexConsumer glint(VertexConsumer output) { return new PossessionShaderpackMesh(output, false); }
    static VertexConsumer beam(VertexConsumer output) { return new PossessionShaderpackMesh(output, true); }

    static void reload(ResourceProvider resources) {
        ResourceLocation texture = new ResourceLocation("better_whips", "textures/effect/possession_omen_bolt.png");
        try (var stream = resources.getResourceOrThrow(texture).open(); NativeImage image = NativeImage.read(stream)) {
            int width = image.getWidth(), height = image.getHeight(), row = Math.min(40, height - 1);
            float[][] pixels = new float[width * height][4];
            for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
                int rgba = image.getPixelRGBA(x, y);
                pixels[y * width + x] = new float[] {(rgba & 255) / 255F,
                        ((rgba >>> 8) & 255) / 255F, ((rgba >>> 16) & 255) / 255F, (rgba >>> 24) / 255F};
            }
            List<Cell> core = new ArrayList<>();
            for (int x = 0; x < width; x++) {
                float[] pixel = pixels[row * width + x];
                core.add(cell(0, x / (double) width, 1, (x + 1D) / width, (u, v) -> pixel));
            }
            float[] center = emission(pixels, width, height, .5D, (row + .5D) / height);
            List<Cell> halo = grid(new double[] {0, 1}, steps(8), (u, v) -> {
                double light = Math.exp(-.5D * square((v - .5D) * 3D / .40D)) * .325D;
                return new float[] {(float)(center[0] * light), (float)(center[1] * light), (float)(center[2] * light), 1};
            });
            List<Cell> body = grid(steps(8), steps(24), (u, v) -> {
                // Local v runs tail -> tip on the original body glow quad.
                double sourceV = 1D - v;
                double factor = Math.exp(-.5D * square((u - .5D) * 3D / .40D)) * (.39D / 4.46D)
                        * smooth(sourceV / .55D) * (1D - smooth((sourceV - .96D) / .04D));
                float[] light = new float[4]; light[3] = 1;
                for (int i = -4; i <= 4; i++) {
                    float[] sample = emission(pixels, width, height, .5D, sourceV + i * .045D);
                    double weight = Math.exp(-.5D * i * i / 3.24D) * factor;
                    for (int c = 0; c < 3; c++) light[c] += (float)(sample[c] * weight);
                }
                return light;
            });
            beamData = new BeamData(List.copyOf(core), halo, body);
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read original Possession projectile pixels for shader-pack rendering", exception);
        }
    }

    @Override public VertexConsumer vertex(double x, double y, double z) {
        quad[vertex][0] = x; quad[vertex][1] = y; quad[vertex][2] = z; return this;
    }
    @Override public VertexConsumer uv(float u, float v) { quad[vertex][3] = u; quad[vertex][4] = v; return this; }
    @Override public VertexConsumer color(int r, int g, int b, int a) {
        quad[vertex][5] = r / 255D; quad[vertex][6] = g / 255D;
        quad[vertex][7] = b / 255D; quad[vertex][8] = a / 255D; return this;
    }
    @Override public VertexConsumer overlayCoords(int u, int v) { return this; }
    @Override public VertexConsumer uv2(int u, int v) { return this; }
    @Override public VertexConsumer normal(float x, float y, float z) { return this; }
    @Override public void defaultColor(int r, int g, int b, int a) { }
    @Override public void unsetDefaultColor() { }
    @Override public void endVertex() {
        if (++vertex < 4) return;
        vertex = 0;
        List<Cell> cells;
        int fadeMode = 0;
        if (!beam) cells = quad[0][3] > 1.5D ? (quad[0][5] > .5D ? WHITE_GRAINS : GREEN_GRAINS) : BLADE;
        else if (quad[0][5] < .5D) cells = beamData.body;
        else if (quad[0][6] < .5D) { cells = beamData.halo; fadeMode = 2; }
        else { cells = beamData.row; fadeMode = 1; }
        for (Cell cell : cells) {
            emit(cell.a, fadeMode); emit(cell.b, fadeMode); emit(cell.c, fadeMode); emit(cell.d, fadeMode);
        }
    }

    private void emit(Sample sample, int fadeMode) {
        double u = sample.u, v = sample.v;
        double alpha = interpolate(8, u, v) * sample.a;
        if (fadeMode != 0) {
            double longitudinal = interpolate(3, u, v);
            alpha *= smooth(longitudinal / .30D) * smooth((1D - longitudinal) / (fadeMode == 1 ? .06D : .12D));
        }
        output.vertex(interpolate(0, u, v), interpolate(1, u, v), interpolate(2, u, v))
                .color(channel(sample.r), channel(sample.g), channel(sample.b), channel(alpha)).endVertex();
    }
    private double interpolate(int component, double u, double v) {
        return (quad[0][component] * (1D - u) + quad[1][component] * u) * (1D - v)
                + (quad[3][component] * (1D - u) + quad[2][component] * u) * v;
    }
    private static int channel(double value) { return (int)Math.round(Math.max(0D, Math.min(1D, value)) * 255D); }
    private static double square(double x) { return x * x; }
    private static double smooth(double x) { x = Math.max(0D, Math.min(1D, x)); return x * x * (3D - 2D * x); }
    private static double[] steps(int count) {
        double[] result = new double[count + 1];
        for (int i = 0; i <= count; i++) result[i] = i / (double)count;
        return result;
    }
    private static Sample sample(double u, double v, Light light) {
        float[] rgba = light.at(u, v); return new Sample(u, v, rgba[0], rgba[1], rgba[2], rgba[3]);
    }
    private static Cell cell(double u0, double v0, double u1, double v1, Light light) {
        return new Cell(sample(u0, v0, light), sample(u1, v0, light), sample(u1, v1, light), sample(u0, v1, light));
    }
    private static List<Cell> grid(double[] u, double[] v, Light light) {
        List<Cell> result = new ArrayList<>();
        for (int x = 1; x < u.length; x++) for (int y = 1; y < v.length; y++)
            result.add(cell(u[x - 1], v[y - 1], u[x], v[y], light));
        return List.copyOf(result);
    }

    private static List<Cell> blade() {
        double[] x = {-1.55, -1.2, -1, -.75, -.5, -.25, 0, .25, .5, .75, 1, 1.2, 1.55};
        double[] y = {-9, -5.4, -3, -1.7, -1, -.7, -.35, 0, .35, .7, 1, 1.7, 3, 5.4, 9};
        for (int i = 0; i < x.length; i++) x[i] = (x[i] / 1.55D + 1D) * .5D;
        for (int i = 0; i < y.length; i++) y[i] = (y[i] / 9D + 1D) * .5D;
        return grid(x, y, (u, v) -> {
            double px = (u * 2 - 1) * 1.55D, py = (v * 2 - 1) * 9D, ax = Math.abs(px), ay = Math.abs(py);
            double taper = Math.pow(Math.max(1D - ax, 0), .85D), aa = .025D;
            double tip = 1D - smooth((ax - .96D) / .065D);
            double blade = (1D - smooth((ay - taper + aa) / (2D * aa))) * tip;
            double core = (1D - smooth((ay - taper * .56D + aa) / (taper * .29D + 2D * aa))) * tip;
            double shoulder = Math.exp(-1.9D * square(ay / (.25D + taper * 1.10D))) * Math.exp(-Math.pow(ax / .92D, 6));
            double whiteHalo = Math.exp(-1.7D * (square(px / .86D) + square(py / 1.9D)));
            double mintHalo = Math.exp(-1.8D * (square(px) + square(py / 5.1D)));
            double needle = Math.exp(-square(py / .21D)) * (1D - smooth((ax - .88D) / .52D));
            double padding = (1D - smooth((ax / 1.55D - .86D) / .14D)) * (1D - smooth((ay / 9D - .80D) / .20D));
            return new float[] {
                    (float)Math.min(1D, (.015D * blade * .52D + core + .98D * shoulder * .84D + .83D * whiteHalo * .40D + .012D * mintHalo * .78D + .93D * needle * .42D) * padding),
                    (float)Math.min(1D, (blade * .52D + core + shoulder * .84D + whiteHalo * .40D + mintHalo * .78D + needle * .42D) * padding),
                    (float)Math.min(1D, (.12D * blade * .52D + core + .99D * shoulder * .84D + .88D * whiteHalo * .40D + .16D * mintHalo * .78D + .97D * needle * .42D) * padding), 1};
        });
    }
    private static List<Cell> grain(boolean white) {
        List<Cell> result = new ArrayList<>();
        double[] radius = {0D, .35D, 1D};
        Light light = (u, v) -> {
            double r2 = square(u * 2D - 1D) + square(v * 2D - 1D);
            double halo = Math.exp(-r2 * 4.5D) * (1D - smooth((Math.sqrt(r2) - .7D) / .3D));
            double core = Math.exp(-r2 * 22D) + halo * .40D;
            return new float[] {(float)Math.min(1D, (white ? 1D : 8D / 255D) * core + .012D * halo * .16D),
                    (float)Math.min(1D, core + halo * .16D),
                    (float)Math.min(1D, (white ? 1D : 38D / 255D) * core + .12D * halo * .16D), 1};
        };
        for (int ring = 1; ring < radius.length; ring++) for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4D, b = (i + 1D) * Math.PI / 4D;
            result.add(new Cell(radial(radius[ring - 1], a, light), radial(radius[ring], a, light),
                    radial(radius[ring], b, light), radial(radius[ring - 1], b, light)));
        }
        return List.copyOf(result);
    }
    private static Sample radial(double radius, double angle, Light light) {
        return sample(.5D + Math.cos(angle) * radius * .5D, .5D + Math.sin(angle) * radius * .5D, light);
    }
    private static float[] emission(float[][] pixels, int width, int height, double u, double v) {
        double x = u * width - .5D, y = v * height - .5D;
        int ix = (int)Math.floor(x), iy = (int)Math.floor(y);
        float[] result = new float[3];
        for (int dy = 0; dy < 2; dy++) for (int dx = 0; dx < 2; dx++) {
            int px = ix + dx, py = iy + dy;
            if (px < 0 || py < 0 || px >= width || py >= height) continue;
            float[] pixel = pixels[py * width + px];
            double weight = (dx == 0 ? 1D - x + ix : x - ix) * (dy == 0 ? 1D - y + iy : y - iy) * pixel[3];
            for (int c = 0; c < 3; c++) result[c] += (float)(pixel[c] * weight);
        }
        return result;
    }
}

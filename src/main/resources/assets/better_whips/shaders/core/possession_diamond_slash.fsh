#version 150

uniform vec4 ColorModulator;
in vec2 slashUv;
in vec4 slashColor;
out vec4 fragColor;

float squared(float x) { return x * x; }

void main() {
    if (slashUv.x > 1.5) {
        // Texture-free dissolving grain: soft round core and a green light halo.
        vec2 p = (slashUv - vec2(2.0, 0.0)) * 2.0 - 1.0;
        float r2 = dot(p, p);
        float core = exp(-r2 * 22.0);
        float halo = exp(-r2 * 4.5) * (1.0 - smoothstep(0.70, 1.0, sqrt(r2)));
        vec3 light = slashColor.rgb * (core + halo * 0.40)
                   + vec3(0.012, 1.0, 0.12) * halo * 0.16;
        float alpha = slashColor.a * ColorModulator.a;
        if (max(light.r, max(light.g, light.b)) * alpha < 0.002) discard;
        fragColor = vec4(clamp(light, 0.0, 1.0) * ColorModulator.rgb, alpha);
        return;
    }
    // One moving blade glint, not a crescent or a persistent slash mark.
    // Geometry supplies a symmetric scale pulse; A only softens birth/death.
    vec2 p = (slashUv * 2.0 - 1.0) * vec2(1.55, 9.0);
    float ax = abs(p.x);
    float y = abs(p.y);

    // Mirror-symmetric silhouette, with identical needle points at both ends.
    float taper = pow(max(1.0 - ax, 0.0), 0.85);
    float aa = max(fwidth(p.y), 0.025);
    float tip = 1.0 - smoothstep(0.96, 1.025, ax);
    float blade = (1.0 - smoothstep(taper - aa, taper + aa, y)) * tip;
    float whiteCore = (1.0 - smoothstep(taper * 0.56 - aa,
                                       taper * 0.85 + aa, y)) * tip;

    // A narrow WHITE shoulder keeps the core dazzling, while saturated green
    // takes over outside it. This produces glare without assuming RGB values
    // above 1 survive clamping or automatically trigger shader-pack bloom.
    float shoulder = exp(-1.9 * squared(y / (0.25 + taper * 1.10)))
                   * exp(-pow(ax / 0.92, 6.0));
    float whiteHalo = exp(-1.7 * (squared(p.x / 0.86) + squared(p.y / 1.9)));
    float mintHalo = exp(-1.8 * (squared(p.x) + squared(p.y / 5.1)));
    float needle = exp(-squared(p.y / 0.21))
                 * (1.0 - smoothstep(0.88, 1.40, ax));

    vec3 light = vec3(0.015, 1.0, 0.12) * blade * 0.52;
    light += vec3(1.0) * whiteCore;
    light += vec3(0.98, 1.0, 0.99) * shoulder * 0.84;
    light += vec3(0.83, 1.0, 0.88) * whiteHalo * 0.40;
    light += vec3(0.012, 1.0, 0.16) * mintHalo * 0.78;
    light += vec3(0.93, 1.0, 0.97) * needle * 0.42;

    // Fade the padded quad to zero before its boundary. Additive blending and
    // COLOR_WRITE prevent black rims and invisible depth plates.
    vec2 edge = abs(p) / vec2(1.55, 9.0);
    float paddingFade = (1.0 - smoothstep(0.86, 1.0, edge.x))
                      * (1.0 - smoothstep(0.80, 1.0, edge.y));
    light *= paddingFade;
    float alpha = slashColor.a * ColorModulator.a;
    if (max(light.r, max(light.g, light.b)) * alpha < 0.002) discard;
    fragColor = vec4(clamp(light, 0.0, 1.0) * ColorModulator.rgb, alpha);
}

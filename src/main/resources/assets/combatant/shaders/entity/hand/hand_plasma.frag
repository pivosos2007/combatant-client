#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

layout(location = 0) out vec4 color;

uniform sampler2D u_Src;
uniform sampler2D u_Mask;

layout (std140) uniform HandPlasma {
    vec4 u_Fill;
    vec4 u_Glow;
    vec4 u_Shadow;
    vec4 u_Params0;
    vec4 u_Params1;
    vec4 u_Params2;
    vec4 u_PaletteEnd;
    vec4 u_PaletteOptions;
    vec4 u_PaletteTime;
};

layout(location = 0) in vec2 v_TexCoord;

#include <combatant:shaders/entity/hand/includes/hand_palette.glsl>
#include <combatant:shaders/entity/hand/includes/hand_edge_coverage.glsl>

const mat2 HAND_PLASMA_ROTATE = mat2(0.80, 0.60, -0.60, 0.80);

float handPlasmaHash(vec2 p) {
    p = fract(p * vec2(127.31, 311.73));
    p += dot(p, p + 27.137);
    return fract(p.x * p.y);
}

float handPlasmaValue(vec2 p) {
    vec2 cell = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    float a = handPlasmaHash(cell);
    float b = handPlasmaHash(cell + vec2(1.0, 0.0));
    float c = handPlasmaHash(cell + vec2(0.0, 1.0));
    float d = handPlasmaHash(cell + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float handPlasmaFbm(vec2 p, int octaves) {
    int count = clamp(octaves, 1, 6);
    float sum = 0.0;
    float amplitude = 0.55;
    float weight = 0.0;
    for (int i = 0; i < 6; ++i) {
        if (i >= count) break;
        sum += handPlasmaValue(p) * amplitude;
        weight += amplitude;
        p = HAND_PLASMA_ROTATE * p * 2.03 + vec2(19.1, 7.3);
        amplitude *= 0.52;
    }
    return sum / max(weight, 1.0e-5);
}

float handPlasmaRidges(vec2 p, int octaves) {
    int count = clamp(octaves, 1, 5);
    float sum = 0.0;
    float amplitude = 0.55;
    float weight = 0.0;
    for (int i = 0; i < 5; ++i) {
        if (i >= count) break;
        float ridge = 1.0 - abs(handPlasmaValue(p) * 2.0 - 1.0);
        sum += ridge * ridge * amplitude;
        weight += amplitude;
        p = HAND_PLASMA_ROTATE * p * 2.07 + vec2(11.3, 4.9);
        amplitude *= 0.50;
    }
    return sum / max(weight, 1.0e-5);
}

float handPlasmaEnergy(vec2 point, float time, float swirl, int octaves) {
    vec2 drift = vec2(time * 0.19, -time * 0.14);
    vec2 warp = vec2(
            handPlasmaFbm(point * 0.82 + drift + vec2(1.7, 9.2), octaves),
            handPlasmaFbm(point * 0.74 - drift * 0.63 + vec2(8.3, 2.6), octaves)
    ) - 0.5;
    vec2 flow = point + warp * (1.15 + swirl * 0.85);
    float angle = swirl * 0.40 * sin(time * 0.33 + flow.x * 0.8 + flow.y * 0.6);
    float c = cos(angle);
    float s = sin(angle);
    flow = mat2(c, -s, s, c) * flow;

    float cloud = handPlasmaFbm(flow * 1.35 + vec2(time * 0.07, -time * 0.05), octaves);
    float veins = handPlasmaRidges(flow * 2.25 + vec2(cloud * 1.7, -cloud * 1.3) + drift * 0.6, max(octaves - 1, 2));
    float ribbonPhase = (flow.x * 1.05 + flow.y * 0.62) * 1.8 + cloud * 4.9 - time * 0.95;
    float ribbons = pow(clamp(1.0 - abs(sin(ribbonPhase)), 0.0, 1.0), 4.5);
    return clamp(cloud * 0.26 + veins * 0.84 + ribbons * 0.46, 0.0, 1.0);
}

void main() {
    vec2 uv = v_TexCoord;
    vec3 base = texture(u_Src, uv).rgb;
    float coverage = handMaskCoverage(uv);

    float edgeWidth = max(u_Params0.x, 0.0);
    int quality = clamp(int(u_Params0.y + 0.5), 1, 4);
    int octaves = clamp(int(u_Params0.z + 0.5), 1, 6);
    float time = u_Params0.w;

    vec2 resolution = max(u_Params1.xy, vec2(1.0));
    vec2 texel = 1.0 / resolution;
    float patternScale = max(u_Params1.z, 0.05);
    float contrast = max(u_Params1.w, 0.05);

    float swirl = max(u_Params2.x, 0.0);
    float glowStrength = max(u_Params2.y, 0.0);
    float shadowStrength = max(u_Params2.z, 0.0);
    float edgeStrength = max(u_Params2.w, 0.0);

    float fillOpacity = clamp(u_Fill.a, 0.0, 1.0);
    float glowWeight = u_Glow.a * glowStrength;
    float shadowWeight = u_Shadow.a * shadowStrength;
    bool outerEnabled = edgeWidth > 0.001 && (glowWeight > 0.0001 || shadowWeight > 0.0001);

    float halo = 0.0;
    if (outerEnabled && coverage < 0.75) {
        halo = handMaskOuterHalo(uv, texel, edgeWidth, quality);
        halo *= 1.0 - smoothstep(0.02, 0.75, coverage);
    }
    if (coverage <= 0.001 && halo <= 0.0001) {
        color = vec4(base, 1.0);
        return;
    }

    // The procedural field is screen-space, so halo and body pixels sample the same energy pattern.
    vec2 aspect = vec2(resolution.x / max(resolution.y, 1.0), 1.0);
    vec2 point = (gl_FragCoord.xy * texel - 0.5) * aspect * patternScale;
    float energy = handPlasmaEnergy(point, time, swirl, octaves);
    energy = pow(clamp(energy, 0.0, 1.0), 1.0 / contrast);

    vec3 palette = handPaletteColor(uv, u_PaletteTime.x, u_Fill, u_PaletteEnd, u_PaletteOptions).rgb;
    float core = smoothstep(0.18, 0.90, energy);
    float flare = pow(clamp(energy, 0.0, 1.0), 2.1);
    vec3 accent = mix(palette, u_Glow.rgb, 0.62);
    vec3 body = mix(palette * 0.36, palette, core);
    body = mix(body, accent, clamp(flare * 0.78, 0.0, 0.85));
    body *= 0.58 + core * 0.62;

    vec3 outCol = base;
    if (halo > 0.0001) {
        outCol = mix(outCol, u_Shadow.rgb, clamp(halo * shadowWeight * 0.55, 0.0, 1.0));
        float glowAmount = halo * glowWeight;
        if (glowAmount > 0.0001) {
            vec3 haloColor = mix(palette * 0.75, u_Glow.rgb, 0.65);
            outCol = mix(outCol, haloColor, clamp(glowAmount * 0.42, 0.0, 1.0));
            outCol += haloColor * glowAmount * (0.42 + energy * 0.62);
        }
    }

    if (coverage > 0.001) {
        float alpha = clamp(fillOpacity * coverage, 0.0, 1.0);
        outCol = mix(outCol, body, alpha);
        float contour = handMaskInnerContour(uv, texel, coverage);
        outCol = mix(outCol, u_Shadow.rgb, clamp(contour * shadowWeight * 0.34, 0.0, 0.80));
        vec3 contourColor = mix(palette, u_Glow.rgb, 0.45);
        outCol = mix(outCol, contourColor, clamp(contour * edgeStrength * 0.80, 0.0, 0.95));
        outCol += u_Glow.rgb * contour * glowWeight * edgeStrength * 0.34;
    }

    color = vec4(clamp(outCol, 0.0, 1.0), 1.0);
}

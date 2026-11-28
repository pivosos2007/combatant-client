#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */

layout(location = 0) in vec2 v_TexCoord;
layout(location = 1) flat in vec4 v_Bounds;
layout(location = 2) in vec4 v_Color;
// xy: effect offset/radius in atlas UV; z: shadow opacity (<0), outline opacity [0,1],
// or 1 + glow strength (>1); w: MSDF pxRange, -1 for grayscale mask, 0 for bitmap.
layout(location = 3) flat in vec4 v_Outline;
layout(location = 0) out vec4 color;
uniform sampler2D u_Texture;

#ifdef COMBATANT_ANALYTIC_CLIP
layout(std140) uniform UIBatch { vec4 uScreen; vec4 uLayer; };
#include <combatant:shaders/ui/includes/ui_geometry.glsl>
#include <combatant:shaders/ui/includes/ui_clip.glsl>
#endif

#include <combatant:shared/text_effect_coverage.glsl>

const vec2 GLOW_DIRECTIONS[8] = vec2[8](
    vec2(1.0, 0.0), vec2(-1.0, 0.0), vec2(0.0, 1.0), vec2(0.0, -1.0),
    vec2(0.70710678, 0.70710678), vec2(-0.70710678, 0.70710678),
    vec2(0.70710678, -0.70710678), vec2(-0.70710678, -0.70710678)
);

float sampledGlow(vec2 uv, vec4 bounds, vec2 texel, vec2 dx, vec2 dy,
                  vec4 effect, float pxRange, float opacity) {
    float transmittance = 1.0 - opacity * 0.20 * textEffectCoverage(uv, bounds, texel, dx, dy, effect.w, pxRange);
    for (int i = 0; i < 8; ++i) {
        vec2 offset = GLOW_DIRECTIONS[i] * effect.xy;
        float outer = textEffectCoverage(uv + offset, bounds, texel, dx, dy, effect.w, pxRange);
        float inner = textEffectCoverage(uv + offset * 0.48, bounds, texel, dx, dy, effect.w, pxRange);
        transmittance *= (1.0 - opacity * 0.22 * outer) * (1.0 - opacity * 0.46 * inner);
    }
    return 1.0 - transmittance;
}

vec4 textGlowColor(vec2 uv, vec4 bounds, vec4 baseColor, vec4 effect, vec2 dx, vec2 dy) {
    vec2 texel = 1.0 / max(vec2(textureSize(u_Texture, 0)), vec2(1.0));
    vec2 footprint = max(abs(dx) + abs(dy), vec2(1e-8));
    float pxRange = effect.w > 0.0
            ? max(0.5 * dot(effect.w * texel, 1.0 / footprint), 1.0) : 1.0;
    float opacity = baseColor.a * clamp(effect.z - 1.0, 0.0, 1.0);
    float analyticWeight = 0.0;
    float analytic = 0.0;
    if (effect.w > 0.0) {
        // MSDF saturates at half its encoded range. Reserve half a projected
        // pixel for filtering and crossfade to bounded sampling before saturation.
        float aa = 0.5 * max(footprint.x / texel.x, footprint.y / texel.y);
        float radius = max(abs(effect.x) / texel.x, abs(effect.y) / texel.y);
        float usableRange = effect.w * 0.5 - aa;
        if (usableRange > 1e-5) {
            analyticWeight = 1.0 - smoothstep(usableRange * 0.65, usableRange, radius);
            if (analyticWeight > 0.0 && all(greaterThanEqual(uv, bounds.xy))
                    && all(lessThanEqual(uv, bounds.zw))) {
                float distance = (0.5 - textEffectMedian(textEffectAtlas(uv, bounds, texel, dx, dy))) * effect.w;
                float peak = 1.0 - (1.0 - opacity * 0.20)
                        * pow((1.0 - opacity * 0.22) * (1.0 - opacity * 0.46), 8.0);
                analytic = peak * (1.0 - smoothstep(0.0, max(radius + aa, 1e-5), distance));
            }
        }
    }
    float alpha = analytic;
    if (analyticWeight < 1.0) {
        alpha = mix(sampledGlow(uv, bounds, texel, dx, dy, effect, pxRange, opacity), analytic, analyticWeight);
    }
    return combatantMaterial(vec4(baseColor.rgb, alpha));
}

void main() {
    vec2 dx = dFdx(v_TexCoord);
    vec2 dy = dFdy(v_TexCoord);
    color = v_Outline.z > 1.0
            ? textGlowColor(v_TexCoord, v_Bounds, v_Color, v_Outline, dx, dy)
            : textEffectColor(v_TexCoord, v_Bounds, v_Color, v_Outline, dx, dy);
#ifdef COMBATANT_ANALYTIC_CLIP
    vec2 logicalScale = max(uScreen.zw, vec2(1.0)) / max(uScreen.xy, vec2(1.0));
    color.a *= combatantClipCoverage(combatantClipDistance(combatantLogicalFragCoord()), logicalScale);
#endif
    if (color.a <= 0.001) discard;
}

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#include <combatant:shared/scene_color.glsl>

// Shared UI/world glyph coverage and effect composition. Glyph bounds prevent
// neighbouring atlas cells from bleeding into padded outline/shadow quads.
float textEffectMedian(vec3 rgb) {
    return max(min(rgb.r, rgb.g), min(max(rgb.r, rgb.g), rgb.b));
}

vec3 textEffectAtlas(vec2 uv, vec4 bounds, vec2 texel, vec2 uvDx, vec2 uvDy) {
    if (any(lessThan(uv, bounds.xy)) || any(greaterThan(uv, bounds.zw))) return vec3(0.0);
    return textureGrad(u_Texture, clamp(uv, bounds.xy + texel * 0.5,
                                      bounds.zw - texel * 0.5), uvDx, uvDy).rgb;
}

float textEffectCoverage(vec2 uv, vec4 bounds, vec2 texel,
                         vec2 uvDx, vec2 uvDy, float mode, float pxRange) {
    if (mode < 0.0) {
        // GlyphMaskFont stores supersampled grayscale coverage. Reconstruct
        // coverage in the projected pixel footprint, not in fixed atlas texels.
        vec2 qx = uvDx * 0.25;
        vec2 qy = uvDy * 0.25;
        return 0.25 * (textEffectAtlas(uv - qx - qy, bounds, texel, uvDx, uvDy).r
                     + textEffectAtlas(uv + qx - qy, bounds, texel, uvDx, uvDy).r
                     + textEffectAtlas(uv - qx + qy, bounds, texel, uvDx, uvDy).r
                     + textEffectAtlas(uv + qx + qy, bounds, texel, uvDx, uvDy).r);
    }
    vec3 sampled = textEffectAtlas(uv, bounds, texel, uvDx, uvDy);
    if (mode == 0.0) return sampled.r;
    // Out-of-bounds MSDF must have zero coverage, not a negative distance
    // interpreted as an inner contour at the atlas cell boundary.
    float sd = textEffectMedian(sampled) - 0.5;
    return clamp(sd * pxRange + 0.5, 0.0, 1.0);
}

const vec2 TEXT_OUTLINE_DIRECTIONS[8] = vec2[8](
    vec2(1.0, 0.0), vec2(-1.0, 0.0), vec2(0.0, 1.0), vec2(0.0, -1.0),
    vec2(0.70710678, 0.70710678), vec2(-0.70710678, 0.70710678),
    vec2(0.70710678, -0.70710678), vec2(-0.70710678, -0.70710678)
);

vec4 textEffectColor(vec2 uv, vec4 bounds, vec4 baseColor, vec4 effect,
                     vec2 uvDx, vec2 uvDy) {
    // Padded fragments may lie outside the glyph cell: the face samples zero
    // there, while a shifted shadow may still legitimately overlap the cell.
    vec2 texel = 1.0 / max(vec2(textureSize(u_Texture, 0)), vec2(1.0));
    float pxRange = effect.w > 0.0
            ? max(0.5 * dot(effect.w * texel, 1.0 / max(abs(uvDx) + abs(uvDy), vec2(1e-8))), 1.0)
            : 1.0;
    float face = textEffectCoverage(uv, bounds, texel, uvDx, uvDy, effect.w, pxRange);
    float effectCover = 0.0;
    if (effect.z < 0.0) {
        effectCover = textEffectCoverage(uv - effect.xy, bounds, texel,
                          uvDx, uvDy, effect.w, pxRange) * (-effect.z);
    } else if (effect.z > 0.0 && any(notEqual(effect.xy, vec2(0.0))) && face < 1.0) {
        float around = 0.0;
        for (int i = 0; i < 8; ++i) {
            vec2 offset = TEXT_OUTLINE_DIRECTIONS[i] * effect.xy;
            around = max(around, textEffectCoverage(uv + offset, bounds, texel,
                        uvDx, uvDy, effect.w, pxRange));
        }
        effectCover = around * effect.z;
    }
    vec4 front = combatantMaterial(baseColor);
    vec4 back = combatantMaterial(vec4(0.0, 0.0, 0.0, baseColor.a));
    float frontAlpha = face * front.a;
    float backAlpha = effectCover * back.a * (1.0 - face);
    float alpha = clamp(frontAlpha + backAlpha, 0.0, 1.0);
    vec3 premultiplied = front.rgb * frontAlpha + back.rgb * backAlpha;
    return vec4(premultiplied / max(alpha, 1e-7), alpha);
}

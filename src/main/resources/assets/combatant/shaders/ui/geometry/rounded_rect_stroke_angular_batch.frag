#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#include <combatant:shaders/ui/includes/ui_aa.glsl>
#include <combatant:shaders/ui/includes/ui_geometry.glsl>
#include <combatant:shaders/ui/includes/ui_stroke.glsl>
#include <combatant:shaders/ui/includes/ui_effect_palette.glsl>

layout(location = 1) in vec4 v_Local;

layout(location = 2) in vec4 v_Color;
layout(location = 3) in vec4 v_Rect;
layout(location = 4) in vec4 v_Params;
layout(location = 5) in vec4 v_Params2;
layout(location = 6) in vec4 v_Params3;

layout(location = 0) out vec4 fragColor;

layout (std140) uniform UIBatch {
    vec4 uScreen; // xy = framebuffer size, zw = logical size
    vec4 uLayer;
};

#ifdef COMBATANT_ANALYTIC_CLIP
#include <combatant:shaders/ui/includes/ui_clip.glsl>
#endif

const float PI = 3.141592653589793;
const float TAU = 6.283185307179586;

vec2 warpedLocal(vec4 local) {
    float invW = abs(local.z) > 0.000001 ? local.z : 1.0;
    return local.xy / invW;
}

float wrap01(float v) {
    return fract(v);
}

float circularDistance(float a, float b) {
    float d = abs(fract(a - b + 0.5) - 0.5);
    return d;
}

void main() {
    vec2 logicalScale = uScreen.zw / max(uScreen.xy, vec2(1.0));
    vec2 frag = warpedLocal(v_Local);

    vec2 halfSize = v_Rect.zw * 0.5;
    vec2 center = v_Rect.xy + halfSize;
    vec2 p = frag - center;

    float radius = clamp(v_Params.x, 0.0, min(halfSize.x, halfSize.y));
    float softness = max(v_Params.y, 0.0);
    float thickness = max(0.0, v_Params.z);
    float offset = wrap01(v_Params.w);

    float d = roundedBoxSdf(p, halfSize, radius);
    float stroke = min(thickness, min(halfSize.x, halfSize.y));

    float a = innerStrokeCoverage(d, stroke, logicalScale, softness);

    float phase = wrap01((atan(p.y, p.x) + PI) / TAU);
    float head = 1.0 - smoothstep(0.0, 0.145, circularDistance(phase, offset));
    float tail = 1.0 - smoothstep(0.02, 0.46, circularDistance(phase, wrap01(offset - 0.20)));

    int stopCount = clamp(int(floor(v_Params2.y + 0.5)), 2, 16);
    vec4 first = uiPalette(0);
    vec4 last = uiPalette(stopCount - 1);
    vec3 baseColor = stopCount > 2 ? uiPaletteRamp(0, stopCount, phase) : first.rgb;
    vec3 dim = mix(baseColor * 0.58, vec3(0.0), 0.10);
    vec3 body = mix(dim, baseColor, 0.45 + 0.42 * tail);
    vec3 hot = mix(last.rgb, vec3(1.0), 0.30);
    vec3 color = mix(body, hot, head);

    float alpha = mix(first.a * 0.58, max(first.a, last.a), max(head, tail * 0.52));
    fragColor = vec4(color, alpha * a);
#ifdef COMBATANT_ANALYTIC_CLIP
    vec2 clipPixel = uScreen.zw / max(uScreen.xy, vec2(1.0));
    fragColor.a *= combatantClipCoverage(combatantClipDistance(combatantLogicalFragCoord()), clipPixel);
    if (fragColor.a <= 0.001) discard;
#endif
}

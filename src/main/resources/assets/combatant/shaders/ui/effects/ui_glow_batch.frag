#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#include <combatant:shaders/ui/includes/ui_glow.glsl>

layout(location = 1) in vec4 v_Local;
layout(location = 2) in vec4 v_Color;
layout(location = 3) in vec4 v_Rect;
layout(location = 4) in vec4 v_Params;  // kind, radius, softness, glow radius
layout(location = 5) in vec4 v_Params2; // profile glow: falloff, core width, intensity; masked: center xy

layout(location = 0) out vec4 fragColor;

layout (std140) uniform UIBatch {
    vec4 uScreen;
    vec4 uLayer;
};

#ifdef COMBATANT_ANALYTIC_CLIP
#include <combatant:shaders/ui/includes/ui_clip.glsl>
#endif

vec2 warpedLocal(vec4 local) {
    float invW = abs(local.z) > 0.000001 ? local.z : 1.0;
    return local.xy / invW;
}

void main() {
    vec2 frag = warpedLocal(v_Local);
    vec2 halfSize = v_Rect.zw * 0.5;
    vec2 center = v_Rect.xy + halfSize;
    float kind = v_Params.x;
    float radius = v_Params.y;
    float softness = max(v_Params.z, 0.0001);
    float glowRadius = max(v_Params.w, 0.0001);
    vec2 p = frag - center;
    float d;
    bool inner = kind > 3.5;
    bool profiled = kind < 1.5 || inner;
    if (profiled && radius < 0.0) {
        vec2 box = abs(p) - halfSize;
        // The approximate superellipse distance must not extend beyond the encoded support bounds.
        d = max(squircleSdf(p, halfSize, -radius), max(box.x, box.y));
    } else {
        d = roundedBoxSdf(p, halfSize, radius);
    }

    float alpha;
    if (profiled) {
        vec2 logicalScale = uScreen.zw / max(uScreen.xy, vec2(1.0));
        alpha = exteriorGlowCoverage(inner ? -d : d, logicalScale, v_Params.z, v_Params2.y,
                max(v_Params.w, 0.0), v_Params2.x);
        if (inner) alpha = min(alpha, coverage(d, analyticAa(d, logicalScale)));
        alpha *= clamp(v_Params2.z, 0.0, 1.0);
    } else if (kind < 2.5) {
        float mask = 1.0 - smoothstep(0.0, softness, d);
        float radial = 1.0 - smoothstep(0.0, glowRadius, length(frag - v_Params2.xy));
        alpha = radial * radial * mask;
    } else {
        // Material 3 bounded ripple: an expanding disk intersected analytically
        // with the same rounded-rectangle SDF as the component surface.
        float mask = 1.0 - smoothstep(-softness, softness, d);
        float distanceToOrigin = length(frag - v_Params2.xy);
        float disk = 1.0 - smoothstep(glowRadius-softness, glowRadius+softness, distanceToOrigin);
        alpha = disk * mask;
    }

    fragColor = vec4(v_Color.rgb, v_Color.a * alpha);
#ifdef COMBATANT_ANALYTIC_CLIP

    vec2 clipPixel = uScreen.zw / max(uScreen.xy, vec2(1.0));

    fragColor.a *= combatantClipCoverage(combatantClipDistance(combatantLogicalFragCoord()), clipPixel);

    if (fragColor.a <= 0.001) discard;
#endif
}

#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

layout(location = 1) in vec4 v_Local;
layout(location = 2) in vec4 v_Color;
layout(location = 3) in vec4 v_Rect;
layout(location = 4) in vec4 v_Params;
layout(location = 5) in vec4 v_Params2;
layout(location = 6) in vec4 v_Params3;
layout(location = 0) out vec4 fragColor;

#include <combatant:shaders/ui/includes/ui_batch.glsl>
#ifdef COMBATANT_ANALYTIC_CLIP
#include <combatant:shaders/ui/includes/ui_clip.glsl>
#endif

float roundedAlpha(vec2 pos, vec2 size, float radius) {
    vec2 q = abs(pos - size * 0.5) - size * 0.5 + radius;
    float dist = min(max(q.x, q.y), 0.0) + length(max(q, vec2(0.0))) - radius;
    float feather = max(fwidth(dist) * 0.5, 0.5);
    return 1.0 - smoothstep(-feather, feather, dist);
}

float endFade(float t) {
    return 0.15 + 0.85 * (1.0 - abs(clamp(t, 0.0, 1.0) - 0.5) * 2.0);
}

void main() {
    vec2 point = v_Local.xy / (abs(v_Local.z) > 0.000001 ? v_Local.z : 1.0);
    float alpha;
    if (v_Params.x > 0.5) {
        vec2 pos = point - v_Rect.xy;
        vec2 size = v_Rect.zw;
        float radius = v_Params.y;
        float thickness = v_Params.z;
        float outer = roundedAlpha(pos, size, radius);
        vec2 innerSize = size - vec2(thickness * 2.0);
        alpha = outer;
        if (min(innerSize.x, innerSize.y) > 0.0) {
            alpha = clamp(outer - roundedAlpha(pos - thickness, innerSize, max(radius - thickness, 0.0)), 0.0, 1.0);
        }
    } else {
        vec2 delta = v_Params2.zw - v_Params2.xy;
        float lineLength = max(length(delta), 0.0001);
        vec2 direction = delta / lineLength;
        vec2 offset = point - v_Params2.xy;
        vec2 pos = vec2(dot(offset, direction), dot(offset, vec2(-direction.y, direction.x)));
        float start = 0.0;
        float end = lineLength;
        if (v_Params.w > 0.5) {
            float count = min(ceil(lineLength / 7.15), 256.0);
            float index = clamp(floor((pos.x + 1.625) / 7.15), 0.0, count - 1.0);
            start = index * 7.15;
            end = min(start + 3.9, lineLength);
        }
        vec2 halfSize = vec2(end - start, v_Params.z) * 0.5;
        vec2 q = abs(pos - vec2((start + end) * 0.5, 0.0)) - halfSize;
        float dist = length(max(q, vec2(0.0))) + min(max(q.x, q.y), 0.0);
        float feather = max(fwidth(dist) * 0.5, 0.6);
        alpha = 1.0 - smoothstep(-feather, feather, dist);
        if (v_Params.w > 0.5) {
            alpha *= mix(endFade(start / lineLength), endFade(end / lineLength),
                         clamp((pos.x - start) / max(end - start, 0.0001), 0.0, 1.0));
        }
    }
#ifdef COMBATANT_ANALYTIC_CLIP
    alpha *= combatantClipCoverage(combatantClipDistance(combatantLogicalFragCoord()),
                                    uScreen.zw / max(uScreen.xy, vec2(1.0)));
#endif
    fragColor = vec4(v_Color.rgb, v_Color.a * alpha);
    if (fragColor.a <= 0.001) discard;
}

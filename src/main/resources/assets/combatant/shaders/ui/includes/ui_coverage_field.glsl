/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
#ifndef COMBATANT_UI_COVERAGE_FIELD_GLSL
#define COMBATANT_UI_COVERAGE_FIELD_GLSL

// Pure scalar evaluation. Callers provide shared logical coordinates and explicitly choose
// their response to the field. No resources, color space conversion or geometry coverage here.
float combatantFieldValue(uint metric, uint curve, vec2 logicalPosition,
                          vec4 originRow0, vec4 row1Ramp, vec2 endpoints) {
    vec2 p = logicalPosition - originRow0.xy;
    vec2 q = vec2(dot(originRow0.zw, p), dot(row1Ramp.xy, p));
    float d = q.x;
    if (metric == 1u) d = length(q);
    else if (metric == 2u) d = max(abs(q.x), abs(q.y));
    float start = row1Ramp.z;
    float end = row1Ramp.w;
    if (start == end) return d < start ? endpoints.x : endpoints.y;
    float t = clamp((d - start) / (end - start), 0.0, 1.0);
    if (curve == 1u) t = t * t * (3.0 - 2.0 * t);
    return mix(endpoints.x, endpoints.y, t);
}

float combatantFieldCombine(uint op, float a, float b) {
    if (op == 1u) return min(a, b);
    if (op == 2u) return max(a, b);
    if (op == 3u) return a * b;
    if (op == 4u) return min(a, 1.0 - b);
    return b;
}
#endif

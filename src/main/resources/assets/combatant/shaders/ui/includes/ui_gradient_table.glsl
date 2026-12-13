/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#ifndef COMBATANT_UI_GRADIENT_TABLE_GLSL
#define COMBATANT_UI_GRADIENT_TABLE_GLSL
#include <combatant:shaders/common/rhi_read_table.glsl>
layout(std140, binding = 5) uniform UIGradientTableRange {
    ivec4 uGradientTableRange; // first texel, word count, batch domain kind (-1 = vertex), reserved
    vec4 uGradientDomain;
};
#ifdef COMBATANT_GRADIENT_STORAGE
layout(std430, binding = 4) readonly buffer UIGradientWords {
    uint uiGradientWords[];
};
int uiGradientWordCount() { return uiGradientWords.length(); }
uint uiGradientWord(int index) { return uiGradientWords[index]; }
#else
layout(binding = 4) uniform sampler2D uGradientTable;
int uiGradientWordCount() { return uGradientTableRange.y; }
uint uiGradientWord(int index) {
    return combatantReadTableWord(uGradientTable, uGradientTableRange.x, index);
}
#endif

float uiGradientPosition(int i) { return uintBitsToFloat(uiGradientWord(4 + 2 * i)); }
vec4 uiGradientColor(int i) {
    uint c = uiGradientWord(5 + 2 * i);
    return vec4(uvec4((c >> 16u) & 255u, (c >> 8u) & 255u, c & 255u, c >> 24u)) / 255.0;
}
vec3 uiGradientLinear(vec3 c) {
    return mix(c / 12.92, pow((c + 0.055) / 1.055, vec3(2.4)), step(vec3(0.04045), c));
}
vec3 uiGradientSrgb(vec3 c) {
    c = clamp(c, 0.0, 1.0);
    return mix(c * 12.92, 1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055, step(vec3(0.0031308), c));
}
vec4 uiGradientInterpolate(vec4 a, vec4 b, float t, uint mode) {
    if (mode == 0u) return mix(a, b, t);
    if (mode == 2u) {
        a.rgb = uiGradientLinear(a.rgb);
        b.rgb = uiGradientLinear(b.rgb);
    }
    vec4 c = mix(vec4(a.rgb * a.a, a.a), vec4(b.rgb * b.a, b.a), t);
    c.rgb = c.a > 0.0 ? c.rgb / c.a : vec3(0.0);
    if (mode == 2u) c.rgb = uiGradientSrgb(c.rgb);
    return c;
}
float uiGradientCoordinate(int kind, vec2 local, vec4 domain) {
    if (kind == 0) return dot(local, domain.xy) + domain.z;
    vec2 p = local - domain.xy;
    if (kind == 1) return length(p * domain.zw);
    if (p.x == 0.0 && p.y == 0.0) return 0.0;
    float turns = p.y == 0.0 ? (p.x > 0.0 ? 0.25 : -0.25) : atan(p.x, -p.y) / 6.283185307179586;
    return fract(turns - domain.z);
}
vec4 uiGradientSample(float t) {
    int words = uiGradientWordCount();
    if (words < 6 || uiGradientWord(0) != 1u) return vec4(0.0);
    uint n = uiGradientWord(1);
    if (n == 0u || n > uint((words - 4) / 2)) return vec4(0.0);
    int count = int(n);
    if (count == 1) return uiGradientColor(0);
    float first = uiGradientPosition(0), last = uiGradientPosition(count - 1);
    if (uiGradientWord(2) == 1u) {
        float period = last - first;
        if (period <= 0.0) return vec4(0.0);
        t = first + mod(t - first, period);
    }
    if (isnan(t)) return vec4(0.0);
    if (t < first) return uiGradientColor(0);
    if (t >= last) return uiGradientColor(count - 1);
    // Upper-bound lookup preserves the final color at coincident hard stops.
    int lo = 0, hi = count;
    while (lo < hi) {
        int mid = lo + (hi - lo) / 2;
        if (uiGradientPosition(mid) <= t) lo = mid + 1; else hi = mid;
    }
    int left = lo - 1;
    float a = uiGradientPosition(left), b = uiGradientPosition(lo);
    return uiGradientInterpolate(uiGradientColor(left), uiGradientColor(lo),
            clamp((t - a) / (b - a), 0.0, 1.0), uiGradientWord(3));
}
#endif

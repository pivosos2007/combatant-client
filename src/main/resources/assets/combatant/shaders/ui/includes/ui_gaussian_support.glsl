/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
#ifndef COMBATANT_UI_GAUSSIAN_SUPPORT
#define COMBATANT_UI_GAUSSIAN_SUPPORT

// Match UiCoverageFilter.MAX_DIRECT_SUPPORT and MAX_PHYSICAL_RADIUS.
const int UI_MAX_DIRECT_SUPPORT = 32;
const int UI_MAX_GAUSSIAN_SUPPORT = 1024;

// A wide kernel normally runs on a reduced axis. At a one-texel extent it
// cannot be reduced further; retain normalization for its full remaining support.
int uiGaussianOuter(float radius) {
    return int(ceil(clamp(radius, 0.0, float(UI_MAX_GAUSSIAN_SUPPORT))));
}
float uiGaussianWeight(int tap, float radius) {
    float sigma = max(radius / 3.0, 0.0001);
    float x = float(tap) / sigma;
    return exp(-0.5 * x * x) * clamp(radius + 1.0 - float(tap), 0.0, 1.0);
}

// Explicit extension, independent of sampler addressing and filtering modes.
vec4 uiFilterFetch(sampler2D source, ivec2 p, ivec2 extent, bool clampEdges) {
    if (clampEdges) return texelFetch(source, clamp(p, ivec2(0), extent - ivec2(1)), 0);
    if (any(lessThan(p, ivec2(0))) || any(greaterThanEqual(p, extent))) return vec4(0.0);
    return texelFetch(source, p, 0);
}

vec4 uiFilterFetch(sampler2D source, ivec2 p, ivec2 extent) {
    return uiFilterFetch(source, p, extent, false);
}

// Resample only the chosen axis. Successive ceil-halving spans at most three
// input texels, including odd extents. Area weights use actual input/output sizes.
// Expansion is linear reconstruction in the input grid with a transparent border.
vec4 uiFilterResample(sampler2D source, vec2 uv, bool vertical, int outputExtent, bool reduce, bool clampEdges) {
    ivec2 extent = textureSize(source, 0);
    int size = vertical ? extent.y : extent.x;
    float coordinate = vertical ? uv.y : uv.x;
    ivec2 p = clamp(ivec2(uv * vec2(extent)), ivec2(0), extent - ivec2(1));
    ivec2 axis = vertical ? ivec2(0, 1) : ivec2(1, 0);
    p -= axis * (vertical ? p.y : p.x);
    if (!reduce) {
        float x = coordinate * float(size) - 0.5;
        int left = int(floor(x));
        return mix(uiFilterFetch(source, p + axis * left, extent, clampEdges),
                   uiFilterFetch(source, p + axis * (left + 1), extent, clampEdges), fract(x));
    }
    int index = clamp(int(coordinate * float(outputExtent)), 0, outputExtent - 1);
    float begin = float(index) * float(size) / float(outputExtent);
    float end = float(index + 1) * float(size) / float(outputExtent);
    int first = int(floor(begin));
    vec4 sum = vec4(0.0);
    for (int i = 0; i < 3; ++i) {
        int tap = first + i;
        float weight = max(0.0, min(end, float(tap + 1)) - max(begin, float(tap)));
        sum += weight * uiFilterFetch(source, p + axis * tap, extent, clampEdges);
    }
    return sum / (end - begin);
}
vec4 uiFilterResample(sampler2D source, vec2 uv, bool vertical, int outputExtent, bool reduce) {
    return uiFilterResample(source, uv, vertical, outputExtent, reduce, false);
}
#endif

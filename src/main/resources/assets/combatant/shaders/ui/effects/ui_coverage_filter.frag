#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

layout(location = 0) in vec2 v_TexCoord;
layout(location = 0) out vec4 color;
uniform sampler2D u_CoverageInput;
layout(std140) uniform UICoverageFilter {
    vec4 uCoverageParams; // mode, vertical, support in input texels or resampling output extent, reserved
    vec4 uCoverageTint;   // straight display RGB and paint alpha
};

// Match UiCoverageFilter.MAX_DIRECT_SUPPORT. Samples outside the isolated target
// are transparent, not repeated edge texels. No sampler-dependent filtering.
#include <combatant:shaders/ui/includes/ui_gaussian_support.glsl>
float coverageAt(ivec2 p, ivec2 extent) {
    if (any(lessThan(p, ivec2(0))) || any(greaterThanEqual(p, extent))) return 0.0;
    return texelFetch(u_CoverageInput, p, 0).a;
}

float morphology(ivec2 p, ivec2 extent, ivec2 axis, float radius, bool dilate) {
    int whole = int(floor(radius));
    int outer = int(ceil(radius));
    float a = coverageAt(p, extent);
    for (int i = 1; i <= UI_MAX_DIRECT_SUPPORT; ++i) {
        if (i > whole) break;
        float left = coverageAt(p - axis * i, extent);
        float right = coverageAt(p + axis * i, extent);
        a = dilate ? max(a, max(left, right)) : min(a, min(left, right));
    }
    if (outer == whole) return a;
    float left = coverageAt(p - axis * outer, extent);
    float right = coverageAt(p + axis * outer, extent);
    float b = dilate ? max(a, max(left, right)) : min(a, min(left, right));
    return mix(a, b, fract(radius));
}

float gaussian(ivec2 p, ivec2 extent, ivec2 axis, float radius) {
    // Center tap is exactly one; even a subpixel support cannot create a zero denominator.
    float sum = coverageAt(p, extent);
    float total = 1.0;
    int outer = uiGaussianOuter(radius);
    for (int i = 1; i <= outer; ++i) {
        float weight = uiGaussianWeight(i, radius);
        sum += weight * (coverageAt(p - axis * i, extent) + coverageAt(p + axis * i, extent));
        total += 2.0 * weight;
    }
    return sum / total;
}

void main() {
    ivec2 extent = textureSize(u_CoverageInput, 0);
    ivec2 pixel = clamp(ivec2(v_TexCoord * vec2(extent)), ivec2(0), extent - ivec2(1));
    int mode = int(uCoverageParams.x);
    ivec2 axis = uCoverageParams.y > 0.5 ? ivec2(0, 1) : ivec2(1, 0);
    float a = coverageAt(pixel, extent);
    if (mode == 1 || mode == 2) a = morphology(pixel, extent, axis, uCoverageParams.z, mode == 1);
    else if (mode == 3) a = gaussian(pixel, extent, axis, uCoverageParams.z);
    else if (mode == 5 || mode == 6) {
        a = uiFilterResample(u_CoverageInput, v_TexCoord, uCoverageParams.y > 0.5,
                int(uCoverageParams.z), mode == 5).a;
    } else if (mode == 4) {
        a *= uCoverageTint.a;
        color = vec4(uCoverageTint.rgb * a, a);
        return;
    }
    // Mask storage is a white premultiplied surface. Coverage is never thresholded.
    color = vec4(a);
}

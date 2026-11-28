/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
#ifndef COMBATANT_MASK_BLUR_GLSL
#define COMBATANT_MASK_BLUR_GLSL
#include <combatant:shaders/include/shared/scene_color.glsl>

const int MASK_DOWNSAMPLE = 0;
const int MASK_GLOW_FROM_MASK = 1;
const int MASK_GLOW_PREMULTIPLIED = 2;
const int MASK_OUTLINE_HORIZONTAL = 3;
const int MASK_OUTLINE_VERTICAL = 4;

vec4 maskBlurFetch(sampler2D source, ivec2 p, ivec2 size) {
    if (any(lessThan(p, ivec2(0))) || any(greaterThanEqual(p, size))) return vec4(0.0);
    return texelFetch(source, p, 0);
}

// Entity masks carry straight display RGB; blur targets carry premultiplied linear RGB.
vec4 maskBlurPremultiply(vec4 value) {
    if (value.a <= 0.0) return vec4(0.0);
    return vec4(combatantSrgbToLinear(value.rgb) * value.a, value.a);
}

vec4 maskBlurReduce(sampler2D source, ivec2 p, ivec2 size, ivec2 destinationSize) {
    vec2 ratio = vec2(size) / vec2(destinationSize);
    vec2 lo = vec2(p) * ratio;
    vec2 hi = min(vec2(p + 1) * ratio, vec2(size));
    ivec2 first = ivec2(floor(lo));
    ivec2 end = ivec2(ceil(hi));
    vec4 result = vec4(0.0);
    for (int y = first.y; y < end.y; ++y) {
        float wy = max(0.0, min(hi.y, float(y + 1)) - max(lo.y, float(y)));
        for (int x = first.x; x < end.x; ++x) {
            float wx = max(0.0, min(hi.x, float(x + 1)) - max(lo.x, float(x)));
            result += maskBlurPremultiply(maskBlurFetch(source, ivec2(x, y), size)) * (wx * wy);
        }
    }
    return result / max((hi.x - lo.x) * (hi.y - lo.y), 1e-6);
}

vec4 maskBlurGaussian(sampler2D source, ivec2 p, ivec2 size, ivec2 axis, float radius, bool fromMask) {
    vec4 center = maskBlurFetch(source, p, size);
    vec4 sum = fromMask ? maskBlurPremultiply(center) : center;
    float total = 1.0;
    float sigma = max(radius / 2.5, 0.35);
    float ratio = exp(-0.5 / (sigma * sigma));
    float ratioStep = ratio * ratio;
    float gaussian = ratio;
    int extent = int(ceil(radius + 0.5));
    for (int i = 1; i <= extent; ++i) {
        float weight = gaussian * clamp(radius + 0.5 - float(i), 0.0, 1.0);
        vec4 a = maskBlurFetch(source, p - axis * i, size);
        vec4 b = maskBlurFetch(source, p + axis * i, size);
        if (fromMask) {
            a = maskBlurPremultiply(a);
            b = maskBlurPremultiply(b);
        }
        sum += (a + b) * weight;
        total += 2.0 * weight;
        ratio *= ratioStep;
        gaussian *= ratio;
    }
    return sum / total;
}

// Horizontal alpha encodes 1 - distance / limit, not coverage. It must be fetched unfiltered.
void maskOutlineCandidate(vec4 sampleValue, float offset, float limit, bool vertical,
                          inout float best, inout vec3 rgb) {
    if (sampleValue.a <= 0.0) return;
    float distance;
    if (vertical) {
        float dx = (1.0 - sampleValue.a) * limit;
        distance = length(vec2(dx, offset));
    } else {
        distance = offset + 1.0 - sampleValue.a;
    }
    if (distance < best) {
        best = distance;
        rgb = sampleValue.rgb;
    }
}

vec4 maskBlurOutline(sampler2D source, ivec2 p, ivec2 size, ivec2 axis, float radius, bool vertical) {
    float limit = radius + 1.0;
    float best = limit;
    vec3 rgb = vec3(0.0);
    maskOutlineCandidate(maskBlurFetch(source, p, size), 0.0, limit, vertical, best, rgb);
    int extent = int(ceil(radius));
    for (int i = 1; i <= extent; ++i) {
        if (best <= float(i)) break;
        maskOutlineCandidate(maskBlurFetch(source, p - axis * i, size), float(i), limit, vertical, best, rgb);
        maskOutlineCandidate(maskBlurFetch(source, p + axis * i, size), float(i), limit, vertical, best, rgb);
    }
    if (!vertical) return vec4(rgb, clamp(1.0 - best / limit, 0.0, 1.0));
    float coverage = clamp(limit - best, 0.0, 1.0);
    return maskBlurPremultiply(vec4(rgb, coverage));
}

vec4 maskBlurPass(sampler2D source, ivec2 pixel, ivec2 destinationSize, vec4 texelRadius, vec4 direction) {
    ivec2 size = textureSize(source, 0);
    int stage = int(direction.z + 0.5);
    if (stage == MASK_DOWNSAMPLE) return maskBlurReduce(source, pixel, size, destinationSize);
    float radius = clamp(texelRadius.z, 0.0, 63.0);
    ivec2 axis = ivec2(direction.xy);
    if (stage == MASK_OUTLINE_HORIZONTAL || stage == MASK_OUTLINE_VERTICAL) {
        return maskBlurOutline(source, pixel, size, axis, radius, stage == MASK_OUTLINE_VERTICAL);
    }
    return maskBlurGaussian(source, pixel, size, axis, radius, stage == MASK_GLOW_FROM_MASK);
}
#endif

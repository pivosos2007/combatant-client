/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

// Up to eight clockwise vertices in local pixel coordinates.

layout(location = 1) in vec4 v_Local;
layout(location = 2) in vec4 v_Color;
layout(location = 3) in vec4 v_Rect;
layout(location = 4) flat in vec4 v_Params;
layout(location = 5) flat in vec4 v_Params2;
layout(location = 6) in vec4 v_Params3;
layout(location = 7) flat in vec4 v_Params4;
layout(location = 8) flat in vec4 v_Params5;

layout(location = 0) out vec4 fragColor;

#include <combatant:shaders/ui/includes/ui_geometry.glsl>
#include <combatant:shaders/common/rhi_read_table.glsl>
#ifdef COMBATANT_ANALYTIC_CLIP
#include <combatant:shaders/ui/includes/ui_clip.glsl>
#endif

#include <combatant:shaders/ui/includes/ui_aa.glsl>
#include <combatant:shaders/ui/includes/ui_stroke.glsl>

vec2 warpedLocal(vec4 local) {
    float invW = abs(local.z) > 0.000001 ? local.z : 1.0;
    return local.xy / invW;
}

vec2 primitivePoint(int index) {
    if (index == 0) return v_Params.xy;
    if (index == 1) return v_Params.zw;
    if (index == 2) return v_Params2.xy;
    if (index == 3) return v_Params2.zw;
    if (index == 4) return v_Params3.xy;
    if (index == 5) return v_Params3.zw;
    if (index == 6) return v_Params4.xy;
    return v_Params4.zw;
}

float smoothMaximum(float a, float b, float radius) {
    if (radius <= 0.0001) return max(a, b);
    float h = clamp(0.5 + 0.5 * (a - b) / radius, 0.0, 1.0);
    return mix(b, a, h) + radius * h * (1.0 - h);
}

float smoothMinimum(float a, float b, float radius) {
    if (radius <= 0.0001) return min(a, b);
    float h = clamp(0.5 + 0.5 * (b - a) / radius, 0.0, 1.0);
    return mix(b, a, h) - radius * h * (1.0 - h);
}

vec4 compoundSource(int index) {
    if (index == 0) return v_Params;
    if (index == 1) return v_Params2;
    if (index == 2) return v_Params3;
    return v_Params4;
}

float circleSdf(vec2 p, vec3 source) {
    return length(p - source.xy) - max(source.z, 0.0);
}

float roundedRectSdfLocal(vec2 p, vec4 rect, float radius) {
    vec2 center = rect.xy + rect.zw * 0.5;
    vec2 halfSize = max(rect.zw * 0.5, vec2(0.0001));
    float r = clamp(radius, 0.0, min(halfSize.x, halfSize.y));
    vec2 q = abs(p - center) - halfSize + r;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

float squircleSdfLocal(vec2 p, vec4 rect, float exponent) {
    vec2 center = rect.xy + rect.zw * 0.5;
    vec2 halfSize = max(rect.zw * 0.5, vec2(0.0001));
    float n = clamp(exponent, 2.0, 16.0);
    vec2 q = abs(p - center) / halfSize;
    vec2 qn = pow(q, vec2(n));
    float implicit = qn.x + qn.y - 1.0;
    vec2 gradient = n * vec2(
        pow(max(q.x, 0.000001), n - 1.0) / halfSize.x,
        pow(max(q.y, 0.000001), n - 1.0) / halfSize.y
    );
    float radial = (pow(max(qn.x + qn.y, 0.000001), 1.0 / n) - 1.0) * min(halfSize.x, halfSize.y);
    return length(gradient) > 0.00001 ? implicit / length(gradient) : radial;
}

float islandBlobSdf(vec2 p, int count, float smoothing) {
    float d = circleSdf(p, compoundSource(0).xyz);
    for (int i = 1; i < 4; i++) {
        if (i >= count) break;
        d = smoothMinimum(d, circleSdf(p, compoundSource(i).xyz), smoothing);
    }
    return d;
}

float smoothBoxUnionSdf(vec2 p, float smoothing) {
    float first = roundedRectSdfLocal(p, v_Params, max(v_Params3.x, 0.0));
    float second = roundedRectSdfLocal(p, v_Params2, max(v_Params3.y, 0.0));
    return smoothMinimum(first, second, smoothing);
}

float smoothSquircleUnionSdf(vec2 p, float smoothing) {
    float first = squircleSdfLocal(p, v_Params, max(v_Params3.x, 2.0));
    float second = squircleSdfLocal(p, v_Params2, max(v_Params3.y, 2.0));
    return smoothMinimum(first, second, smoothing);
}

float convexPrimitiveSdf(vec2 p, int count, float rounding) {
    float d = -1.0e20;
    for (int i = 0; i < 8; i++) {
        if (i >= count) break;
        int next = i + 1;
        if (next >= count) next = 0;
        vec2 a = primitivePoint(i);
        vec2 b = primitivePoint(next);
        vec2 edge = b - a;
        float lengthEdge = max(length(edge), 0.0001);
        // Points are clockwise in top-left UI coordinates. Interior is the
        // positive cross-product half-plane, hence negative signed distance.
        float edgeDistance = -(edge.x * (p.y - a.y) - edge.y * (p.x - a.x)) / lengthEdge;
        d = i == 0 ? edgeDistance : smoothMaximum(d, edgeDistance, rounding);
    }
    return d;
}

#ifdef COMBATANT_GRADIENT_TABLE
#include <combatant:shaders/ui/includes/ui_gradient_table.glsl>
#endif
// Spatial paint has its own reference box, independent of analytic or mesh coverage.
vec4 spatialPaintUnpack(vec2 packedColor) {
    uvec2 bits = uvec2(floor(packedColor + vec2(0.5)));
    return vec4(uvec4(bits.x >> 8u, bits.x & 255u, bits.y >> 8u, bits.y & 255u)) / 255.0;
}

vec4 spatialPaintColor(vec2 local) {
    if (v_Params5.x >= 2.0) {
#ifdef COMBATANT_GRADIENT_TABLE
        return uiGradientSample(uiGradientCoordinate(int(v_Params5.x) - 2, local, v_Params2));
#else
        // The ordinary descriptor cannot interpret table-backed paint. Never use an endpoint approximation.
        return vec4(0.0);
#endif
    }
    vec4 tl = spatialPaintUnpack(v_Params.xy);
    vec4 tr = spatialPaintUnpack(v_Params.zw);
    if (v_Params5.x > 0.5) {
        float t = clamp(dot(local, v_Params2.xy) * v_Params2.w + v_Params2.z, 0.0, 1.0);
        return mix(tl, tr, t);
    }
    vec4 br = spatialPaintUnpack(v_Params2.xy);
    vec4 bl = spatialPaintUnpack(v_Params2.zw);
    vec2 uv = clamp(local / max(v_Rect.zw, vec2(0.0001)), 0.0, 1.0);
    // Preserve the existing TL-BR quad diagonal, not bilinear interpolation.
    return uv.x >= uv.y
            ? tl * (1.0 - uv.x) + tr * (uv.x - uv.y) + br * uv.y
            : tl * (1.0 - uv.y) + bl * (uv.y - uv.x) + br * uv.x;
}

float spatialPaintCoverage(vec2 local, int flags, vec2 logicalScale) {
    int packedCoverage = int(floor(v_Params5.y + 0.5));
    int kind = packedCoverage & 15;
    if (kind == 0) {
        // Mesh path coverage; only these two values vary between vertices.
        if (v_Params3.y <= 0.0) return 1.0;
        float fringe = max(v_Params3.y, 0.0001);
        float edge = max(v_Params3.x, 0.0);
        float aa = max(fwidth(edge), fringe * 0.35);
        return 1.0 - smoothstep(max(0.0, fringe - aa), fringe, edge);
    }
    vec2 size = max(v_Rect.zw, vec2(0.0001));
    vec2 halfSize = size * 0.5;
    vec2 p = local - halfSize;
    float d;
    if (kind == 2) d = squircleSdf(p, halfSize, v_Params3.x);
    else if (kind == 3) d = roundedCornersSdf(p, halfSize, normalizeRadii(v_Params3, size));
    else if (kind == 4) d = chamferSdf(p, halfSize,
            clamp(v_Params3, 0.0, size.x), clamp(v_Params4, 0.0, size.y));
    else return 0.0;
    float softness = float(packedCoverage >> 4) / 16.0;
    if ((flags & 1) != 0) return coverage(d, analyticAa(d, logicalScale, softness));
    float strokeWidth = max(0.0, v_Params5.z);
    if (strokeWidth <= 0.0) return 0.0;
    if ((flags & 4) != 0) return innerStrokeCoverage(-d, strokeWidth, logicalScale, softness);
    return (flags & 2) != 0
            ? innerStrokeCoverage(d, strokeWidth, logicalScale, softness)
            : centeredStrokeCoverage(d, strokeWidth, logicalScale, softness);
}

#ifdef COMBATANT_SHADER_MATERIAL
vec4 uiApplyShaderMaterial(vec4 paint, vec2 local) {
    if (!uiMaterialTableValid()) return vec4(0.0);
    vec4 shaded = uiMaterialShade(paint.rgb, local, v_Rect.zw);
    return vec4(shaded.rgb, paint.a * clamp(shaded.a, 0.0, 1.0));
}
#endif

void main() {
    int packedFlags = int(floor(v_Params5.w + 0.5));
    int mode = packedFlags / 16;
    if (mode == 4) {
        vec2 local = warpedLocal(v_Local) - v_Rect.xy;
        vec2 logicalScale = uScreen.zw / max(uScreen.xy, vec2(1.0));
        float alpha = spatialPaintCoverage(local, packedFlags & 15, logicalScale);
        if (alpha <= 0.001) discard;
        fragColor = spatialPaintColor(local);
#ifdef COMBATANT_SHADER_MATERIAL
        fragColor = uiApplyShaderMaterial(fragColor, local);
#endif
        fragColor.a *= v_Color.a * alpha;
#ifdef COMBATANT_ANALYTIC_CLIP
        fragColor.a *= combatantClipCoverage(combatantClipDistance(combatantLogicalFragCoord()), logicalScale);
#endif
        return;
    }
    int flags = packedFlags - mode * 16;
    int count = mode == 0
            ? int(clamp(floor(v_Params5.x + 0.5), 3.0, 8.0))
            : int(clamp(floor(v_Params5.x + 0.5), 1.0, 4.0));
    float rounding = max(0.0, v_Params5.y);
    float strokeWidth = max(0.0, v_Params5.z);
    bool fill = (flags & 1) != 0;
    bool innerStroke = (flags & 2) != 0;

    vec2 logicalScale = uScreen.zw / max(uScreen.xy, vec2(1.0));
    vec2 local = warpedLocal(v_Local) - v_Rect.xy;
    float d;
    if (mode == 1) {
        d = islandBlobSdf(local, count, rounding);
    } else if (mode == 2) {
        d = smoothBoxUnionSdf(local, rounding);
    } else if (mode == 3) {
        d = smoothSquircleUnionSdf(local, rounding);
    } else if (mode == 5) {
        // Exponent two is an ellipse; use the shared implicit distance/AA contract.
        d = squircleSdf(local - v_Params.xy, v_Params.zw, 2.0);
    } else {
        d = convexPrimitiveSdf(local, count, rounding);
    }

    float alpha;
    if (!fill && strokeWidth > 0.0) {
        alpha = innerStroke
                ? innerStrokeCoverage(d, strokeWidth, logicalScale, 0.0)
                : centeredStrokeCoverage(d, strokeWidth, logicalScale, 0.0);
    } else {
        alpha = coverage(d, analyticAa(d, logicalScale));
    }
    if (alpha <= 0.001) discard;
#ifdef COMBATANT_GRADIENT_TABLE
    // Full geometry modes retain all geometry vectors. Paint is batch-domain based.
    if (uGradientTableRange.z < 0) discard;
    fragColor = uiGradientSample(uiGradientCoordinate(uGradientTableRange.z, local, uGradientDomain));
#ifdef COMBATANT_SHADER_MATERIAL
    fragColor = uiApplyShaderMaterial(fragColor, local);
#endif
    fragColor.a *= v_Color.a * alpha;
#else
    fragColor = v_Color;
#ifdef COMBATANT_SHADER_MATERIAL
    fragColor = uiApplyShaderMaterial(fragColor, local);
#endif
    fragColor.a *= alpha;
#endif
#ifdef COMBATANT_ANALYTIC_CLIP
    vec2 clipPixel = uScreen.zw / max(uScreen.xy, vec2(1.0));
    fragColor.a *= combatantClipCoverage(combatantClipDistance(combatantLogicalFragCoord()), clipPixel);
    if (fragColor.a <= 0.001) discard;
#endif
}

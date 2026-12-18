/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#include <combatant:shaders/ui/includes/ui_aa.glsl>
#include <combatant:shaders/ui/includes/ui_geometry.glsl>
#include <combatant:shaders/ui/includes/ui_stroke.glsl>

/*
 * Data-driven UI geometry family. Shape identity is vertex data, not pipeline state.
 */

layout(location = 1) in vec4 v_Local;
layout(location = 2) in vec4 v_Color;
layout(location = 3) in vec4 v_Rect;
layout(location = 4) in vec4 v_Params;
layout(location = 5) in vec4 v_Params2;
layout(location = 6) in vec4 v_Params3;

layout(location = 0) out vec4 fragColor;

#ifdef COMBATANT_ANALYTIC_CLIP
#include <combatant:shaders/ui/includes/ui_clip.glsl>
#endif

const float KIND_RECT = 0.0;
const float KIND_ROUNDED = 1.0;
const float KIND_SQUIRCLE = 2.0;
const float KIND_ROUNDED_CORNERS = 3.0;
const float KIND_CHAMFER = 4.0;
const float KIND_CIRCLE = 5.0;
const float KIND_ARC = 6.0;
const float KIND_SHADOW = 7.0;
const float KIND_SOFT_SHADOW = 8.0;
const float KIND_COVERAGE_RECT = 9.0;
const float KIND_PROFILED_SHADOW = 10.0;

vec2 warpedLocal(vec4 local) {
    float invW = abs(local.z) > 0.000001 ? local.z : 1.0;
    return local.xy / invW;
}

float normalizeAngle(float angleDeg) {
    float angle = mod(angleDeg, 360.0);
    return angle < 0.0 ? angle + 360.0 : angle;
}

vec2 arcPoint(vec2 center, float radius, float angleDeg) {
    float angle = radians(angleDeg);
    return center + vec2(sin(angle), -cos(angle)) * radius;
}

float arcCoverage(vec2 frag, vec2 center, vec2 logicalScale) {
    float radius = max(0.0, v_Params.y);
    float softness = max(0.0, v_Params.z);
    float thickness = max(0.0, v_Params.w);
    float startDeg = normalizeAngle(v_Params2.x);
    float endDeg = normalizeAngle(v_Params2.y);
    bool caps = v_Params2.z > 0.5;
    vec2 local = frag - center;
    float radialAlpha = centeredStrokeCoverage(length(local) - radius, thickness, logicalScale, softness);

    if (v_Params3.x > 0.5) {
        float hashTime = max(v_Params3.y, 0.0);
        float completedLayers = floor(hashTime);
        float progress = fract(hashTime);
        if (completedLayers >= 1.0) return radialAlpha;
        if (progress <= 0.000001) return 0.0;

        float sweep = 360.0 * progress;
        float endUnwrapped = startDeg + sweep;
        float angleDeg = normalizeAngle(degrees(atan(local.x, -local.y)));
        if (angleDeg < startDeg) angleDeg += 360.0;
        float angularSoft = max(fwidth(angleDeg), degrees(max(softness, pixelAa(logicalScale)) / max(radius, 0.0001)));
        float alpha = radialAlpha
                * smoothstep(startDeg - angularSoft, startDeg, angleDeg)
                * (1.0 - smoothstep(endUnwrapped, endUnwrapped + angularSoft, angleDeg));
        if (caps) {
            float capRadius = thickness * 0.5;
            float startD = length(frag - arcPoint(center, radius, startDeg)) - capRadius;
            float endD = length(frag - arcPoint(center, radius, endUnwrapped)) - capRadius;
            alpha = max(alpha, max(
                    coverage(startD, analyticAa(startD, logicalScale, softness)),
                    coverage(endD, analyticAa(endD, logicalScale, softness))));
        }
        return alpha;
    }

    float sweep = endDeg - startDeg;
    if (sweep <= 0.0) sweep += 360.0;
    if (sweep >= 359.99) return radialAlpha;

    // Compare in one unwrapped angular domain. A start at 270° and an end at 0°
    // is a 90° sweep ending at 360°, not a sweep ending numerically at zero.
    float endUnwrapped = startDeg + sweep;
    float angleDeg = normalizeAngle(degrees(atan(local.x, -local.y)));
    if (angleDeg < startDeg) angleDeg += 360.0;
    float angularSoft = max(fwidth(angleDeg), degrees(max(softness, pixelAa(logicalScale)) / max(radius, 0.0001)));
    float alpha = radialAlpha
            * smoothstep(startDeg - angularSoft, startDeg, angleDeg)
            * (1.0 - smoothstep(endUnwrapped, endUnwrapped + angularSoft, angleDeg));
    if (caps) {
        float capRadius = thickness * 0.5;
        float startD = length(frag - arcPoint(center, radius, startDeg)) - capRadius;
        float endD = length(frag - arcPoint(center, radius, endUnwrapped)) - capRadius;
        alpha = max(alpha, max(
                coverage(startD, analyticAa(startD, logicalScale, softness)),
                coverage(endD, analyticAa(endD, logicalScale, softness))));
    }
    return alpha;
}


float hash11(float p) {
    p = fract(p * 0.1031);
    p *= p + 33.33;
    p *= p + p;
    return fract(p);
}

vec3 overlayColor(vec3 base, vec3 layer) {
    vec3 lo = 2.0 * base * layer;
    vec3 hi = 1.0 - 2.0 * (1.0 - base) * (1.0 - layer);
    return mix(lo, hi, step(vec3(0.5), base));
}

vec3 rotateRgb(vec3 c, float selector) {
    if (selector < 0.333333) return c;
    if (selector < 0.666666) return c.gbr;
    return c.brg;
}

vec3 arcHistoryColor(vec3 base, vec2 frag, vec2 center) {
    if (v_Params3.x < 0.5) return base;

    float startDeg = normalizeAngle(v_Params2.x);
    vec2 local = frag - center;
    float angleDeg = normalizeAngle(degrees(atan(local.x, -local.y)));
    if (angleDeg < startDeg) angleDeg += 360.0;
    float ringU = clamp((angleDeg - startDeg) / 360.0, 0.0, 1.0);

    // History is virtual: one quad is submitted regardless of play time. The four newest
    // completed hours are reconstructed from integer hashes. A new hour enters on top,
    // the fifth one drops out of the bottom, and no framebuffer/history draw is retained.
    float hashTime = max(v_Params3.y, 0.0);
    float completed = floor(hashTime);
    float progress = fract(hashTime);
    vec3 outColor = base;

    for (int i = 0; i < 4; i++) {
        float age = float(i);
        float seed = completed - 1.0 - age;
        float exists = step(0.0, seed);
        float h0 = hash11(seed * 17.173 + ringU * 23.711);
        float h1 = hash11(seed * 41.117 + ringU * 11.903 + 7.0);
        vec3 shifted = rotateRgb(base, h0);
        vec3 layer = base + (shifted - base) * (0.16 + 0.22 * h1);
        layer *= 0.92 + 0.16 * hash11(seed * 9.731 + ringU * 37.0);
        float weight = exists * (0.18 - age * 0.025);
        vec3 over = overlayColor(outColor, clamp(layer, 0.0, 1.0));
        outColor += (over - outColor) * weight;
    }

    // The current, not-yet-completed hour is the top virtual layer. It only affects the
    // already elapsed angular range, so it visibly overwrites the older composite as time moves.
    float edgeAa = max(fwidth(ringU) * 1.5, 0.0025);
    float currentMask = progress <= 0.000001
            ? 0.0
            : 1.0 - smoothstep(progress, progress + edgeAa, ringU);
    float currentSeed = completed;
    float ch0 = hash11(currentSeed * 19.913 + ringU * 29.417 + 3.0);
    float ch1 = hash11(currentSeed * 47.117 + ringU * 13.331 + 11.0);
    vec3 currentShifted = rotateRgb(base, ch0);
    vec3 currentLayer = base + (currentShifted - base) * (0.20 + 0.24 * ch1);
    currentLayer *= 0.94 + 0.14 * hash11(currentSeed * 7.331 + ringU * 31.0);
    vec3 currentOver = overlayColor(outColor, clamp(currentLayer, 0.0, 1.0));
    outColor += (currentOver - outColor) * (0.24 * currentMask);

    return clamp(outColor, 0.0, 1.0);
}


float bottomShadowCoverage(vec2 p, vec2 halfSize, vec2 logicalScale) {
    float radius = min(max(v_Params.y, 0.0), min(halfSize.x, halfSize.y));
    float softness = max(v_Params.z, 0.0);
    float spread = max(v_Params.w, 0.0);
    if (spread <= 0.0) return 0.0;

    // The vertically swept silhouette minus the source silhouette is the bottom-only support.
    float dBase = roundedBoxSdf(p, halfSize, radius);
    vec2 sweep = vec2(0.0, spread * 0.5);
    float dSwept = roundedBoxSdf(p - sweep, halfSize + sweep, radius);
    float aa = analyticAa(dBase, logicalScale);
    float outside = clamp(coverage(dSwept, analyticAa(dSwept, logicalScale))
            - coverage(dBase, aa), 0.0, 1.0);

    float dx = max(abs(p.x) - (halfSize.x - radius), 0.0);
    float bottomEdge = halfSize.y - radius + sqrt(max(radius * radius - dx * dx, 0.0));
    float down = max(p.y - bottomEdge, 0.0);
    float tail = 1.0 - smoothstep(0.0, spread, down);
    float contact = 1.0 - smoothstep(0.0, max(softness, aa), down);
    return outside * tail * mix(0.5, 1.0, contact);
}

float softShadowCoverage(vec2 p, vec2 halfSize, vec2 logicalScale) {
    bool squircle = v_Params.y < 0.0;
    float radius = min(max(v_Params.y, 0.0), min(halfSize.x, halfSize.y));
    float blur = max(v_Params.z, 0.0);
    float innerAlpha = clamp(v_Params.w, 0.0, 1.0);
    float d = squircle
            ? max(squircleSdf(p, halfSize, -v_Params.y), roundedBoxSdf(p, halfSize, 0.0))
            : roundedBoxSdf(p, halfSize, radius);
    float aa = analyticAa(d, logicalScale);
    float solid = innerAlpha * coverage(d, aa);
    if (blur <= 0.0) return solid;

    float t = clamp(max(d, 0.0) / max(blur, 0.0001), 0.0, 2.0);
    float outside = exp(-1.35 * t * t) * (1.0 - smoothstep(1.8, 2.0, t));
    float innerDepth = max(aa, min(blur * 0.55, min(halfSize.x, halfSize.y)));
    float inside = mix(innerAlpha, 1.0, smoothstep(-innerDepth, 0.0, d));
    float profile = d < 0.0 ? inside : outside;
    return mix(solid, profile, smoothstep(0.0, aa, blur));
}

// Bounded signed-distance approximation to the Gaussian convolution of a half-plane.
// This is not a two-dimensional convolution at corners or on thin shapes.
float shadowGaussianCoverage(float d, float support, float aa) {
    if (support <= 0.0) return coverage(d, aa);
    float sigma = support / 3.0;
    float effectiveSigma = length(vec2(sigma, aa * 0.28867513));
    float z = min(abs(d) / max(effectiveSigma * 1.41421356, 0.0001), 8.0);
    float t = 1.0 / (1.0 + 0.3275911 * z);
    float tail = (((((1.061405429 * t - 1.453152027) * t) + 1.421413741) * t
            - 0.284496736) * t + 0.254829592) * t * exp(-z * z);
    float halfCoverage = 0.5 * clamp(tail, 0.0, 1.0);
    halfCoverage *= 1.0 - smoothstep(support * (5.0 / 6.0), support + aa * 0.5, abs(d));
    float result = d < 0.0 ? 1.0 - halfCoverage : halfCoverage;
    return mix(coverage(d, aa), result, smoothstep(0.0, aa, support));
}

float profiledShadowDistance(vec2 p, vec2 halfSize, float spread) {
    if (v_Params.y < 0.0)
        return max(squircleSdf(p, halfSize, -v_Params.y), roundedBoxSdf(p, halfSize, 0.0));
    float radius = v_Params.y > 0.0 ? max(0.0, v_Params.y + spread) : 0.0;
    return roundedBoxSdf(p, halfSize, min(radius, min(halfSize.x, halfSize.y)));
}

float profiledShadowCoverage(vec2 p, vec2 halfSize, vec2 logicalScale) {
    bool inner = v_Params2.w > 0.5;
    float spread = inner ? -v_Params2.z : v_Params2.z;
    float dBase = profiledShadowDistance(p, halfSize, 0.0);
    float baseMask = coverage(dBase, analyticAa(dBase, logicalScale));
    vec2 maskSize = halfSize + vec2(spread);
    float mask = 0.0;
    float support = max(v_Params.z, 0.0);
    if (min(maskSize.x, maskSize.y) > 0.0) {
        float d = profiledShadowDistance(p - v_Params2.xy, maskSize, spread);
        mask = shadowGaussianCoverage(d, support, analyticAa(d, logicalScale));
    }
    // With no blur, subtract coverages so an unchanged silhouette never makes an AA halo.
    float result = support == 0.0
            ? max(inner ? baseMask - mask : mask - baseMask, 0.0)
            : (inner ? baseMask * (1.0 - mask) : (1.0 - baseMask) * mask);
    return clamp(v_Params.w, 0.0, 1.0) * result;
}

void emitShapeColor(vec4 value, vec2 logicalScale) {
#ifdef COMBATANT_ANALYTIC_CLIP
    float clipDistance = combatantClipDistance(combatantLogicalFragCoord());
    value.a *= combatantClipCoverage(clipDistance, logicalScale);
#endif
    if (value.a <= 0.001) discard;
    fragColor = value;
}

void main() {
    vec2 logicalScale = uScreen.zw / max(uScreen.xy, vec2(1.0));
    vec2 frag = warpedLocal(v_Local);
    vec2 size = max(v_Rect.zw, vec2(0.0001));
    vec2 halfSize = size * 0.5;
    vec2 center = v_Rect.xy + halfSize;
    vec2 p = frag - center;
    float kind = v_Params.x;

    if (abs(kind - KIND_COVERAGE_RECT) < 0.25) {
        emitShapeColor(vec4(v_Color.rgb, v_Color.a * uiRectCoverage(frag, v_Rect)), logicalScale);
        return;
    }
    if (abs(kind - KIND_RECT) < 0.25) {
        emitShapeColor(v_Color, logicalScale);
        return;
    }
    if (abs(kind - KIND_ARC) < 0.25) {
        vec3 arcColor = arcHistoryColor(v_Color.rgb, frag, center);
        emitShapeColor(vec4(arcColor, v_Color.a * arcCoverage(frag, center, logicalScale)), logicalScale);
        return;
    }
    if (abs(kind - KIND_SHADOW) < 0.25) {
        emitShapeColor(vec4(v_Color.rgb, v_Color.a * bottomShadowCoverage(p, halfSize, logicalScale)), logicalScale);
        return;
    }
    if (abs(kind - KIND_PROFILED_SHADOW) < 0.25) {
        emitShapeColor(vec4(v_Color.rgb, v_Color.a * profiledShadowCoverage(p, halfSize, logicalScale)), logicalScale);
        return;
    }
    if (abs(kind - KIND_SOFT_SHADOW) < 0.25) {
        emitShapeColor(vec4(v_Color.rgb, v_Color.a * softShadowCoverage(p, halfSize, logicalScale)), logicalScale);
        return;
    }

    float d;
    float softness = 0.0;
    float strokeWidth = 0.0;
    bool fill = true;
    bool innerStroke = false;

    if (abs(kind - KIND_ROUNDED) < 0.25 || abs(kind - KIND_SQUIRCLE) < 0.25) {
        d = kind < 1.5
                ? roundedBoxSdf(p, halfSize, v_Params.y)
                : squircleSdf(p, halfSize, v_Params.y);
        strokeWidth = max(0.0, v_Params.z);
        int packedFlags = int(v_Params.w + 0.5);
        int flags = packedFlags & 3;
        softness = float(packedFlags >> 2) / 16.0;
        fill = (flags & 1) != 0;
        innerStroke = (flags & 2) != 0;
    } else if (abs(kind - KIND_ROUNDED_CORNERS) < 0.25) {
        vec4 radii = normalizeRadii(v_Params2, size);
        d = roundedCornersSdf(p, halfSize, radii);
        softness = max(0.0, v_Params.y);
        strokeWidth = max(0.0, v_Params.z);
        fill = v_Params.w > 0.5;
        innerStroke = true;
    } else if (abs(kind - KIND_CHAMFER) < 0.25) {
        vec4 cutX = clamp(v_Params2, 0.0, v_Rect.z);
        vec4 cutY = clamp(v_Params3, 0.0, v_Rect.w);
        d = chamferSdf(p, halfSize, cutX, cutY);
        strokeWidth = max(0.0, v_Params.y);
        fill = v_Params.z > 0.5;
        innerStroke = true;
    } else if (abs(kind - KIND_CIRCLE) < 0.25) {
        d = length(p) - max(0.0, v_Params.y);
        softness = max(0.0, v_Params.z);
        strokeWidth = max(0.0, v_Params.w);
        fill = strokeWidth <= 0.0;
    } else {
        discard;
    }

    float alpha;
    if (!fill && strokeWidth > 0.0) {
        alpha = innerStroke
                ? innerStrokeCoverage(d, strokeWidth, logicalScale, softness)
                : centeredStrokeCoverage(d, strokeWidth, logicalScale, softness);
    } else {
        alpha = coverage(d, analyticAa(d, logicalScale, softness));
    }
    emitShapeColor(vec4(v_Color.rgb, v_Color.a * alpha), logicalScale);
}

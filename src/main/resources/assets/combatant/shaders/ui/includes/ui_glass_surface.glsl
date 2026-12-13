/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 *
 * The LIQUID_REFRACTION optical model adapts the SDF deformation, edge-factor and
 * refraction direction used by liquidGL 3.0.0 (commit 88f681ab7035fd55b04f63edff1841e32c4199e9),
 * Copyright (c) NaughtyDuk, MIT. See THIRD_PARTY_LICENSES/liquidGL-MIT.txt.
 */

#include <combatant:shaders/ui/includes/ui_geometry.glsl>

layout(location = 0) in vec2 v_TexCoord;
layout(location = 1) in vec4 v_Local;
layout(location = 2) in vec4 v_Color;
layout(location = 3) in vec4 v_Rect;
layout(location = 4) in vec4 v_Params;
layout(location = 5) in vec4 v_Params2;
layout(location = 6) in vec4 v_Params3;
layout(location = 7) in vec4 v_Params4;
layout(location = 8) in vec4 v_Params5;
layout(location = 9) flat in vec4 v_Params6;
layout(location = 10) in vec4 v_Params7;
layout(location = 11) in vec4 v_Params8;
layout(location = 12) in vec4 v_Params9;
layout(location = 13) in vec4 v_Params10;
layout(location = 14) in vec4 v_Params11;

layout(location = 0) out vec4 fragColor;

#ifdef COMBATANT_CLIP_NATIVE_COORDS
layout(binding = 1) uniform sampler2D u_Texture;
layout(binding = 5) uniform sampler2D u_BlurTexture;
layout(binding = 6) uniform sampler2D u_StackTexture;

#ifdef COMBATANT_UI_UNDERLAY
layout(binding = 9) uniform sampler2D u_UiUnderlayTexture;
layout(std140, binding = 10) uniform UIBackdrop {
    vec4 uUiBackdrop;
};
#endif

layout(std140, binding = 4) uniform UIBlend {
    vec4 uBlendParams;
    vec4 uBlendTone0;
    vec4 uBlendTone1;
};

layout(std140, binding = 7) uniform UIGlassFrame {
    vec4 uGlassPointer;
    vec4 uGlassMotion;
    vec4 uGlassClock;
};

layout(std140, binding = 8) uniform UIGlassStack {
    vec4 uStackMeta;
    vec4 uStackBounds[4];
};
#else
uniform sampler2D u_Texture;
uniform sampler2D u_BlurTexture;
uniform sampler2D u_StackTexture;

#ifdef COMBATANT_UI_UNDERLAY
uniform sampler2D u_UiUnderlayTexture;
layout (std140) uniform UIBackdrop {
    vec4 uUiBackdrop;
};
#endif

layout (std140) uniform UIBatch {
    vec4 uScreen;
    vec4 uLayer;
};

layout (std140) uniform UIBlend {
    vec4 uBlendParams;
    vec4 uBlendTone0;
    vec4 uBlendTone1;
};

layout (std140) uniform UIGlassFrame {
    vec4 uGlassPointer;
    vec4 uGlassMotion;
    vec4 uGlassClock;
};

layout (std140) uniform UIGlassStack {
    vec4 uStackMeta;
    vec4 uStackBounds[4];
};
#endif

float stackRegionMask(vec2 sampleUv, vec2 logicalSize) {
    if (uStackMeta.x < 0.5) return 0.0;
    vec2 logicalPos = vec2(sampleUv.x, 1.0 - sampleUv.y) * logicalSize;
    float coverage = 0.0;
    for (int i = 0; i < 4; ++i) {
        if (float(i) >= uStackMeta.x) break;
        vec4 rect = uStackBounds[i];
        vec2 edge = min(logicalPos - rect.xy, rect.xy + rect.zw - logicalPos);
        float signedInside = min(edge.x, edge.y);
        float aa = max(uStackMeta.y, 0.75);
        coverage = max(coverage, smoothstep(-aa, aa, signedInside));
    }
    return coverage;
}

vec4 sampleLiquidScene(vec2 sampleUv, vec2 logicalSize) {
    vec2 safeUv = clamp(sampleUv, vec2(0.001), vec2(0.999));
    vec4 background = texture(u_BlurTexture, safeUv);
    float region = stackRegionMask(safeUv, logicalSize);
    if (region <= 0.001) return background;
    vec4 lower = texture(u_StackTexture, safeUv) * region;
    return lower + background * (1.0 - lower.a);
}

vec3 sampleVisualGlassScene(vec2 sampleUv, vec2 logicalSize, float reveal) {
    vec3 blurred = sampleLiquidScene(sampleUv, logicalSize).rgb;
    if (reveal <= 0.001) return blurred;
    vec2 safeUv = clamp(sampleUv, vec2(0.001), vec2(0.999));
    float coverage = clamp(reveal, 0.0, 1.0) * (1.0 - stackRegionMask(safeUv, logicalSize));
    return mix(blurred, texture(u_Texture, safeUv).rgb, coverage);
}

#include <combatant:shaders/ui/includes/ui_backdrop_blend.glsl>

#ifdef COMBATANT_ANALYTIC_CLIP
#include <combatant:shaders/ui/includes/ui_clip.glsl>
#endif

float roundedBoxSDF(vec2 p, vec2 halfSize, vec4 r, float smoothness) {
    float radius;
    if (p.x < 0.0) {
        radius = (p.y < 0.0) ? r.x : r.w;
    } else {
        radius = (p.y < 0.0) ? r.y : r.z;
    }

    vec2 q = abs(p) - halfSize + radius;
    vec2 qc = max(q, 0.0);

    float k = max(smoothness, 1.0001);
    float len = pow(pow(qc.x, k) + pow(qc.y, k), 1.0 / k);

    return min(max(q.x, q.y), 0.0) + len - radius;
}

float sdRoundBox(vec2 p, vec2 b, float r) {
    vec2 q = abs(p) - b + r;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

float decodeDistort(float packedValue, out float cornerSmoothness, out float blurAlpha, out bool squircle) {
    squircle = packedValue >= 200000.0;
    if (squircle) {
        packedValue -= 200000.0;
        float exponentBucket = floor(packedValue / 128.0 + 1e-4);
        cornerSmoothness = clamp(exponentBucket / 100.0, 2.0, 16.0);
        float rest = packedValue - exponentBucket * 128.0;
        float blurBucket = floor(rest + 1e-4);
        blurAlpha = clamp(blurBucket / 100.0, 0.0, 1.0);
        return clamp(rest - blurBucket, 0.0, 0.35);
    }
    if (packedValue >= 10000.0) {
        cornerSmoothness = floor(packedValue / 10000.0 + 1e-4);
        float rest = packedValue - cornerSmoothness * 10000.0;
        float blurBucket = floor(rest + 1e-4);
        blurAlpha = clamp(blurBucket / 100.0, 0.0, 1.0);
        cornerSmoothness = max(cornerSmoothness, 1.0001);
        return clamp(rest - blurBucket, 0.0, 0.35);
    }

    float distort = packedValue;
    cornerSmoothness = 2.0;
    blurAlpha = 1.0;

    if (packedValue >= 1.5) {
        cornerSmoothness = floor(packedValue + 1e-4);
        distort = packedValue - cornerSmoothness;
    }

    cornerSmoothness = max(cornerSmoothness, 1.0001);
    return clamp(distort, 0.0, 0.35);
}

float squircleSDF(vec2 p, vec2 halfSize, float exponent) {
    vec2 h = max(halfSize, vec2(0.0001));
    float n = clamp(exponent, 2.0, 16.0);
    vec2 q = abs(p) / h;
    vec2 qn = pow(q, vec2(n));
    float implicit = qn.x + qn.y - 1.0;
    vec2 gradient = n * vec2(
        pow(max(q.x, 0.000001), n - 1.0) / h.x,
        pow(max(q.y, 0.000001), n - 1.0) / h.y
    );
    float radial = (pow(max(qn.x + qn.y, 0.000001), 1.0 / n) - 1.0) * min(h.x, h.y);
    return length(gradient) > 0.00001 ? implicit / length(gradient) : radial;
}

vec2 primitivePoint(int index) {
    if (index == 0) return v_Params.xy;
    if (index == 1) return v_Params.zw;
    if (index == 2) return v_Params3.xy;
    if (index == 3) return v_Params3.zw;
    if (index == 4) return v_Params4.xy;
    if (index == 5) return v_Params4.zw;
    if (index == 6) return v_Params5.xy;
    return v_Params5.zw;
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
    if (index == 1) return v_Params3;
    if (index == 2) return v_Params4;
    return v_Params5;
}

float compoundCircleSdf(vec2 p, vec3 source) {
    return length(p - source.xy) - max(source.z, 0.0);
}

float compoundRoundedRectSdf(vec2 p, vec4 rect, float radius) {
    vec2 center = rect.xy + rect.zw * 0.5;
    vec2 halfSize = max(rect.zw * 0.5, vec2(0.0001));
    float r = clamp(radius, 0.0, min(halfSize.x, halfSize.y));
    vec2 q = abs(p - center) - halfSize + r;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

float compoundSquircleSdf(vec2 p, vec4 rect, float exponent) {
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

float islandBlobSDF(vec2 localPos) {
    int count = int(clamp(floor(v_Params6.x + 0.5), 1.0, 4.0));
    float smoothing = max(v_Params6.y, 0.0);
    float d = compoundCircleSdf(localPos, compoundSource(0).xyz);
    for (int i = 1; i < 4; i++) {
        if (i >= count) break;
        d = smoothMinimum(d, compoundCircleSdf(localPos, compoundSource(i).xyz), smoothing);
    }
    return d;
}

float smoothBoxUnionSDF(vec2 localPos) {
    float smoothing = max(v_Params6.y, 0.0);
    float first = compoundRoundedRectSdf(localPos, v_Params, max(v_Params4.x, 0.0));
    float second = compoundRoundedRectSdf(localPos, v_Params3, max(v_Params4.y, 0.0));
    return smoothMinimum(first, second, smoothing);
}

float smoothSquircleUnionSDF(vec2 localPos) {
    float smoothing = max(v_Params6.y, 0.0);
    float first = compoundSquircleSdf(localPos, v_Params, max(v_Params4.x, 2.0));
    float second = compoundSquircleSdf(localPos, v_Params3, max(v_Params4.y, 2.0));
    return smoothMinimum(first, second, smoothing);
}

float primitiveSDF(vec2 localPos) {
    int count = int(clamp(floor(v_Params6.x + 0.5), 3.0, 8.0));
    float rounding = max(0.0, v_Params6.y);
    float d = -1.0e20;
    for (int i = 0; i < 8; i++) {
        if (i >= count) break;
        int next = i + 1;
        if (next >= count) next = 0;
        vec2 a = primitivePoint(i);
        vec2 b = primitivePoint(next);
        vec2 edge = b - a;
        float edgeLength = max(length(edge), 0.0001);
        float edgeDistance = -(edge.x * (localPos.y - a.y) - edge.y * (localPos.x - a.x)) / edgeLength;
        d = i == 0 ? edgeDistance : smoothMaximum(d, edgeDistance, rounding);
    }
    return d;
}

float glassShapeSDF(vec2 p, vec2 halfSize, vec4 radius, float exponent, bool squircle) {
    int shapeMode = int(floor(v_Params6.w + 0.5));
    vec2 localPos = p + v_Rect.zw * 0.5;
    if (shapeMode == 1) return primitiveSDF(localPos);
    if (shapeMode == 2) return islandBlobSDF(localPos);
    if (shapeMode == 3) return smoothBoxUnionSDF(localPos);
    if (shapeMode == 4) return smoothSquircleUnionSDF(localPos);
    return squircle ? squircleSDF(p, halfSize, exponent) : roundedBoxSDF(p, halfSize, radius, exponent);
}

vec2 safeNormalize(vec2 v, vec2 fallback) {
    float len2 = dot(v, v);
    if (len2 <= 1e-6) return fallback;
    return v * inversesqrt(len2);
}

vec2 cornerNormal(vec2 p, vec2 b, float r, vec2 fallback) {
    vec2 q = abs(p) - b + r;
    vec2 m = max(q, 0.0);
    float l = length(m);
    if (l <= 0.0) return fallback;
    float w = smoothstep(0.0, max(r * 0.5, 1.0), min(m.x, m.y));
    if (w <= 0.0) return fallback;
    vec2 s = vec2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);
    return normalize(mix(fallback, s * (m / l), w));
}

vec2 warpedLocal(vec4 local) {
    float invW = abs(local.z) > 0.000001 ? local.z : 1.0;
    return local.xy / invW;
}

vec2 deformGlassPoint(vec2 point, vec2 size, vec2 pointerCenter,
                      float interactionRadius, vec2 displacement) {
    if (interactionRadius <= 0.0 || dot(displacement, displacement) <= 1e-8) return point;
    vec2 interactionCenter = (pointerCenter - 0.5) * size;
    float reach = max(interactionRadius * min(size.x, size.y), 0.0001);
    float influence = 1.0 - smoothstep(0.0, reach, length(point - interactionCenter));
    return point - displacement * size * influence;
}

#include <combatant:shaders/ui/includes/ui_glass_visual.glsl>

#ifdef COMBATANT_GLASS_CUSTOM_VISUAL
#ifdef COMBATANT_CLIP_NATIVE_COORDS
layout(std140, binding = 11) uniform UIGlassVisual {
    vec4 uGlassVisualMeta;
    vec4 uGlassVisualParams[4];
};
#else
layout (std140) uniform UIGlassVisual {
    vec4 uGlassVisualMeta;
    vec4 uGlassVisualParams[4];
};
#endif
void combatantGlassVisual(CombatantGlassContext context, inout CombatantGlassField field);
#endif
#ifdef COMBATANT_GLASS_CUSTOM_SHADE
vec3 combatantGlassShade(CombatantGlassContext context, vec3 color);
#endif
#ifdef COMBATANT_GLASS_CUSTOM_BLEND
// Replace the background/surface composition, not glass optics or scene capture.
vec3 combatantGlassBlend(CombatantGlassContext context, vec3 backdrop, vec3 surface, vec3 tint);
#endif

vec2 glassMicroNormal(vec2 localPx, float time, vec2 velocity) {
    vec2 p = localPx * 0.145 + velocity * time * 0.24;
    vec2 cell = floor(p);
    vec2 f = fract(p);
    vec2 blend = f * f * (3.0 - 2.0 * f);
    vec2 slope = 6.0 * f * (1.0 - f);
    vec2 k = vec2(127.1, 311.7);
    float a = fract(sin(dot(cell, k)) * 43758.5453);
    float b = fract(sin(dot(cell + vec2(1.0, 0.0), k)) * 43758.5453);
    float c = fract(sin(dot(cell + vec2(0.0, 1.0), k)) * 43758.5453);
    float d = fract(sin(dot(cell + vec2(1.0, 1.0), k)) * 43758.5453);
    return vec2(mix(b - a, d - c, blend.y) * slope.x,
                mix(c - a, d - b, blend.x) * slope.y);
}

vec3 sampleRoughGlassScene(vec2 uv, vec2 logicalSize, float reveal, float roughness) {
    vec3 original = sampleVisualGlassScene(uv, logicalSize, reveal);
    if (roughness <= 0.001) return original;
    vec2 radius = vec2(1.4 + 7.0 * roughness * roughness)
                  / max(uScreen.xy, vec2(1.0));
    vec3 blurred = sampleLiquidScene(uv, logicalSize).rgb;
    vec3 diagonal = 0.5 * (
            sampleLiquidScene(uv + radius, logicalSize).rgb
            + sampleLiquidScene(uv - radius, logicalSize).rgb);
    blurred = mix(blurred, diagonal, 0.72);
    if (roughness > 0.55) {
        vec2 transverse = vec2(radius.x, -radius.y);
        vec3 cross = 0.5 * (
                sampleLiquidScene(uv + transverse, logicalSize).rgb
                + sampleLiquidScene(uv - transverse, logicalSize).rgb);
        blurred = mix(blurred, cross, smoothstep(0.55, 0.98, roughness) * 0.55);
    }
    // Roughness spreads the transmitted radiance. The blurred pyramid already
    // exists, so increase its footprint instead of changing glass opacity.
    // At full roughness no sharp transmission remains even if clarity is high.
    return mix(original, blurred, smoothstep(0.0, 1.0, roughness));
}

vec3 thinFilmReflectance(float filmThicknessNm, float refractiveIndex,
                         float cosine, float strength) {
    if (strength <= 0.001 || filmThicknessNm <= 0.001) return vec3(0.0);
    float incident = clamp(cosine, 0.12, 1.0);
    float filmCosine = sqrt(max(0.0, 1.0 - (1.0 - incident * incident)
                             / (refractiveIndex * refractiveIndex)));
    vec3 wavelengthNm = vec3(650.0, 530.0, 460.0);
    vec3 phase = (12.566370614359172 * refractiveIndex * filmThicknessNm * filmCosine)
                 / wavelengthNm;
    vec3 response = 0.5 + 0.5 * cos(phase);
    float f0 = pow((refractiveIndex - 1.0) / (refractiveIndex + 1.0), 2.0);
    float reflectance = f0 + (1.0 - f0) * pow(1.0 - incident, 5.0);
    // Thin films have weak absolute Fresnel reflectance at normal incidence.
    // A UI-scale contrast boost preserves wavelength/angle variation while
    // making the control observable over ordinary, non-HDR backdrops.
    return response * strength * (0.075 + 0.32 * pow(1.0 - incident, 0.75))
            * (0.75 + 0.25 * clamp(reflectance * 5.0, 0.0, 1.0));
}

void combatantDrawGlass() {
    vec4 screen = uScreen;
    vec2 fbSize = max(screen.xy, vec2(1.0));
    vec2 logicalSize = max(screen.zw, vec2(1.0));
    vec2 logicalScale = logicalSize / fbSize;

    vec2 frag = warpedLocal(v_Local);

    vec2 size = max(v_Rect.zw, vec2(1.0));
    vec2 center = v_Rect.xy + size * 0.5;
    vec2 originalPos = frag - center;
    int glassVariant = int(floor(v_Params8.x + 0.5));
    bool localInteraction = v_Params11.w < 0.0;
    float magnification = clamp(abs(v_Params11.w), 0.65, 1.8);
    uint opticalBits = uint(v_Params6.z);
    float spectralAberration = clamp(v_Params7.x, 0.0, 0.95);
    float opticalThickness = clamp(v_Params2.x, 0.0, 2.5);
    float refractiveIndex = clamp(v_Params2.y, 1.0, 2.0);
    float roughness = clamp(v_Params2.z, 0.0, 1.0);
    float frost = clamp(v_Params7.y, 0.0, 1.0);
    float filmThicknessNm = clamp(v_Params7.z, 0.0, 1200.0);
    float filmStrength = clamp(v_Params7.w, 0.0, 1.0);
    float coatingResponse = float((opticalBits >> 2u) & 63u) / 63.0;
    int chromaticMotion = int(opticalBits & 3u);
    vec2 opticalTiltDeg = vec2(float((opticalBits >> 8u) & 127u) - 64.0,
                               float((opticalBits >> 15u) & 127u) - 64.0) * 0.25;
    bool shapeDeformation = ((opticalBits >> 22u) & 1u) != 0u;
    bool directionalSpecular = ((opticalBits >> 23u) & 1u) != 0u;
    float interactionRadius = clamp(v_Params9.y, 0.0, 2.0);
    vec2 interactionDisplacement = localInteraction ? v_Params10.zw : vec2(0.0);
    // The optical profile selects its local radius by quadrant, including normal estimation.
    vec4 radius = clamp(v_Params, 0.0, 0.5 * min(size.x, size.y));

    float cornerSmoothness;
    float blurAlpha;
    bool squircle;
    float distortStrength = decodeDistort(max(v_TexCoord.y, 0.0), cornerSmoothness, blurAlpha, squircle);
    bool customShape = v_Params6.w > 0.5;
    vec2 halfSize = size * 0.5 - ((squircle || customShape) ? 0.0 : 1.0);

    vec2 deformedPos = localInteraction
            ? deformGlassPoint(originalPos, size, v_Params10.xy,
                               interactionRadius, interactionDisplacement)
            : originalPos;
    vec2 pos = shapeDeformation ? deformedPos : originalPos;

    float selfDistance = glassShapeSDF(pos, halfSize, radius, cornerSmoothness, squircle);
#ifdef COMBATANT_ANALYTIC_CLIP
    vec2 clipPosition = combatantLogicalFragCoord();
    float clipDistance = combatantClipDistance(clipPosition);
    float d = max(selfDistance, clipDistance);
#else
    float d = selfDistance;
#endif

    vec2 dScreenGradient = vec2(
        dFdx(selfDistance) / max(logicalScale.x, 1e-6),
        dFdy(selfDistance) / max(logicalScale.y, 1e-6)
    );
#ifdef COMBATANT_CLIP_NATIVE_COORDS
#ifdef VULKAN
    // Native Vulkan fragment derivatives follow its upper-left viewport origin.
    dScreenGradient.y = -dScreenGradient.y;
#endif
#endif
    vec2 fallbackSdfNormal = safeNormalize(pos, vec2(0.0, -1.0));
    vec2 uvNormal = safeNormalize(dScreenGradient,
            vec2(fallbackSdfNormal.x, -fallbackSdfNormal.y));
    vec2 sdfNormal = vec2(uvNormal.x, -uvNormal.y);

    float aa = max(max(logicalScale.x, logicalScale.y) * 1.35, 0.75);
    float shapeAlpha = 1.0 - smoothstep(-aa * 0.5, aa, d);
    if (shapeAlpha <= 0.001) {
        discard;
    }

    float localRadius = pos.x < 0.0
            ? (pos.y < 0.0 ? radius.x : radius.w)
            : (pos.y < 0.0 ? radius.y : radius.z);
    float opticalInsideDistance = (!customShape && !squircle)
            ? -sdRoundBox(pos, size * 0.5, localRadius)
            : max(-selfDistance, 0.0);
    float liquidBevelPx = max(v_Params8.z * min(size.x, size.y), 0.001);
    if (glassVariant == 4) liquidBevelPx *= 1.65;
    float liquidEdge = 1.0 - smoothstep(0.0, liquidBevelPx, opticalInsideDistance);

    vec2 uv = vec2(
        frag.x / logicalSize.x,
        1.0 - frag.y / logicalSize.y
    );

    vec2 centerUv;
    vec2 liquidOffset = vec2(0.0);
    vec2 p = pos / max(size.y, 1.0);
    vec2 refractNormal = (!customShape && !squircle)
            ? cornerNormal(pos, size * 0.5, localRadius,
                    safeNormalize(p + vec2(0.000001), sdfNormal))
            : sdfNormal;
    if (localInteraction && interactionRadius > 0.0
            && dot(interactionDisplacement, interactionDisplacement) > 1e-8) {
        vec2 stepX = vec2(0.5, 0.0);
        vec2 stepY = vec2(0.0, 0.5);
        vec2 dxp = deformGlassPoint(originalPos + stepX, size, v_Params10.xy,
                                    interactionRadius, interactionDisplacement);
        vec2 dxm = deformGlassPoint(originalPos - stepX, size, v_Params10.xy,
                                    interactionRadius, interactionDisplacement);
        vec2 dyp = deformGlassPoint(originalPos + stepY, size, v_Params10.xy,
                                    interactionRadius, interactionDisplacement);
        vec2 dym = deformGlassPoint(originalPos - stepY, size, v_Params10.xy,
                                    interactionRadius, interactionDisplacement);
        float dxpDistance = (!customShape && !squircle)
                ? sdRoundBox(dxp, size * 0.5, localRadius)
                : glassShapeSDF(dxp, halfSize, radius, cornerSmoothness, squircle);
        float dxmDistance = (!customShape && !squircle)
                ? sdRoundBox(dxm, size * 0.5, localRadius)
                : glassShapeSDF(dxm, halfSize, radius, cornerSmoothness, squircle);
        float dypDistance = (!customShape && !squircle)
                ? sdRoundBox(dyp, size * 0.5, localRadius)
                : glassShapeSDF(dyp, halfSize, radius, cornerSmoothness, squircle);
        float dymDistance = (!customShape && !squircle)
                ? sdRoundBox(dym, size * 0.5, localRadius)
                : glassShapeSDF(dym, halfSize, radius, cornerSmoothness, squircle);
        vec2 gradient = vec2(dxpDistance - dxmDistance, dypDistance - dymDistance);
        if (dot(gradient, gradient) > 1e-8) {
            refractNormal = normalize(mix(refractNormal, normalize(gradient),
                    min(length(deformedPos - originalPos), 1.0)));
        }
    }

    float offsetAmount = liquidEdge * v_Params8.y
            + pow(liquidEdge, 10.0) * v_Params8.w;
    float centerBlend = smoothstep(0.15, 0.45, length(p));
    float bending = (1.0 - 1.0 / refractiveIndex) / (1.0 - 1.0 / 1.46);
    liquidOffset = vec2(refractNormal.x, -refractNormal.y)
            * offsetAmount * centerBlend * opticalThickness * bending;

    vec2 lensUv = (frag - v_Rect.xy) / size;
    vec2 localFilmUv = lensUv;
    vec2 pointerUv = localInteraction ? v_Params10.xy : (uGlassPointer.xy - v_Rect.xy) / size;
    vec2 pointerDeltaPx = (localFilmUv - pointerUv) * size;
    float pointerRadiusPx = max(9.0, min(size.x, size.y) * max(interactionRadius, 0.12));
    float pointerResponse = exp(-dot(pointerDeltaPx, pointerDeltaPx)
                                 / (pointerRadiusPx * pointerRadiusPx));
    float filmActivity = clamp(max(v_Params11.x, v_Params11.y), 0.0, 1.0);
    // The coating remains present while idle; interaction excites it rather
    // than gating its entire existence. Viscosity damps the transient response.
    float viscosity = clamp(v_Params9.z, 0.0, 1.0);
    float reactiveFilm = coatingResponse * (0.30
            + filmActivity * pointerResponse * (0.80 - 0.45 * viscosity));
    float interiorMask = smoothstep(1.5, max(liquidBevelPx, 3.5), opticalInsideDistance);
    vec2 microNormal = vec2(0.0);
    if (frost > 0.001 || roughness > 0.001 || reactiveFilm > 0.001) {
        vec2 localFilmPx = lensUv * size / max(logicalScale, vec2(1e-6));
        microNormal = glassMicroNormal(localFilmPx,
                uGlassClock.x * (0.10 + reactiveFilm * 0.20),
                interactionDisplacement * reactiveFilm);
        float response = (frost * 1.65 + roughness * 0.55
                + reactiveFilm * 3.0) * interiorMask;
        liquidOffset += microNormal * response / fbSize;
    }
    vec2 localUv = (lensUv - 0.5) / magnification + 0.5;
    vec2 mappedPosition = v_Rect.xy + localUv * size;
    centerUv = vec2(mappedPosition.x / logicalSize.x,
                    1.0 - mappedPosition.y / logicalSize.y) + liquidOffset;

    vec2 tiltOffset = vec2(tan(radians(opticalTiltDeg.y)),
                           -tan(radians(opticalTiltDeg.x))) * 0.05;
    centerUv = clamp(centerUv - tiltOffset, vec2(0.001), vec2(0.999));

    float edgeFocus = smoothstep(0.16, 0.96, liquidEdge);
    vec2 refractAxis = safeNormalize(vec2(refractNormal.x, -refractNormal.y), vec2(1.0, 0.0));
    float minLogicalScale = max(min(logicalScale.x, logicalScale.y), 1e-6);
    float bevelWidthFramebufferPx = liquidBevelPx / minLogicalScale;
    float lensSplitLimitPx = min(size.x / max(logicalScale.x, 1e-6),
                                      size.y / max(logicalScale.y, 1e-6)) * 0.42;
    float splitLimitPx = min(bevelWidthFramebufferPx * 0.5, lensSplitLimitPx);
    vec2 rawChroma = liquidOffset * spectralAberration;
    float rawStaticSplitPx = length(rawChroma * fbSize);
    float resolvedStaticSplitPx = splitLimitPx
            * tanh(rawStaticSplitPx / max(splitLimitPx, 0.001));
    vec2 chroma = refractAxis * resolvedStaticSplitPx / fbSize;
    float chromaCoverage = spectralAberration > 0.001 ? 1.0 : 0.0;
    CombatantGlassContext context;
    context.localUv = lensUv;
    context.sizePx = size / max(logicalScale, vec2(1e-6));
    context.framebufferSize = fbSize;
    context.logicalScale = logicalScale;
    context.sceneUv = centerUv;
    context.normal = refractAxis;
    context.shapeNormal = sdfNormal;
    // SDF is in logical pixels. Convert to framebuffer pixels for material edges.
    context.signedDistancePx = selfDistance / max(min(logicalScale.x, logicalScale.y), 1e-6);
    context.pointer = localInteraction ? v_Params10.xy : (uGlassPointer.xy - v_Rect.xy) / size;
    context.velocity = interactionDisplacement;
    context.time = uGlassClock.x;
    context.activity = v_Params11.x;
    context.press = v_Params11.y;
    context.open = v_Params11.z;
    context.edge = liquidEdge;
    context.bevelPx = bevelWidthFramebufferPx;
    context.spectralAberration = spectralAberration;
    context.rawSplitPx = rawStaticSplitPx;
    context.splitLimitPx = lensSplitLimitPx;
    CombatantGlassField field = CombatantGlassField(vec2(0.0), chroma * fbSize,
            chromaCoverage, vec2(0.0), 0.0, 0.0, 0.0);
#ifdef COMBATANT_GLASS_CUSTOM_VISUAL
    combatantGlassVisual(context, field);
    // Capture padding and all custom sampling share the same framebuffer-pixel budget.
    float reach = clamp(uGlassVisualMeta.x, 0.0, 256.0);
    field.offsetPx = clamp(field.offsetPx, vec2(-reach), vec2(reach));
    vec2 remaining = max(vec2(reach) - abs(field.offsetPx), vec2(0.0));
    vec2 baseChromaPx = chroma * fbSize;
    field.edgeChromaPx = baseChromaPx + clamp(field.edgeChromaPx - baseChromaPx, -remaining, remaining);
    field.bodyChromaPx = clamp(field.bodyChromaPx, -remaining, remaining);
#else
    if (chromaticMotion == 1) combatantGlassFlow(context, vec4(1.0), field);
    if (chromaticMotion == 2) combatantGlassImpact(context, vec4(1.0), field);
#endif
    centerUv = clamp(centerUv + field.offsetPx / fbSize, vec2(0.001), vec2(0.999));
    context.sceneUv = centerUv;
    chroma = field.edgeChromaPx / fbSize;
    chromaCoverage = clamp(field.edgeCoverage, 0.0, 1.0);
    vec2 flowChroma = field.bodyChromaPx / fbSize;
    float flowCoverage = clamp(field.bodyCoverage, 0.0, 1.0);
    float flowPhase = clamp(field.spectralPhase, -1.0, 1.0);

    // RGB reconstruction must not read a different background color for only
    // R/B at the final antialiased fragment of the glass silhouette. On a
    // high-contrast backdrop this otherwise draws a one-pixel green/magenta
    // stripe along long horizontal edges (the G sample remains at centerUv).
    // Fade only the spectral offsets over the last ~2 framebuffer pixels;
    // keep the original refraction, blur, magnification and interior chroma.
    float edgeInsidePx = max(-selfDistance, 0.0)
            / max(min(logicalScale.x, logicalScale.y), 1e-6);
    // Limit edge spectral samples by their *actual* displacement. A fixed
    // 2px guard cannot contain large bevel/chromatic settings and produces
    // long green/magenta stripes at the glass boundary.
    float spectralReachPx = max(length(chroma * fbSize), length(flowChroma * fbSize));
    float spectralGuardPx = clamp(1.5 + spectralReachPx * 1.5, 2.0, 18.0);
    float spectralSilhouette = smoothstep(spectralGuardPx * 0.45,
                                        spectralGuardPx, edgeInsidePx);
    float chromaticEnabled = step(0.001, spectralAberration);
    chromaCoverage *= spectralSilhouette * chromaticEnabled;
    flowCoverage *= spectralSilhouette * chromaticEnabled;

    // The native UI already controls blur coverage/opacity independently.
    // Keeping blurAlpha out of the scene-source mix is required for the old
    // glass appearance: it has never meant optical clarity. Clean Reveal is
    // an explicit refraction control; zero keeps the full Kawase blur.
    // The setting spans the full range, even with the pointer outside the lens.
    float localClarity = clamp(v_Params9.w, 0.0, 1.0);
    float viscosityDeviation = viscosity - 0.65;
    // Viscosity can change clarity while the surface is actively responding,
    // but does not change the resting optical density of pre-existing presets.
    float viscousClarity = viscosityDeviation * 0.90
            * filmActivity * pointerResponse;
    float reveal = clamp(localClarity + viscousClarity
            + field.cleanReveal, 0.0, 1.0);
    float scattering = clamp(max(roughness, frost * 0.86 + roughness * 0.55), 0.0, 1.0);
    vec3 centerScene = sampleRoughGlassScene(centerUv, logicalSize, reveal, scattering);
    // Derivatives must be evaluated in uniform fragment control flow.
    float sceneContrast = length(fwidth(centerScene));
    vec3 tint = clamp(v_Color.rgb, 0.0, 1.0);

    float lowerGlassCoverage = stackRegionMask(centerUv, logicalSize)
            * texture(u_StackTexture, centerUv).a;
    float stackedContactShadow = lowerGlassCoverage * pow(liquidEdge, 3.0)
            * clamp(uStackMeta.z, 0.0, 0.4);
    float tintStrength = clamp(v_Params2.w, 0.0, 1.0);
    vec3 finalColor = mix(centerScene, centerScene * tint, tintStrength);
    float bodyTransmission = 1.0;
    if (glassVariant == 2 || glassVariant == 3) {
        float body = smoothstep(0.0, max(liquidBevelPx, 1.0), max(-d, 0.0));
        float absorption = glassVariant == 2 ? 0.19 : 0.09;
        bodyTransmission = 1.0 - absorption * body;
    }
    float edgeBand = edgeFocus * edgeFocus;
    float directionalShade = directionalSpecular
            ? 0.020 + 0.025 * (1.0 - dot(refractNormal, normalize(vec2(-0.48, 0.88)))) * 0.5
            : 0.020;
    float surfaceTransmission = bodyTransmission * (1.0 - edgeBand * directionalShade);
    surfaceTransmission *= 1.0 - frost * 0.11;
    finalColor *= surfaceTransmission;
    float finalAlpha = shapeAlpha * v_Color.a;
    if (finalAlpha <= 0.001) {
        discard;
    }
    if (stackedContactShadow > 0.001) {
        finalColor *= 1.0 - stackedContactShadow;
    }

    vec3 blendBackdrop = texture(u_Texture, uv).rgb;
#ifdef COMBATANT_UI_UNDERLAY
    vec4 blendUi = texture(u_UiUnderlayTexture, uv);
    float blendUiCoverage = clamp(blendUi.a * uUiBackdrop.x, 0.0, 1.0);
    vec3 blendUiColor = blendUi.rgb / max(blendUi.a, 0.0001);
    blendBackdrop = mix(blendBackdrop, blendUiColor, blendUiCoverage);
#endif
#ifdef COMBATANT_GLASS_CUSTOM_BLEND
    finalColor = combatantGlassBlend(context, blendBackdrop, clamp(finalColor, 0.0, 1.0), tint);
#else
    finalColor = combatantResolveBackdropBlend(
            blendBackdrop,
            clamp(finalColor, 0.0, 1.0),
            tint,
            uBlendParams,
            uBlendTone0,
            uBlendTone1
    );
#endif

    if (chromaCoverage > 0.001 && dot(chroma, chroma) > 1e-12) {
        vec3 dispersedScene = vec3(
                sampleRoughGlassScene(centerUv - chroma, logicalSize, reveal, scattering).r,
                centerScene.g,
                sampleRoughGlassScene(centerUv + chroma, logicalSize, reveal, scattering).b);
        vec3 dispersedColor = mix(dispersedScene, dispersedScene * tint, tintStrength)
                * surfaceTransmission;
        if (stackedContactShadow > 0.001) {
            dispersedColor *= 1.0 - stackedContactShadow;
        }
#ifdef COMBATANT_GLASS_CUSTOM_BLEND
        dispersedColor = combatantGlassBlend(context, blendBackdrop, clamp(dispersedColor, 0.0, 1.0), tint);
#else
        dispersedColor = combatantResolveBackdropBlend(
                blendBackdrop, clamp(dispersedColor, 0.0, 1.0), tint,
                uBlendParams, uBlendTone0, uBlendTone1);
#endif
        finalColor = mix(finalColor, dispersedColor, clamp(chromaCoverage, 0.0, 1.0));
    }
    if (flowCoverage > 0.001 && dot(flowChroma, flowChroma) > 1e-12) {
        vec3 flowScene = vec3(
                sampleRoughGlassScene(centerUv - flowChroma, logicalSize, reveal, scattering).r,
                centerScene.g,
                sampleRoughGlassScene(centerUv + flowChroma, logicalSize, reveal, scattering).b);
        // Preserve blurred transmission, but restore the missing RGB displacement
        // contrast from the sharp scene. Keep stacked glass out of this path.
        vec2 sharpCenterUv = clamp(centerUv, vec2(0.001), vec2(0.999));
        vec3 sharpCenter = texture(u_Texture, sharpCenterUv).rgb;
        vec3 sharpSeparated = vec3(
                texture(u_Texture, clamp(centerUv - flowChroma, vec2(0.001), vec2(0.999))).r,
                sharpCenter.g,
                texture(u_Texture, clamp(centerUv + flowChroma, vec2(0.001), vec2(0.999))).b);
        float sceneOnly = 1.0 - stackRegionMask(sharpCenterUv, logicalSize);
        flowScene += (sharpSeparated - sharpCenter) * (0.85 * sceneOnly);

        // Chromatic ripple on otherwise flat imagery; no caustic / luminous overlay.
        float sceneLuma = dot(centerScene, vec3(0.2126, 0.7152, 0.0722));
        // Spectral energy must follow actual scene contrast. A constant color
        // offset turns broad flat backgrounds into visible horizontal lines.
        float contrastGate = smoothstep(0.003, 0.09, sceneContrast);
        float spectralShift = flowPhase * spectralAberration
                * (0.012 + 0.035 * sqrt(clamp(sceneLuma, 0.0, 1.0)))
                * contrastGate * spectralSilhouette;
        flowScene += vec3(spectralShift, 0.0, -spectralShift);
        vec3 flowColor = mix(flowScene, flowScene * tint, tintStrength)
                * surfaceTransmission;
        if (stackedContactShadow > 0.001) {
            flowColor *= 1.0 - stackedContactShadow;
        }
#ifdef COMBATANT_GLASS_CUSTOM_BLEND
        flowColor = combatantGlassBlend(context, blendBackdrop, clamp(flowColor, 0.0, 1.0), tint);
#else
        flowColor = combatantResolveBackdropBlend(
                blendBackdrop, clamp(flowColor, 0.0, 1.0), tint,
                uBlendParams, uBlendTone0, uBlendTone1);
#endif
        finalColor = mix(finalColor, flowColor, clamp(flowCoverage, 0.0, 1.0));
    }
    // Reactive clearcoat is a real surface layer, not an invisible pointer
    // event. Fresnel-like reflection and the micro-normal both respond to it.
    if (coatingResponse > 0.001) {
        float coatingFresnel = pow(clamp(liquidEdge, 0.0, 1.0), 2.0);
        float coatingGlint = coatingResponse * (0.015 + 0.115 * coatingFresnel)
                * (0.78 + 0.22 * pointerResponse * filmActivity);
        finalColor = mix(finalColor, vec3(0.80, 0.91, 1.0), coatingGlint);
    }
    if (filmStrength > 0.001 && filmThicknessNm > 0.001) {
        float surfaceSlope = clamp(liquidEdge * 0.66
                + length(microNormal) * (frost + reactiveFilm) * 0.12, 0.0, 0.90);
        float incidenceCosine = sqrt(max(0.0, 1.0 - surfaceSlope * surfaceSlope));
        vec3 iridescence = thinFilmReflectance(
                filmThicknessNm, refractiveIndex, incidenceCosine, filmStrength);
        finalColor = finalColor * (vec3(1.0) - min(iridescence * 0.45, vec3(0.25)))
                + iridescence * (0.18 + 0.82 * smoothstep(0.05, 0.92, liquidEdge));
    }
#ifdef COMBATANT_GLASS_CUSTOM_SHADE
    finalColor = combatantGlassShade(context, finalColor);
#endif
    fragColor = vec4(clamp(finalColor, 0.0, 1.0), finalAlpha);
}

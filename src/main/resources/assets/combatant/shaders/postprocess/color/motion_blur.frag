#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

layout(location = 0) out vec4 color;

uniform sampler2D u_Texture;
uniform sampler2D u_Depth;

layout (std140) uniform MotionBlurRaster {
    mat4 u_CurrentInverseView;
    mat4 u_CurrentInverseProjection;
    mat4 u_PreviousView;
    mat4 u_PreviousProjection;
    vec4 u_CameraDelta; // xyz = delta, w = unused
    vec4 u_Extent;      // width, height, invW, invH
    vec4 u_Policy;      // strength, maxPixels, minMotionPixels, shutterScale
    vec4 u_Params;      // samples, depthEdgeProtection, depthNdcScale, depthNdcBias
};

layout(location = 0) in vec2 v_TexCoord;

vec3 safeColor(vec3 c) {
    return (any(isnan(c)) || any(isinf(c))) ? vec3(0.0) : max(c, vec3(0.0));
}

float viewDistance(vec2 uv, float depth) {
    if (!(depth > 0.0) || depth > 1.0 || isnan(depth) || isinf(depth)) return 0.0;
    float ndcZ = depth * u_Params.z + u_Params.w;
    vec4 h = u_CurrentInverseProjection * vec4(uv * 2.0 - 1.0, ndcZ, 1.0);
    if (abs(h.w) < 1e-7) return 0.0;
    float d = length(h.xyz / h.w);
    return (isnan(d) || isinf(d)) ? 0.0 : d;
}

void main() {
    vec4 base = textureLod(u_Texture, v_TexCoord, 0.0);
    float depth = textureLod(u_Depth, v_TexCoord, 0.0).r;
    if (!(depth > 0.0) || depth > 1.0 || isnan(depth) || isinf(depth)) {
        color = base;
        return;
    }

    vec2 ndcXY = v_TexCoord * 2.0 - 1.0;
    float ndcZ = depth * u_Params.z + u_Params.w;
    vec4 currentViewH = u_CurrentInverseProjection * vec4(ndcXY, ndcZ, 1.0);
    if (any(isnan(currentViewH)) || any(isinf(currentViewH)) || abs(currentViewH.w) < 1e-7) {
        color = base;
        return;
    }
    vec3 currentViewPos = currentViewH.xyz / currentViewH.w;
    float centerDistance = length(currentViewPos);

    vec3 currentWorldRelative = (u_CurrentInverseView * vec4(currentViewPos, 1.0)).xyz;
    vec3 previousWorldRelative = currentWorldRelative + u_CameraDelta.xyz;
    vec4 previousClip = u_PreviousProjection * u_PreviousView * vec4(previousWorldRelative, 1.0);
    if (any(isnan(previousClip)) || any(isinf(previousClip)) || previousClip.w <= 1e-7) {
        color = base;
        return;
    }

    vec2 previousUv = (previousClip.xy / previousClip.w) * 0.5 + 0.5;
    vec2 velocityUv = v_TexCoord - previousUv;
    if (any(isnan(velocityUv)) || any(isinf(velocityUv))) {
        color = base;
        return;
    }

    vec2 velocityPx = velocityUv * u_Extent.xy;
    velocityPx *= max(0.0, u_Policy.x) * max(0.0, u_Policy.w);

    float lenPx = length(velocityPx);
    float maxPixels = max(0.0, u_Policy.y);
    float minPixels = max(0.0, u_Policy.z);
    if (lenPx > maxPixels && lenPx > 1e-5) {
        velocityPx *= maxPixels / lenPx;
        lenPx = maxPixels;
    }
    if (lenPx < minPixels || maxPixels <= 0.0) {
        color = base;
        return;
    }

    int samples = clamp(int(u_Params.x + 0.5), 4, 32);
    vec2 span = velocityPx * u_Extent.zw;
    vec3 accum = vec3(0.0);
    float weightSum = 0.0;
    float edgeStrength = max(0.0, u_Params.y);

    for (int i = 0; i < 32; ++i) {
        if (i >= samples) break;
        float t = (float(i) + 0.5) / float(samples) - 0.5;
        vec2 suv = v_TexCoord + span * t;
        if (any(lessThan(suv, vec2(0.0))) || any(greaterThan(suv, vec2(1.0)))) continue;

        float sampleDistance = viewDistance(suv, textureLod(u_Depth, suv, 0.0).r);
        float weight = 1.0;
        if (centerDistance > 0.0 && sampleDistance > 0.0) {
            float scale = max(0.05, centerDistance * 0.02);
            weight = 1.0 / (1.0 + edgeStrength * abs(sampleDistance - centerDistance) / scale);
        }
        accum += safeColor(textureLod(u_Texture, suv, 0.0).rgb) * weight;
        weightSum += weight;
    }

    vec3 outRgb = weightSum > 1e-5 ? accum / weightSum : safeColor(base.rgb);
    color = vec4(outRgb, base.a);
}

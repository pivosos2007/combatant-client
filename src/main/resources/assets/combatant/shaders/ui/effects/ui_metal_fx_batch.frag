#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 *
 * Portions of the Plasma shader below are adapted from metal-fx
 * (https://github.com/Jakubantalik/metal-fx), MIT License,
 * Copyright (c) 2026 Jakub Antalik. See UI_KITS_NOTICES.md.
 */

layout(location = 1) in vec4 v_Local;
layout(location = 2) in vec4 v_Color;
layout(location = 3) in vec4 v_Rect;
layout(location = 4) in vec4 v_CornerModes;
layout(location = 5) in vec4 v_CornerExtentX;
layout(location = 6) in vec4 v_CornerExtentY;

layout(location = 0) out vec4 fragColor;

layout(std140) uniform UIBatch {
    vec4 uScreen;
    vec4 uLayer;
};

#include <combatant:shaders/ui/includes/ui_aa.glsl>
#include <combatant:shaders/ui/includes/ui_geometry.glsl>

#ifdef COMBATANT_ANALYTIC_CLIP
#include <combatant:shaders/ui/includes/ui_clip.glsl>
#endif

vec3 mod289(vec3 x) { return x - floor(x * (1.0 / 289.0)) * 289.0; }
vec2 mod289v2(vec2 x) { return x - floor(x * (1.0 / 289.0)) * 289.0; }
vec3 permute(vec3 x) { return mod289((x * 34.0 + 1.0) * x); }

float snoise(vec2 v) {
    const vec4 C = vec4(0.211324865405187, 0.366025403784439,
                        -0.577350269189626, 0.024390243902439);
    vec2 i = floor(v + dot(v, C.yy));
    vec2 x0 = v - i + dot(i, C.xx);
    vec2 i1 = (x0.x > x0.y) ? vec2(1.0, 0.0) : vec2(0.0, 1.0);
    vec4 x12 = x0.xyxy + C.xxzz;
    x12.xy -= i1;
    i = mod289v2(i);
    vec3 p = permute(permute(i.y + vec3(0.0, i1.y, 1.0)) + i.x + vec3(0.0, i1.x, 1.0));
    vec3 m = max(0.5 - vec3(dot(x0, x0), dot(x12.xy, x12.xy), dot(x12.zw, x12.zw)), 0.0);
    m = m * m; m = m * m;
    vec3 x_ = 2.0 * fract(p * C.www) - 1.0;
    vec3 h = abs(x_) - 0.5;
    vec3 ox = floor(x_ + 0.5);
    vec3 a0 = x_ - ox;
    m *= 1.79284291400159 - 0.85373472095314 * (a0 * a0 + h * h);
    vec3 g;
    g.x = a0.x * x0.x + h.x * x0.y;
    g.yz = a0.yz * x12.xz + h.yz * x12.yw;
    return 130.0 * dot(m, g);
}

float fbm(vec2 p, float oct) {
    float val = 0.0, amp = 0.5;
    int n = int(oct);
    for (int i = 0; i < 7; i++) {
        if (i >= n) break;
        val += amp * snoise(p);
        p *= 2.0;
        amp *= 0.5;
    }
    return val;
}

float nfbm(vec2 p, float complexity) {
    return fbm(p, 3.0 + complexity * 4.0);
}

vec3 plasmaPalette(float t, vec3 c1, vec3 c2, vec3 c3, vec3 c4, vec3 c5) {
    t = clamp(t, 0.0, 1.0);
    t = t * t * (3.0 - 2.0 * t);
    float k = 64.0;
    float w1 = exp(-k * t * t);
    float w2 = exp(-k * (t - 0.25) * (t - 0.25));
    float w3 = exp(-k * (t - 0.5) * (t - 0.5));
    float w4 = exp(-k * (t - 0.75) * (t - 0.75));
    float w5 = exp(-k * (t - 1.0) * (t - 1.0));
    float total = w1 + w2 + w3 + w4 + w5 + 0.0001;
    return (c1 * w1 + c2 * w2 + c3 * w3 + c4 * w4 + c5 * w5) / total;
}

vec2 plasmaWarp(vec2 p, float t, float distortion, float complexity) {
    float str = distortion * 2.0;
    return vec2(
        nfbm(p + vec2(t * 0.1, 0.0), complexity),
        nfbm(p + vec2(0.0, t * 0.12) + 5.0, complexity)
    ) * str;
}

vec3 computePlasma(vec2 uv, float aspect, float t, float dist, float cpx,
                   float scale, float intensity, float direction,
                   vec3 c1, vec3 c2, vec3 c3, vec3 c4, vec3 c5) {
    vec2 p = (uv - 0.5) * scale;
    p.x *= aspect;
    p += vec2(cos(direction), sin(direction)) * t * 0.15;
    float freq = 3.0 + cpx * 8.0;
    float val = 0.0;
    val += sin(p.x * freq + t);
    val += sin(p.y * freq + t * 1.3);
    val += sin((p.x + p.y) * freq * 0.7 + t * 0.7);
    val += sin(length(p) * freq * 0.8 - t * 1.5);
    vec2 w = plasmaWarp(p, t, dist, cpx);
    val += (w.x + w.y) * dist;
    val = val * 0.2 * intensity + 0.5;
    return plasmaPalette(clamp(val, 0.0, 1.0), c1, c2, c3, c4, c5);
}

void applyClipAndWrite(vec4 color) {
#ifdef COMBATANT_ANALYTIC_CLIP
    vec2 clipPixel = uScreen.zw / max(uScreen.xy, vec2(1.0));
    color.a *= combatantClipCoverage(combatantClipDistance(combatantLogicalFragCoord()), clipPixel);
#endif
    if (color.a <= 0.001) discard;
    fragColor = color;
}

void main() {
    vec2 logicalScale = uScreen.zw / max(uScreen.xy, vec2(1.0));
    float invW = abs(v_Local.z) > 0.000001 ? v_Local.z : 1.0;
    vec2 fragPx = v_Local.xy / invW;
    vec2 p = fragPx * logicalScale;
    vec2 rectSize = max(v_Rect.zw * logicalScale, vec2(0.0001));
    vec2 origin = v_Rect.xy * logicalScale;
    float radius = max(v_CornerModes.x * logicalScale.x, 0.0);
    int preset = int(clamp(floor(v_CornerModes.y + 0.5), 0.0, 2.0));
    float schemeLight = clamp(v_CornerModes.z, 0.0, 1.0);
    float ringPx = max(v_CornerExtentX.z * logicalScale.x, 0.5);
    float phase = v_CornerExtentX.x;
    float strength = clamp(v_CornerExtentX.y, 0.0, 1.0);
    float scaleMul = max(v_CornerExtentY.x, 0.01);
    float paused = clamp(v_CornerExtentY.y, 0.0, 1.0);
    float reduced = clamp(v_CornerExtentY.w, 0.0, 1.0);

    vec2 center = origin + rectSize * 0.5;
    vec2 q = p - center;
    float dOuter = roundedBoxSdf(q, rectSize * 0.5, radius);
    float aa = analyticAa(dOuter, logicalScale, 0.0);
    float coverage = clamp(0.5 - dOuter / max(aa, 0.0001), 0.0, 1.0);
    if (coverage <= 0.0005) discard;
    float innerRadius = max(radius - ringPx, 0.0);
    vec2 innerHalf = max(rectSize * 0.5 - vec2(ringPx), vec2(0.0001));
    float dInner = roundedBoxSdf(q, innerHalf, innerRadius);
    float innerCoverage = clamp(0.5 - dInner / max(aa, 0.0001), 0.0, 1.0);
    float ringMask = coverage * (1.0 - innerCoverage);
    if (ringMask <= 0.0005) discard;

    vec3 c1, c2, c3, c4, c5;
    float pVignette, pVigOpacity, pBlur, pShaderOpacity, pScale, pSpeed, pIntensity, pDistortion, pComplexity;
    float pDirection = 1.3962634; // 80 degrees
    if (preset == 0) {
        if (schemeLight > 0.5) {
            c1 = vec3(1.0); c2 = vec3(1.0); c3 = vec3(1.0);
            c4 = vec3(1.0, 0.7019608, 0.7019608); c5 = vec3(0.6784314);
            pScale = 2.5; pVignette = 0.24; pVigOpacity = 0.16;
        } else {
            c1 = vec3(0.0); c2 = vec3(0.6666667, 0.9098039, 1.0);
            c3 = vec3(0.772549, 0.9960784, 0.6196078); c4 = vec3(0.9686275, 0.5333334, 0.5529412);
            c5 = vec3(0.0509804);
            pScale = 1.6; pVignette = 0.26; pVigOpacity = 0.6;
        }
        pSpeed = 1.2; pIntensity = 2.0; pDistortion = 0.3; pComplexity = 0.68;
        pBlur = 1.0; pShaderOpacity = 1.0;
    } else if (preset == 1) {
        if (schemeLight > 0.5) {
            c1 = vec3(0.9647059, 0.9647059, 0.9647059); c2 = vec3(1.0); c3 = vec3(1.0);
            c4 = vec3(0.9686275, 0.9686275, 0.9686275); c5 = vec3(0.7882353, 0.7882353, 0.7882353);
            pScale = 2.5; pVignette = 0.2; pVigOpacity = 0.26;
        } else {
            c1 = vec3(0.0); c2 = vec3(0.8705882); c3 = vec3(0.454902, 0.4470588, 0.4392157);
            c4 = vec3(0.8980392); c5 = vec3(0.0509804);
            pScale = 2.5; pVignette = 0.26; pVigOpacity = 0.6;
        }
        pSpeed = 1.2; pIntensity = 2.0; pDistortion = 0.3; pComplexity = 0.68;
        pBlur = 1.0; pShaderOpacity = schemeLight > 0.5 ? 1.0 : 0.88;
    } else {
        if (schemeLight > 0.5) {
            c1 = vec3(1.0, 0.972549, 0.8823529); c2 = vec3(1.0, 0.9843137, 0.8784314);
            c3 = vec3(1.0); c4 = vec3(1.0, 0.9647059, 0.8392157);
            c5 = vec3(0.8235294, 0.7803922, 0.654902);
            pScale = 2.5; pVignette = 0.22; pVigOpacity = 0.24;
        } else {
            c1 = vec3(0.0); c2 = vec3(1.0); c3 = vec3(1.0);
            c4 = vec3(0.9686275, 0.8313726, 0.5333334); c5 = vec3(0.0509804);
            pScale = 2.5; pVignette = 0.26; pVigOpacity = 0.6;
        }
        pSpeed = schemeLight > 0.5 ? 1.2 : 1.0;
        pIntensity = 2.0; pDistortion = 0.3; pComplexity = 0.68;
        pBlur = 1.0; pShaderOpacity = schemeLight > 0.5 ? 1.0 : 0.92;
    }

    vec2 uv = (p - origin) / rectSize;
    float aspect = rectSize.x / max(rectSize.y, 0.0001);
    float time = (reduced > 0.5 || paused > 0.5) ? 0.0 : phase * 6.0;
    time *= pSpeed;
    float dist = pDistortion;
    float cpx = pComplexity;
    float blur = pBlur * scaleMul;
    vec3 col;
    if (blur < 0.01) {
        col = computePlasma(uv, aspect, time, dist, cpx, pScale / scaleMul, pIntensity, pDirection, c1, c2, c3, c4, c5);
    } else {
        float r = blur * 0.02;
        col = computePlasma(uv, aspect, time, dist, cpx, pScale / scaleMul, pIntensity, pDirection, c1, c2, c3, c4, c5) * 0.4;
        col += computePlasma(uv + vec2(r, 0.0), aspect, time, dist, cpx, pScale / scaleMul, pIntensity, pDirection, c1, c2, c3, c4, c5) * 0.15;
        col += computePlasma(uv - vec2(r, 0.0), aspect, time, dist, cpx, pScale / scaleMul, pIntensity, pDirection, c1, c2, c3, c4, c5) * 0.15;
        col += computePlasma(uv + vec2(0.0, r), aspect, time, dist, cpx, pScale / scaleMul, pIntensity, pDirection, c1, c2, c3, c4, c5) * 0.15;
        col += computePlasma(uv - vec2(0.0, r), aspect, time, dist, cpx, pScale / scaleMul, pIntensity, pDirection, c1, c2, c3, c4, c5) * 0.15;
    }
    col = pow(max(col, vec3(0.0)), vec3(1.3));
    float edgeDist = min(min(uv.x, 1.0 - uv.x), min(uv.y, 1.0 - uv.y));
    float vigPx = 40.0 / max(min(rectSize.x, rectSize.y), 1.0);
    float vigRange = vigPx * (1.0 + pVignette * 3.0);
    float vig = edgeDist * edgeDist / max(vigRange * vigRange, 0.000001);
    vig = smoothstep(0.0, 1.0, vig);
    col *= mix(1.0, vig, pVignette * pVigOpacity);
    float alpha = strength * pShaderOpacity * ringMask * v_Color.a;
    applyClipAndWrite(vec4(clamp(col, 0.0, 1.0), clamp(alpha, 0.0, 1.0)));
}

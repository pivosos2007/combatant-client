#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 *
 * Native fragment implementation of the Cult UI Grid Beam canvas:
 * glowing horizontal/vertical lines, elongated bloom and intersection highlights.
 */

layout(location = 1) in vec4 v_Local;
layout(location = 2) in vec4 v_Color;
layout(location = 3) in vec4 v_Rect;
layout(location = 4) in vec4 v_Params;
layout(location = 5) in vec4 v_Params2;
layout(location = 6) in vec4 v_Params3;
layout(location = 7) in vec4 v_Params4;
layout(location = 8) in vec4 v_Params5;
layout(location = 9) in vec4 v_Params6;
layout(location = 10) in vec4 v_Params7;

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

const int MAX_GRID = 16;

vec2 gridLocal(vec4 local) {
    float invW = abs(local.z) > 0.000001 ? local.z : 1.0;
    return local.xy / invW;
}

vec4 gridOver(vec4 dst, vec3 color, float alpha) {
    float a = clamp(alpha, 0.0, 1.0);
    if (a <= 0.0001) return dst;
    float outA = a + dst.a * (1.0 - a);
    if (outA <= 0.00001) return vec4(0.0);
    vec3 rgb = (color * a + dst.rgb * dst.a * (1.0 - a)) / outA;
    return vec4(rgb, outA);
}

vec3 unpackRgb(float packed) {
    float v = floor(packed + 0.5);
    float r = mod(floor(v / 65536.0), 256.0);
    float g = mod(floor(v / 256.0), 256.0);
    float b = mod(v, 256.0);
    return vec3(r, g, b) / 255.0;
}

float lineProfile(float t) {
    if (t <= 0.12) return mix(0.0, 0.4, t / 0.12);
    if (t <= 0.35) return mix(0.4, 0.8, (t - 0.12) / 0.23);
    if (t <= 0.5) return mix(0.8, 1.0, (t - 0.35) / 0.15);
    if (t <= 0.65) return mix(1.0, 0.8, (t - 0.5) / 0.15);
    if (t <= 0.88) return mix(0.8, 0.4, (t - 0.65) / 0.23);
    return mix(0.4, 0.0, (t - 0.88) / 0.12);
}

float paletteOpacity(int variant, int index, float schemeLight) {
    bool light = schemeLight > 0.5;
    if (variant == 1) return (index % 2 == 0) ? (light ? 0.13 : 0.16) : (light ? 0.10 : 0.13);
    return (index % 2 == 0) ? (light ? 0.28 : 0.38) : (light ? 0.24 : 0.35);
}

float beamGaussX(float dx, float length) {
    float x = dx / max(length, 0.0001);
    return exp(-2.2 * x * x);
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
    vec2 fragPx = gridLocal(v_Local);
    vec2 p = fragPx * logicalScale;
    vec2 rectSize = max(v_Rect.zw * logicalScale, vec2(0.0001));
    vec2 origin = v_Rect.xy * logicalScale;
    vec2 local = p - origin;
    if (local.x < 0.0 || local.y < 0.0 || local.x > rectSize.x || local.y > rectSize.y) discard;

    float radius = max(v_Params.x * logicalScale.x, 0.0);
    float rows = max(2.0, floor(v_Params.y + 0.5));
    float cols = max(2.0, floor(v_Params.z + 0.5));
    float phase = v_Params.w;
    float duration = max(v_Params2.x, 0.05);
    float strength = clamp(v_Params2.y, 0.0, 1.0);
    float breathe = clamp(v_Params2.z, 0.0, 1.0);
    float schemeLight = clamp(v_Params2.w, 0.0, 1.0);
    int variant = int(clamp(floor(v_Params3.x + 0.5), 0.0, 3.0));
    float beamActive = v_Params3.y;
    float reducedMotion = v_Params3.z;
    if (beamActive < 0.5 || strength <= 0.0001) discard;

    vec2 center = origin + rectSize * 0.5;
    float d = roundedBoxSdf(p - center, rectSize * 0.5, radius);
    float aa = analyticAa(d, logicalScale, 0.0);
    float coverage = clamp(0.5 - d / max(aa, 0.0001), 0.0, 1.0);
    if (coverage <= 0.0005) discard;

    float hc[6] = float[6](v_Params4.x, v_Params4.y, v_Params4.z, v_Params4.w, v_Params5.x, v_Params5.y);
    float vc[6] = float[6](v_Params5.z, v_Params5.w, v_Params6.x, v_Params6.y, v_Params6.z, v_Params6.w);
    float elapsed = reducedMotion > 0.5 ? 0.0 : phase * 6.0;
    float startupFade = reducedMotion > 0.5 ? 1.0 : smoothstep(0.0, 0.8, elapsed);
    float beamStrength = strength * startupFade;
    float br = breathe > 0.5
            ? 0.85 + 0.3 * sin(elapsed * 1.4) + 0.1 * sin(elapsed *2.3)
            : 1.0;
    float cellW = rectSize.x / cols;
    float cellH = rectSize.y / rows;

    vec4 dst = vec4(0.0);

    for (int r = 1; r < MAX_GRID; r++) {
        if (float(r) >= rows) break;
        float y = float(r) * cellH;
        int pi = r % 6;
        vec3 col = unpackRgb(hc[pi]);
        float op = paletteOpacity(variant, r, schemeLight);
        float speed = 1.0 + float(r % 3) * 0.12;
        float offset = float(r) * 0.21 + float(r % 2) * 0.35;
        float t = fract((elapsed * speed) / duration + offset);
        float x = t * rectSize.x;
        float edgeMargin = min(cellW * 0.75, 96.0);
        float edgeFade = smoothstep(0.0, edgeMargin, x) * smoothstep(0.0, edgeMargin, rectSize.x - x);
        float bloomLen = cellW * 0.6 * br;
        float dx = local.x - x;
        float dy = local.y - y;
        float bloom = beamGaussX(dx, bloomLen * 1.6) * exp(-(dy * dy) / 18.0);
        dst = gridOver(dst, col, op * 0.30 * beamStrength * bloom * edgeFade);
        float coreLen = cellW * 0.55 * br;
        float u = (dx + coreLen) / max(2.0 * coreLen, 0.0001);
        if (u > 0.0 && u < 1.0) {
            float profile = lineProfile(u);
            vec3 lineColor = mix(col, min(col + vec3(0.392, 0.392, 0.392), vec3(1.0)), profile * 0.85);
            float lineAlpha = op * profile * beamStrength * exp(-(dy * dy) / 2.2) * 0.92 * edgeFade;
            dst = gridOver(dst, lineColor, lineAlpha);
        }
    }

    for (int c = 1; c < MAX_GRID; c++) {
        if (float(c) >= cols) break;
        float x = float(c) * cellW;
        int pi = c % 6;
        vec3 col = unpackRgb(vc[pi]);
        float op = paletteOpacity(variant, c, schemeLight);
        float speed = 1.0 + float(c % 3) * 0.10;
        float offset = float(c) * 0.26 + float(c % 2) * 0.40;
        float t = fract((elapsed * speed) / (duration * 1.2) + offset);
        float y = t * rectSize.y;
        // Vertical beams run longer and stay near the full column height so wide data tables
        // read clear column separators rather than tiny moving specks.
        float edgeMargin = min(cellH * 0.35, 28.0);
        float edgeFade = smoothstep(0.0, edgeMargin, y) * smoothstep(0.0, edgeMargin, rectSize.y - y);
        float bloomLen = max(cellH * 0.95, 44.0) * br;
        float dx = local.x - x;
        float dy = local.y - y;
        float bloom = beamGaussX(dy, bloomLen * 1.6) * exp(-(dx * dx) / 20.0);
        dst = gridOver(dst, col, op * 0.34 * beamStrength * bloom * edgeFade);
        float coreLen = max(cellH * 1.05, 50.0) * br;
        float u = (dy + coreLen) / max(2.0 * coreLen, 0.0001);
        if (u > 0.0 && u < 1.0) {
            float profile = lineProfile(u);
            vec3 lineColor = mix(col, min(col + vec3(0.392, 0.392, 0.392), vec3(1.0)), profile * 0.85);
            float lineAlpha = op * profile * beamStrength * exp(-(dx * dx) / 2.4) * 1.04 * edgeFade;
            dst = gridOver(dst, lineColor, lineAlpha);
        }
    }

    for (int r = 1; r < MAX_GRID; r++) {
        if (float(r) >= rows) break;
        float y = float(r) * cellH;
        int hpi = r % 6;
        vec3 hcol = unpackRgb(hc[hpi]);
        float hspeed = 1.0 + float(r % 3) * 0.12;
        float hoff = float(r) * 0.21 + float(r % 2) * 0.35;
        float hx = fract((elapsed * hspeed) / duration + hoff) * rectSize.x;
        for (int c = 1; c < MAX_GRID; c++) {
            if (float(c) >= cols) break;
            float x = float(c) * cellW;
            int vpi = c % 6;
            vec3 vcol = unpackRgb(vc[vpi]);
            float vspeed = 1.0 + float(c % 3) * 0.10;
            float voff = float(c) * 0.26 + float(c % 2) * 0.40;
            float vy = fract((elapsed * vspeed) / (duration * 1.2) + voff) * rectSize.y;
            float ph = exp(-((hx - x) / cellW) * ((hx - x) / cellW) / 0.125);
            float pv = exp(-((vy - y) / cellH) * ((vy - y) / cellH) / 0.125);
            float prox = ph * pv;
            if (prox > 0.05) {
                float fx = local.x - x;
                float fy = local.y - y;
                float fr = max(3.5 * sqrt(prox) * logicalScale.x, 0.6);
                float glow = exp(-(fx * fx + fy * fy) / (2.0 * fr * fr));
                vec3 mixColor = (hcol + vcol) * 0.5;
                vec3 flash = min(mixColor + vec3(0.55), vec3(1.0));
                float hMargin = min(cellW * 0.75, 96.0);
                float vMargin = min(cellH * 0.75, 96.0);
                float hEdge = smoothstep(0.0, hMargin, hx) * smoothstep(0.0, hMargin, rectSize.x - hx);
                float vEdge = smoothstep(0.0, vMargin, vy) * smoothstep(0.0, vMargin, rectSize.y - vy);
                float alpha = prox * 0.6 * beamStrength * glow * hEdge * vEdge;
                dst = gridOver(dst, mix(flash, mixColor, glow * 0.6), alpha);
            }
        }
    }

    if (dst.a <= 0.0005) discard;
    applyClipAndWrite(vec4(clamp(dst.rgb, 0.0, 1.0), clamp(dst.a * coverage * v_Color.a, 0.0, 1.0)));
}

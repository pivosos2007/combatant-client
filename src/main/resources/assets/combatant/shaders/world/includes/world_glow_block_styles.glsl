/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
#ifndef COMBATANT_WORLD_GLOW_BLOCK_STYLES_GLSL
#define COMBATANT_WORLD_GLOW_BLOCK_STYLES_GLSL

#include <combatant:shared/scene_color.glsl>

struct CombatantBlockGlow {
    vec3 rgb;
    float alpha;
};

float combatantBlockHue(vec3 color) {
    vec3 c = max(color, vec3(0.0));
    float maxC = max(c.r, max(c.g, c.b));
    float minC = min(c.r, min(c.g, c.b));
    float delta = maxC - minC;
    if (delta <= 1.0e-5) return 0.0;
    float hue;
    if (maxC == c.r) hue = mod((c.g - c.b) / delta, 6.0);
    else if (maxC == c.g) hue = (c.b - c.r) / delta + 2.0;
    else hue = (c.r - c.g) / delta + 4.0;
    return fract(hue / 6.0);
}

vec3 combatantBlockHsv2Rgb(vec3 c) {
    vec4 K = vec4(1.0, 2.0 / 3.0, 1.0 / 3.0, 3.0);
    vec3 p = abs(fract(c.xxx + K.xyz) * 6.0 - K.www);
    return c.z * mix(K.xxx, clamp(p - K.xxx, 0.0, 1.0), c.y);
}

CombatantBlockGlow combatantBlockGlowStyle(int preset, vec3 base, vec3 hot, vec2 faceUV, vec3 localPos,
                                           float seconds, float accent, float glow, float fillAlpha,
                                           float fade, float pulseWidth,
                                           bool distortion, bool chromatic) {
    float t = seconds;
    float dist3D = length(localPos);
    vec2 edgeDist = min(faceUV, vec2(1.0) - faceUV);
    float edgeFactor = 1.0 - smoothstep(0.001, 0.12, min(edgeDist.x, edgeDist.y));
    float fadeWeight = 0.12 + 0.88 * clamp(fade, 0.0, 1.0);
    float edgeMask = edgeFactor * fadeWeight;
    float accentMix = clamp(accent, 0.0, 1.0);
    float ripple = distortion ? sin(dist3D * 12.0 - t * 4.0) * 0.08 : 0.0;
    vec3 alt = mix(base.gbr, hot, 0.15 + accentMix * 0.15);

    vec3 rgb;
    float alpha;
    if (preset == 6) { // Pulse Wave
        float waveCycle = mod(t, 1.8);
        float ringDist = abs(dist3D - waveCycle + ripple);
        float ringWidth = max(0.04, pulseWidth * 0.22);
        float ringGlow = 1.0 - smoothstep(0.0, ringWidth, ringDist);
        float innerFill = waveCycle > 0.0001
                ? (1.0 - smoothstep(0.0, waveCycle, dist3D)) * 0.35 * (1.0 - waveCycle / 1.8)
                : 0.0;
        float edgeLight = edgeMask * (0.6 + accentMix * 0.5);
        if (chromatic) {
            float chromaR = 1.0 - smoothstep(0.0, ringWidth,
                    abs(dist3D - waveCycle + ripple + 0.04));
            float chromaB = 1.0 - smoothstep(0.0, ringWidth,
                    abs(dist3D - waveCycle + ripple - 0.04));
            rgb = (base * chromaR * 1.5 + base * ringGlow + alt * chromaB * 1.5
                    + base * innerFill + base * edgeLight * 0.6) * glow;
        } else {
            float waveStrength = (ringGlow * 2.2 + innerFill + edgeLight) * glow;
            rgb = mix(base, hot, clamp(ringGlow * 0.7, 0.0, 1.0)) * waveStrength;
        }
        alpha = (ringGlow * 0.75 + innerFill * 0.5 + edgeMask * 0.4 + fillAlpha * 0.4) * glow;
    } else if (preset == 7) { // Cosmos
        vec2 q = vec2(localPos.x + localPos.y + ripple, localPos.z + localPos.y) * 2.5;
        for (int i = 1; i <= 8; i++) {
            float fi = float(i);
            q.x += 0.5 / fi * cos(fi * 2.2 * q.y + t);
            q.y += 0.5 / fi * cos(fi * 1.6 * q.x + t);
        }
        float cosmosIntensity = 0.12 / max(0.01, abs(sin(t - q.y - q.x)));
        vec3 cosmosColor = mix(base, alt, clamp(sin(q.x + q.y) * 0.5 + 0.5, 0.0, 1.0));
        rgb = cosmosColor * cosmosIntensity * glow
                + mix(base, hot, 0.35) * edgeMask * (1.2 + accentMix * 0.6) * glow;
        alpha = (cosmosIntensity * 0.5 + edgeMask * 0.4 + fillAlpha) * 0.8;
    } else if (preset == 8) { // Neon Glow
        float neonEdge = pow(edgeFactor, 0.8) * (1.8 + accentMix * 0.5) * fadeWeight;
        float centerSoftGlow = (1.0 - smoothstep(0.0, 0.9, dist3D)) * 0.4;
        float pulseAnim = sin(t * 3.0) * 0.15 + 0.85;
        vec3 tint = mix(base, hot, clamp(edgeMask * 0.35, 0.0, 1.0));
        rgb = tint * (neonEdge + centerSoftGlow + 0.2 + accentMix * 0.1) * glow * pulseAnim;
        alpha = (neonEdge * 0.7 + centerSoftGlow * 0.3 + fillAlpha) * pulseAnim;
    } else if (preset == 9) { // Rainbow Wave (hue seeded by AnimatedRenderColors base)
        float baseHue = combatantBlockHue(base);
        float hue = fract(baseHue + (localPos.x + localPos.y + localPos.z) * 0.35 + t * 0.3 + ripple);
        vec3 rainbow = combatantMaterialColor(combatantBlockHsv2Rgb(vec3(hue, 0.85, 1.0)));
        vec3 waveColor = mix(rainbow, base, 0.22);
        float wavePulse = sin(dist3D * 6.0 - t * 4.0) * 0.5 + 0.5;
        rgb = waveColor * (1.0 + wavePulse * 0.6 + edgeMask * (1.0 + accentMix * 0.5)) * glow;
        alpha = wavePulse * 0.4 + edgeMask * 0.5 + fillAlpha;
    } else if (preset == 10) { // Cyber Grid
        float gridY = step(0.85, fract(faceUV.y * 8.0));
        float gridX = step(0.85, fract(faceUV.x * 8.0));
        float grid = max(gridX, gridY);
        float scanline = sin((localPos.y + localPos.x + ripple) * 24.0 - t * 6.0);
        float scan = max(0.0, scanline);
        float cyberGlow = (grid * (1.2 + accentMix * 0.5) + scan * 0.8 + edgeMask * 1.5) * glow;
        rgb = mix(base, hot, clamp(grid * 0.4 + accentMix * 0.1, 0.0, 1.0)) * cyberGlow;
        alpha = grid * 0.5 + scan * 0.3 + edgeMask * 0.6 + fillAlpha * 0.4;
    } else { // Clean
        float rim = edgeMask * (0.8 + accentMix * 0.5);
        rgb = mix(base, hot, clamp(edgeMask * 0.35 + accentMix * 0.12, 0.0, 1.0)) * (1.0 + rim) * glow;
        alpha = fillAlpha + edgeMask * 0.4;
    }

    return CombatantBlockGlow(rgb, clamp(alpha, 0.0, 0.95));
}
#endif

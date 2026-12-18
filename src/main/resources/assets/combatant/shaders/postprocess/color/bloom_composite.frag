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

layout (std140) uniform BloomComposite {
    vec4 u_Screen; // invW, invH, radius, threshold
    vec4 u_Bloom;  // tintR, tintG, tintB, intensity
    vec4 u_Knee;   // softKnee, hdrMode, 0, 0
};

layout(location = 0) in vec2 v_TexCoord;

float luminance(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

float karisWeight(vec3 c) {
    return 1.0 / (1.0 + luminance(max(c, vec3(0.0))));
}

vec3 extractBright(vec3 c, float threshold, float knee) {
    vec3 safe = (any(isnan(c)) || any(isinf(c))) ? vec3(0.0) : max(c, vec3(0.0));
    float br = max(safe.r, max(safe.g, safe.b));
    float soft = br - threshold + knee;
    soft = clamp(soft, 0.0, 2.0 * knee);
    soft = (soft * soft) / max(4.0 * knee, 1e-5);
    float contrib = max(soft, br - threshold) / max(br, 1e-5);
    return safe * max(contrib, 0.0);
}

vec3 sampleBright(vec2 uv, float threshold, float knee) {
    vec2 clamped = clamp(uv, vec2(0.0), vec2(1.0));
    return extractBright(textureLod(u_Texture, clamped, 0.0).rgb, threshold, knee);
}

void main() {
    vec4 base = textureLod(u_Texture, v_TexCoord, 0.0);
    float intensity = max(u_Bloom.a, 0.0);
    if (intensity <= 0.0001) {
        color = base;
        return;
    }

    float threshold = max(u_Screen.w, 0.0);
    float knee = max(threshold * clamp(u_Knee.x, 0.0, 1.0), 1e-4);
    vec2 texel = u_Screen.xy * max(u_Screen.z, 0.5);

    // 13-tap Karis-averaged filter (center + 4 inner diagonals + 4 cardinal + 4 outer corners)
    vec3 c0 = sampleBright(v_TexCoord, threshold, knee);

    vec3 d0 = sampleBright(v_TexCoord + vec2(-texel.x, -texel.y), threshold, knee);
    vec3 d1 = sampleBright(v_TexCoord + vec2( texel.x, -texel.y), threshold, knee);
    vec3 d2 = sampleBright(v_TexCoord + vec2(-texel.x,  texel.y), threshold, knee);
    vec3 d3 = sampleBright(v_TexCoord + vec2( texel.x,  texel.y), threshold, knee);

    vec2 outer = texel * 2.0;
    vec3 e0 = sampleBright(v_TexCoord + vec2(-outer.x, 0.0), threshold, knee);
    vec3 e1 = sampleBright(v_TexCoord + vec2( outer.x, 0.0), threshold, knee);
    vec3 e2 = sampleBright(v_TexCoord + vec2(0.0, -outer.y), threshold, knee);
    vec3 e3 = sampleBright(v_TexCoord + vec2(0.0,  outer.y), threshold, knee);

    vec3 f0 = sampleBright(v_TexCoord + vec2(-outer.x, -outer.y), threshold, knee);
    vec3 f1 = sampleBright(v_TexCoord + vec2( outer.x, -outer.y), threshold, knee);
    vec3 f2 = sampleBright(v_TexCoord + vec2(-outer.x,  outer.y), threshold, knee);
    vec3 f3 = sampleBright(v_TexCoord + vec2( outer.x,  outer.y), threshold, knee);

    vec3 g0 = (d0 + d1 + d2 + d3) * 0.25;
    vec3 g1 = (c0 + e0 + e1 + e2 + e3) * 0.2;
    vec3 g2 = (f0 + f1 + f2 + f3) * 0.25;

    float w0 = karisWeight(g0) * 0.5;
    float w1 = karisWeight(g1) * 0.35;
    float w2 = karisWeight(g2) * 0.15;
    vec3 bloom = (g0 * w0 + g1 * w1 + g2 * w2) / max(w0 + w1 + w2, 1e-5);

    vec3 safeBase = (any(isnan(base.rgb)) || any(isinf(base.rgb))) ? vec3(0.0) : max(base.rgb, vec3(0.0));
    vec3 result = safeBase + bloom * u_Bloom.rgb * intensity;
    if (u_Knee.y < 0.5) {
        result = clamp(result, 0.0, 1.0);
    }
    color = vec4(result, base.a);
}

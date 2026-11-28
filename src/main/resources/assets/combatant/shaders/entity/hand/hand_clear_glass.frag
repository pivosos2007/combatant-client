#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

layout(location = 0) in vec2 v_TexCoord;
layout(location = 0) out vec4 fragColor;

uniform sampler2D u_Src;
uniform sampler2D u_Scene;
uniform sampler2D u_Mask;

layout(std140) uniform HandClearGlass {
    vec4 u_Tint;
    vec4 u_Optics; // saturation, white lift, UV distortion, tint amount
    vec4 u_Frame; // palette time, blur radius px, halo radius px, reserved
    vec4 u_Glow;
    vec4 u_Shadow;
    vec4 u_Effects; // glow strength, shadow strength, reserved, reserved
    vec4 u_PaletteEnd;
    vec4 u_PaletteOptions;
};

#include <combatant:shaders/entity/hand/includes/hand_palette.glsl>
#include <combatant:shared/scene_color.glsl>

const vec3 LUMA = vec3(0.299, 0.587, 0.114);

float maskAt(vec2 uv) {
    vec4 m = texture(u_Mask, clamp(uv, vec2(0.0), vec2(1.0)));
    return max(m.a, max(m.r, max(m.g, m.b)));
}

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float glassNoise(vec2 p) {
    vec2 cell = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash21(cell), hash21(cell + vec2(1.0, 0.0)), f.x),
               mix(hash21(cell + vec2(0.0, 1.0)), hash21(cell + vec2(1.0)), f.x), f.y);
}

vec3 sceneAt(vec2 uv) {
    return texture(u_Scene, clamp(uv, vec2(0.0), vec2(1.0))).rgb;
}

vec3 filteredScene(vec2 uv, vec2 texel, float radius) {
    vec3 center = sceneAt(uv);
    if (radius <= 0.01) return center;
    vec2 d = texel * radius;
    vec2 a = d * 0.45;
    vec3 result = center * 0.16;
    result += (sceneAt(uv + vec2(a.x, 0.0)) + sceneAt(uv - vec2(a.x, 0.0))
             + sceneAt(uv + vec2(0.0, a.y)) + sceneAt(uv - vec2(0.0, a.y))) * 0.14;
    result += (sceneAt(uv + d * 0.7071) + sceneAt(uv - d * 0.7071)
             + sceneAt(uv + vec2(d.x, -d.y) * 0.7071)
             + sceneAt(uv + vec2(-d.x, d.y) * 0.7071)) * 0.07;
    return result;
}

float haloCoverage(vec2 uv, vec2 texel, float mask) {
    vec2 d = texel * u_Frame.z;
    float nearMask = maskAt(uv + vec2(d.x * 0.4, 0.0))
                   + maskAt(uv - vec2(d.x * 0.4, 0.0))
                   + maskAt(uv + vec2(0.0, d.y * 0.4))
                   + maskAt(uv - vec2(0.0, d.y * 0.4));
    vec2 q = d * 0.7071;
    float farMask = maskAt(uv + q) + maskAt(uv - q)
                  + maskAt(uv + vec2(q.x, -q.y)) + maskAt(uv + vec2(-q.x, q.y));
    return clamp((nearMask * 0.175 + farMask * 0.075) * (1.0 - mask), 0.0, 1.0);
}

void main() {
    vec2 uv = v_TexCoord;
    vec2 texel = 1.0 / vec2(textureSize(u_Mask, 0));
    vec4 base = texture(u_Src, uv);
    float mask = clamp(maskAt(uv), 0.0, 1.0);
    vec3 color = base.rgb;
    if (mask > 0.001 && u_Tint.a > 0.0) {
        // Scene and mask use the same fullscreen UV convention in both backends.
        vec2 warped = uv;
        if (u_Optics.z > 0.0) {
            float noise = glassNoise(uv * 22.0) * 2.0 - 1.0;
            warped += vec2(noise * u_Optics.z);
        }
        vec3 reflected = filteredScene(warped, texel, u_Frame.y);
        float luma = dot(reflected, LUMA);
        reflected = max(mix(vec3(luma), reflected, u_Optics.x), vec3(0.0));
#ifdef COMBATANT_SCENE_LINEAR_COLOR
        vec3 white = max(vec3(1.0), reflected);
#else
        vec3 white = vec3(1.0);
#endif
        vec3 lit = mix(reflected, white, clamp(luma, 0.0, 1.0) * u_Optics.y);
        vec3 tint = combatantMaterialColor(handPaletteColor(uv, u_Frame.x, u_Tint,
                                            u_PaletteEnd, u_PaletteOptions).rgb);
        vec3 glass = mix(lit, lit * tint, u_Optics.w);
        color = mix(color, glass, mask * u_Tint.a);
    }
    if (mask < 0.999 && u_Frame.z > 0.0 &&
            (u_Glow.a * u_Effects.x > 0.0 || u_Shadow.a * u_Effects.y > 0.0)) {
        float halo = haloCoverage(uv, texel, mask);
        color = mix(color, combatantMaterialColor(u_Shadow.rgb), clamp(halo * u_Shadow.a * u_Effects.y, 0.0, 1.0));
        color += combatantMaterialColor(u_Glow.rgb) * halo * u_Glow.a * u_Effects.x;
    }
    fragColor = vec4(combatantMaterialOutput(color), base.a);
}

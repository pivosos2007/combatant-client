#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#include <combatant:shared/scene_color.glsl>
uniform sampler2D u_Texture;
layout(std140) uniform HitBubbles {
    vec4 u_Frame;    // count, aspect, time, maximum radius
    vec4 u_Material; // displacement, turbulence, saturation, tint
    vec4 u_Colors[4];
    vec4 u_Ripples[16]; // screen center, normalized age, unused
};
layout(location = 0) in vec2 v_TexCoord;
layout(location = 0) out vec4 color;
const float PI = 3.141592653589793;
const float TAU = 6.283185307179586;

vec3 angularTint(float angle) {
    float phase = fract(angle / TAU) * 4.0;
    int a = int(phase);
    vec4 tint = mix(u_Colors[a], u_Colors[(a + 1) % 4], fract(phase));
    return combatantMaterialColor(tint.rgb) * tint.a;
}

void main() {
    vec2 uv = v_TexCoord;
    float aspect = u_Frame.y;
    float time = u_Frame.z;
    float size = u_Frame.w;
    float width = clamp(size * 0.4, 0.06, 0.22);
    vec2 metric = vec2(aspect, 1.0);
    vec2 displacement = vec2(0.0);
    vec3 emission = vec3(0.0);
    float coverage = 0.0;
    float dispersion = 0.0;
    for (int i = 0; i < min(int(u_Frame.x + 0.5), 16); ++i) {
        vec4 ripple = u_Ripples[i];
        float age = ripple.z;
        float life = 1.0 - age;
        float envelope = min(age * 10.0, 1.0) * min(life / 0.3, 1.0);
        vec2 delta = (uv - ripple.xy) * metric;
        float distanceFromCenter = length(delta);
        float radius = age * size;
        // Reject pixels outside the maximum perturbed ring before evaluating trigonometry.
        if (abs(distanceFromCenter - radius) > width * 1.5 + radius * 0.02) continue;
        float angle = distanceFromCenter > 1e-5 ? atan(delta.y, delta.x) : 0.0;
        float wobble = 0.6 * sin(angle * 4.0 + time * 1.7) + 0.4 * sin(angle * 7.0 - time * 1.1);
        float band = (distanceFromCenter - radius * (1.0 + 0.02 * wobble)) / width;
        float mask = (1.0 - smoothstep(0.0, 1.5, abs(band))) * envelope;
        coverage = max(coverage, mask);
        if (abs(band) < 1.0) {
            float wave = sin(PI * band) * (1.0 - abs(band));
            displacement += delta / max(distanceFromCenter, 1e-5) / metric * (wave * envelope * u_Material.x);
            dispersion = max(dispersion, abs(wave) * envelope);
            if (u_Material.w > 0.001) {
                float core = exp(-50.0 * band * band);
                float dissolve = mix(1.0, 0.5 + 0.5 * sin(angle * 8.0 - time * 3.0 + band * 6.0),
                                     smoothstep(0.5, 1.0, age));
                float side = pow(life, band < 0.0 ? 0.7 : 1.4);
                float intensity = (1.3 * core * pow(life, 0.95) + abs(wave) * side * dissolve)
                                  * smoothstep(0.0, 0.12, age);
                emission = max(emission, angularTint(angle) * intensity);
            }
        }
        if (u_Material.y > 0.0 && mask > 0.001) {
            vec2 turbulence = vec2(sin(delta.y * 16.0 + time * 3.0) + 0.5 * sin(delta.y * 33.0 - time * 2.0),
                                   cos(delta.x * 16.0 - time * 3.0) + 0.5 * cos(delta.x * 33.0 + time * 2.0));
            displacement += turbulence / metric * (u_Material.y * mask);
        }
    }
    vec4 base = texture(u_Texture, uv);
    if (coverage <= 0.0) { color = base; return; }
    vec3 result = base.rgb;
    if (dot(displacement, displacement) > 1e-12) {
        float chromatic = 0.16 * dispersion * u_Material.w;
        vec2 center = clamp(uv + displacement, 0.0, 1.0);
        result = texture(u_Texture, center).rgb;
        if (chromatic > 0.001) {
            result.r = texture(u_Texture, clamp(uv + displacement * (1.0 + chromatic), 0.0, 1.0)).r;
            result.b = texture(u_Texture, clamp(uv + displacement * (1.0 - chromatic), 0.0, 1.0)).b;
        }
    }
    float luminance = dot(result, vec3(0.299, 0.587, 0.114));
    result = max(mix(vec3(luminance), result, mix(1.0, u_Material.z, coverage)), vec3(0.0));
    result += emission * u_Material.w * (0.55 + 0.7 * dot(result, vec3(0.299, 0.587, 0.114)));
    color = vec4(combatantMaterialOutput(result), base.a);
}

#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
#include <combatant:shaders/ui/includes/ui_light_color.glsl>
#include <combatant:shaders/ui/includes/ui_gaussian_support.glsl>

layout(location = 0) in vec2 v_TexCoord;
layout(location = 0) out vec4 color;
uniform sampler2D u_BloomInput;
uniform sampler2D u_BloomEnergy;
layout(std140) uniform UIBloom {
    vec4 uBloomParams; // mode, vertical, support in input texels or resampling output extent, previous emission present
    vec4 uBloomExtract; // threshold, absolute knee, intensity, reserved
};

vec3 energyAt(ivec2 p, ivec2 extent) {
    if (any(lessThan(p, ivec2(0))) || any(greaterThanEqual(p, extent))) return vec3(0.0);
    return texelFetch(u_BloomInput, p, 0).rgb;
}

vec3 brightPass(vec3 energy) {
    float luminance = dot(energy, vec3(0.2126, 0.7152, 0.0722));
    if (luminance <= 0.0) return vec3(0.0);
    float threshold = uBloomExtract.x;
    float knee = uBloomExtract.y;
    float excess = max(luminance - threshold, 0.0);
    if (knee > 0.0) {
        float soft = clamp(luminance - threshold + knee, 0.0, 2.0 * knee);
        excess = max(excess, soft * (soft / (4.0 * knee)));
    }
    return energy * (clamp(excess / luminance, 0.0, 1.0) * uBloomExtract.z);
}

vec3 gaussian(ivec2 p, ivec2 extent, ivec2 axis, float radius) {
    vec3 sum = energyAt(p, extent);
    float total = 1.0;
    int outer = uiGaussianOuter(radius);
    for (int i = 1; i <= outer; ++i) {
        float weight = uiGaussianWeight(i, radius);
        sum += weight * (energyAt(p - axis * i, extent) + energyAt(p + axis * i, extent));
        total += 2.0 * weight;
    }
    return sum / total;
}

void main() {
    ivec2 extent = textureSize(u_BloomInput, 0);
    ivec2 p = clamp(ivec2(v_TexCoord * vec2(extent)), ivec2(0), extent - ivec2(1));
    int mode = int(uBloomParams.x);
    vec3 result;
    if (mode == 0) {
        vec4 source = texelFetch(u_BloomInput, p, 0);
        // Decode straight display color, then weight by coverage in linear space.
        vec3 energy = source.a > 0.0 ? uiLightToLinear(source.rgb / source.a) * source.a : vec3(0.0);
        if (uBloomParams.w > 0.5) energy += texelFetch(u_BloomEnergy, p, 0).rgb;
        result = brightPass(energy);
    } else if (mode == 1) {
        ivec2 axis = uBloomParams.y > 0.5 ? ivec2(0, 1) : ivec2(1, 0);
        result = gaussian(p, extent, axis, uBloomParams.z);
    } else if (mode == 3 || mode == 4) {
        result = uiFilterResample(u_BloomInput, v_TexCoord, uBloomParams.y > 0.5,
                int(uBloomParams.z), mode == 3).rgb;
    } else {
        result = energyAt(p, extent) + texelFetch(u_BloomEnergy, p, 0).rgb;
    }
    color = vec4(uiFiniteLight(result), 0.0);
}

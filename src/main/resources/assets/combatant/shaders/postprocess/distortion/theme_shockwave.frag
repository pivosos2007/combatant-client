#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

layout(location = 0) in vec2 v_TexCoord;
layout(location = 0) out vec4 color;
uniform sampler2D u_Texture;

layout(std140) uniform ThemeShockwave {
    vec4 u_Wave0;
    vec4 u_Wave1;
    vec4 u_Wave2;
    vec4 u_Wave3;
    vec4 u_Wave4;
    vec4 u_Wave5;
};

void accumulateImpulse(vec4 wave, vec2 uv, inout vec2 shift, inout vec2 dispersion, inout float flash) {
    if (wave.z <= 0.0 || wave.w <= 0.0) return;
    vec2 metric = vec2(wave.w, 1.0);
    vec2 radial = (uv - wave.xy) * metric;
    float distanceToOrigin = length(radial);
    vec2 direction = radial / max(distanceToOrigin, 0.0001) / metric;
    float extent = length(max(wave.xy, 1.0 - wave.xy) * metric) + 0.16;
    float travel = clamp(wave.z / extent, 0.0, 1.0);
    float energy = smoothstep(0.0, 0.055, wave.z) * (1.0 - smoothstep(0.65, 1.0, travel));

    // The crest follows the midpoint of the same feathered palette front.
    float signedDistance = distanceToOrigin - (wave.z - 0.08);
    float band = 1.0 - smoothstep(0.024, 0.095, abs(signedDistance));
    float compression = 1.0 - 0.45 * smoothstep(-0.05, 0.055, signedDistance);
    float pressure = band * energy * compression;
    shift += direction * (0.075 * pressure);
    dispersion += direction * (0.008 * band * energy);

    float crestDistance = signedDistance / 0.038;
    float crest = exp(-crestDistance * crestDistance) * energy;
    float ignition = smoothstep(0.0, 0.035, wave.z) * (1.0 - smoothstep(0.045, 0.23, wave.z));
    float core = 1.0 - smoothstep(0.0, max(0.075, wave.z), distanceToOrigin);
    flash += 0.30 * crest * (1.0 - travel) + 0.58 * ignition * core;
}

void main() {
    vec2 uv = v_TexCoord;
    vec2 shift = vec2(0.0), dispersion = vec2(0.0);
    float flash = 0.0;
    accumulateImpulse(u_Wave0, uv, shift, dispersion, flash);
    accumulateImpulse(u_Wave1, uv, shift, dispersion, flash);
    accumulateImpulse(u_Wave2, uv, shift, dispersion, flash);
    accumulateImpulse(u_Wave3, uv, shift, dispersion, flash);
    accumulateImpulse(u_Wave4, uv, shift, dispersion, flash);
    accumulateImpulse(u_Wave5, uv, shift, dispersion, flash);

    vec2 halfTexel = 0.5 / vec2(textureSize(u_Texture, 0));
    if (dot(shift, shift) + dot(dispersion, dispersion) < 1e-12 && flash < 0.00001) {
        color = texture(u_Texture, uv);
        return;
    }
    vec2 p = uv - clamp(shift, vec2(-0.08), vec2(0.08));
    vec2 chroma = clamp(dispersion, vec2(-0.018), vec2(0.018));
    vec4 middle = texture(u_Texture, clamp(p, halfTexel, 1.0 - halfTexel));
    vec3 rgb = vec3(texture(u_Texture, clamp(p + chroma, halfTexel, 1.0 - halfTexel)).r,
                    middle.g,
                    texture(u_Texture, clamp(p - chroma, halfTexel, 1.0 - halfTexel)).b);
    // A bounded additive flash works on both display and scene-linear targets.
    float light = min(flash, 0.72);
    rgb += (vec3(0.40) + max(rgb, vec3(0.0)) * 0.48) * light;
    color = vec4(rgb, middle.a);
}

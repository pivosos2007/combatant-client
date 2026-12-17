#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#include <combatant:shaders/ui/includes/ui_spatial_coverage.glsl>
#include <combatant:shaders/ui/includes/ui_light_color.glsl>

layout(location = 0) in vec2 v_TexCoord;
layout(location = 0) out vec4 color;
uniform sampler2D u_EmissionSource;
uniform sampler2D u_EmissionMask;
uniform sampler2D u_EmissionPrevious;
layout(std140) uniform UIEmission {
    vec4 uEmissionParams; // inner flag, texture-axis x/y displacement, energy intensity
    vec4 uEmissionTint;   // straight display RGB, light strength
    vec4 uEmissionState;  // previous energy valid; remaining components reserved
};

void main() {
    ivec2 extent = textureSize(u_EmissionSource, 0);
    ivec2 pixel = clamp(ivec2(v_TexCoord * vec2(extent)), ivec2(0), extent - ivec2(1));
    float a = texelFetch(u_EmissionSource, pixel, 0).a;
    float mask = spatialDisplacedMask(u_EmissionMask, pixel, extent, uEmissionParams.yz);
    float coverage = uEmissionParams.x > 0.5 ? a * (1.0 - mask) : (1.0 - a) * mask;
    vec3 energy = uiLightToLinear(uEmissionTint.rgb) * (coverage * uEmissionTint.a * uEmissionParams.w);
    if (uEmissionState.x > 0.5) energy += texelFetch(u_EmissionPrevious, pixel, 0).rgb;
    // RGB energy, not premultiplied color. Alpha never encodes illumination.
    color = vec4(energy, 0.0);
}

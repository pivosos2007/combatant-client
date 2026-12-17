#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#include <combatant:shaders/ui/includes/ui_spatial_coverage.glsl>

layout(location = 0) in vec2 v_TexCoord;
layout(location = 0) out vec4 color;
uniform sampler2D u_SpatialCurrent;
uniform sampler2D u_SpatialMask;
layout(std140) uniform UISpatialLayer {
    vec4 uSpatialParams; // mode, texture-axis x/y displacement, intensity
    vec4 uSpatialTint;   // straight display RGB, paint alpha
};

vec4 bounded(vec3 rgb, float alpha) {
    return vec4(clamp(rgb, vec3(0.0), vec3(alpha)), alpha);
}

void main() {
    ivec2 extent = textureSize(u_SpatialCurrent, 0);
    ivec2 pixel = clamp(ivec2(v_TexCoord * vec2(extent)), ivec2(0), extent - ivec2(1));
    int mode = int(uSpatialParams.x);
    vec4 current = mode == 3 ? vec4(0.0) : texelFetch(u_SpatialCurrent, pixel, 0);
    if (mode == 2) {
        vec4 front = texelFetch(u_SpatialMask, pixel, 0);
        color = bounded(front.rgb + current.rgb * (1.0 - front.a), front.a + current.a * (1.0 - front.a));
        return;
    }
    float coverage = spatialDisplacedMask(u_SpatialMask, pixel, extent, uSpatialParams.yz);
    float strength = uSpatialTint.a * uSpatialParams.w;
    vec3 paint = uSpatialTint.rgb;
    if (mode == 0) {
        // Source-atop: inner shadow changes color, not silhouette coverage.
        color = bounded(mix(current.rgb, paint * current.a, (1.0 - coverage) * strength), current.a);
        return;
    }
    float a = coverage * strength;
    color = bounded(paint * a + current.rgb * (1.0 - a), a + current.a * (1.0 - a));
}

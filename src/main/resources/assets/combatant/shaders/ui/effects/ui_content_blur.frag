#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#include <combatant:shaders/ui/includes/ui_gaussian_support.glsl>

layout(location = 0) in vec2 v_TexCoord;
layout(location = 0) out vec4 color;
uniform sampler2D u_ContentBlurInput;
uniform sampler2D u_ContentBlurLevel1;
layout(std140) uniform UIContentBlur {
    vec4 uContentBlurParams; // operation, vertical, support in input texels or output axis extent, strength
};

// RGBA8 input is display-space premultiplied; RGBA16F input is linear RGB energy with zero alpha.
// Isolated color/energy use zero extension; opaque backdrop uses clamped scene edges.
vec4 contentGaussian(ivec2 p, ivec2 extent, ivec2 axis, float radius, bool clampEdges) {
    vec4 sum = uiFilterFetch(u_ContentBlurInput, p, extent, clampEdges);
    float total = 1.0;
    int outer = uiGaussianOuter(radius);
    for (int i = 1; i <= outer; ++i) {
        float weight = uiGaussianWeight(i, radius);
        sum += weight * (uiFilterFetch(u_ContentBlurInput, p - axis * i, extent, clampEdges)
                       + uiFilterFetch(u_ContentBlurInput, p + axis * i, extent, clampEdges));
        total += 2.0 * weight;
    }
    return sum / total;
}

void main() {
    ivec2 extent = textureSize(u_ContentBlurInput, 0);
    ivec2 pixel = clamp(ivec2(v_TexCoord * vec2(extent)), ivec2(0), extent - ivec2(1));
    int operation = int(uContentBlurParams.x);
    int mode = operation & 7;
    bool clampEdges = (operation & 8) != 0;
    bool vertical = uContentBlurParams.y > 0.5;
    if (mode == 0) {
        color = contentGaussian(pixel, extent, vertical ? ivec2(0, 1) : ivec2(1, 0), uContentBlurParams.z, clampEdges);
        return;
    }
    if (mode == 1 || mode == 2) {
        color = uiFilterResample(u_ContentBlurInput, v_TexCoord, vertical, int(uContentBlurParams.z), mode == 1, clampEdges);
        return;
    }
    // Constant-strength resolve mixes all channels in the input plane's encoding.
    color = mix(texelFetch(u_ContentBlurInput, pixel, 0),
                texelFetch(u_ContentBlurLevel1, pixel, 0), uContentBlurParams.w);
}

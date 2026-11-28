#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
#include <combatant:shaders/include/shared/mask_blur.glsl>

layout(location = 0) out vec4 color;
uniform sampler2D u_Texture;

layout(std140) uniform ShaderEspBlur {
    vec4 u_TexelRadius; // xy = inverse destination extent, z = radius in destination texels
    vec4 u_Direction;   // xy = axis, z = stage
};

layout(location = 0) in vec2 v_TexCoord;

void main() {
    ivec2 size = ivec2(round(1.0 / u_TexelRadius.xy));
    ivec2 pixel = clamp(ivec2(v_TexCoord * vec2(size)), ivec2(0), size - 1);
    color = maskBlurPass(u_Texture, pixel, size, u_TexelRadius, u_Direction);
}

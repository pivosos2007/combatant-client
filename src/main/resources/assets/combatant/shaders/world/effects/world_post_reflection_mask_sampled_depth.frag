#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

uniform sampler2D u_Texture;
uniform sampler2D u_Depth;

layout (std140) uniform WorldMaskedPost {
    float u_Time;
    float u_InvWidth;
    float u_InvHeight;
    float u_GlobalStrength;
};

layout(location = 0) in vec2 v_TexCoord;
layout(location = 2) in vec4 v_Color;
layout(location = 0) out vec4 color;

void main() {
    vec2 acrossGradient = vec2(dFdx(v_TexCoord.y), dFdy(v_TexCoord.y));
    float gradientLength = length(acrossGradient);
    vec4 tex = texture(u_Texture, clamp(v_TexCoord, 0.0, 1.0));
    vec2 depthUv = clamp(gl_FragCoord.xy / vec2(textureSize(u_Depth, 0)), 0.0, 1.0);
    if (gl_FragCoord.z + 0.00002 < texture(u_Depth, depthUv).r) discard;
    float shape = tex.a * smoothstep(0.015, 0.92, max(tex.r, max(tex.g, tex.b)));
    float coverage = shape * v_Color.a * v_Color.b;
    if (coverage <= 0.003 || gradientLength <= 1.0e-6) discard;

    float across = clamp(v_TexCoord.y * 2.0 - 1.0, -1.0, 1.0);
    vec2 normal = acrossGradient / gradientLength;
    float halfWidth = min(0.5 * u_InvHeight / gradientLength, 0.08);
    // RG store a signed displacement in units of screen height, B stays neutral for refraction.
    vec2 displacement = -normal * across * (0.22 + halfWidth);
    vec2 encoded = clamp(displacement / 0.30 * 0.5 + 0.5, 0.0, 1.0);
    color = vec4(encoded * coverage, 0.0, coverage);
}

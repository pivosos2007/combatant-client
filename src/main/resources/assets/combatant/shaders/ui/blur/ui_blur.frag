#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

layout(location = 0) in vec2 v_TexCoord;
layout(location = 2) in vec4 v_Color;

layout(location = 0) out vec4 fragColor;

layout (std140) uniform UIBlur {
    vec4 uInputResolution; // xy = source size hint
    vec4 uSize;            // xy = target size hint
    vec4 uLocation;        // unused for full-screen Dual Kawase
    vec4 uParams;          // x = tap offset or sigma; y = down/horizontal or up/vertical; z = brightness; w = kernel (1 Kawase, 2 Gaussian)
    vec4 uColor1;          // unused
};

uniform sampler2D u_Texture;

vec4 dualKawase(vec2 uv) {
    vec2 texel = 1.0 / vec2(textureSize(u_Texture, 0));
    float offsetPx = max(uParams.x, 0.0) + 0.5;
    float upPass = step(0.5, uParams.y);
    float spread = mix(1.0, 1.5, upPass);
    vec2 d = texel * offsetPx * spread;

    vec4 color = texture(u_Texture, uv + vec2( d.x,  d.y));
    color += texture(u_Texture, uv + vec2(-d.x,  d.y));
    color += texture(u_Texture, uv + vec2( d.x, -d.y));
    color += texture(u_Texture, uv + vec2(-d.x, -d.y));
    color *= 0.25;

    // Main/gui framebuffers do not provide stable alpha for postprocess sources.
    // The blur render target is an intermediate color buffer and must be written
    // as opaque; preserving source alpha makes TRANSLUCENT blending keep the
    // cleared black target when the captured scene alpha is zero.
    return vec4(color.rgb * uParams.z * v_Color.rgb, 1.0);
}

// Full-resolution, separable Gaussian for small radii. Keeping the original opaque
// scene contract avoids blending an undefined framebuffer alpha into the intermediate.
vec4 fineGaussian(vec2 uv) {
    float sigma = clamp(uParams.x, 0.0, 4.0);
    vec3 sum = texture(u_Texture, uv).rgb;
    if (sigma <= 0.0) return vec4(sum * uParams.z * v_Color.rgb, 1.0);
    vec2 texel = 1.0 / vec2(textureSize(u_Texture, 0));
    vec2 axis = uParams.y < 0.5 ? vec2(texel.x, 0.0) : vec2(0.0, texel.y);
    int radius = int(ceil(3.0 * sigma));
    float normalization = 1.0;
    for (int i = 1; i <= 12; ++i) {
        if (i > radius) break;
        float distance = float(i) / sigma;
        float weight = exp(-0.5 * distance * distance);
        vec2 delta = axis * float(i);
        sum += weight * (texture(u_Texture, uv + delta).rgb + texture(u_Texture, uv - delta).rgb);
        normalization += 2.0 * weight;
    }
    return vec4(sum / normalization * uParams.z * v_Color.rgb, 1.0);
}

void main() {
    fragColor = uParams.w > 1.5 ? fineGaussian(v_TexCoord) : dualKawase(v_TexCoord);
}

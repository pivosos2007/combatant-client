#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

uniform sampler2D u_Texture;
uniform sampler2D u_Mask;
#ifdef COMBATANT_WORLD_REFLECTION
uniform sampler2D u_ReflectionMask;
#endif

layout (std140) uniform WorldMaskedPost {
    float u_Time;
    float u_InvWidth;
    float u_InvHeight;
    float u_GlobalStrength;
};

layout(location = 0) in vec2 v_TexCoord;
layout(location = 0) out vec4 color;

void main() {
    vec2 uv = v_TexCoord;
    vec4 mask = texture(u_Mask, uv);
    vec3 base = texture(u_Texture, uv).rgb;
    vec3 result = base;
    vec2 offset = vec2(0.0);
    if (mask.a > 0.002 && mask.b > 0.001 && u_GlobalStrength > 0.0) {

        // World masks are PREMULTIPLIED. Decode the flow after undoing coverage,
        // otherwise the normal collapses toward (-1,-1) as the source texture fades.
        float coverage = clamp(mask.a, 0.0, 1.0);
        vec2 flow = clamp(mask.rg / max(coverage, 1.0e-4), vec2(0.0), vec2(1.0)) * 2.0 - 1.0;
        float flowLen = length(flow);
        if (flowLen > 1.0e-5) flow /= flowLen;
        else flow = vec2(0.0);

        float waveA = sin((uv.y + u_Time * 0.115) * 19.0 + uv.x * 7.0);
        float waveB = cos((uv.x - u_Time * 0.092) * 17.0 - uv.y * 6.0);
        vec2 micro = vec2(waveA, waveB) * 0.075;

        // Blue is premultiplied strength. Recover it before applying alpha once to the
        // final composite. This keeps thin antialiased lines visible without hard silhouettes.
        float strength = clamp(mask.b / max(coverage, 1.0e-4), 0.0, 1.0) * u_GlobalStrength;
        float envelope = strength;
        offset = (flow + micro) * (0.018 * envelope);
        // Keep the displacement stable in pixel space. invWidth / invHeight == height / width.
        offset.x *= clamp(u_InvWidth / max(u_InvHeight, 1.0e-7), 0.25, 4.0);

        vec2 uvG = clamp(uv + offset, vec2(0.0), vec2(1.0));
        float chroma = 0.045 * envelope;
        vec2 chromaOffset = offset * chroma;
        vec2 uvR = clamp(uvG - chromaOffset, vec2(0.0), vec2(1.0));
        vec2 uvB = clamp(uvG + chromaOffset, vec2(0.0), vec2(1.0));

        vec3 refracted = vec3(
            texture(u_Texture, uvR).r,
            texture(u_Texture, uvG).g,
            texture(u_Texture, uvB).b
        );

        // A short directional gather gives the sphere interior actual optical thickness. It stays
        // bounded by the rasterized world mask, so this is still a local world-space post effect.
        vec3 cavity = refracted;
        cavity += texture(u_Texture, clamp(uvG + offset * 0.55, vec2(0.0), vec2(1.0))).rgb;
        cavity += texture(u_Texture, clamp(uvG - offset * 0.42, vec2(0.0), vec2(1.0))).rgb;
        cavity *= 1.0 / 3.0;
        float optical = clamp(envelope * coverage, 0.0, 1.0);
        refracted = mix(refracted, cavity, optical * 0.34);

        result = mix(base, refracted, coverage);
        offset *= coverage;
    }
#ifdef COMBATANT_WORLD_REFLECTION
    vec4 reflection = texture(u_ReflectionMask, uv);
    if (reflection.a > 0.003) {
        vec2 mirror = (clamp(reflection.rg / reflection.a, 0.0, 1.0) * 2.0 - 1.0) * 0.30;
        mirror.x *= u_InvWidth / max(u_InvHeight, 1.0e-7);
        vec3 reflected = texture(u_Texture, clamp(uv + mirror + offset, 0.0, 1.0)).rgb;
        result = mix(result, reflected, clamp(reflection.a, 0.0, 1.0));
    }
#endif
    color = vec4(result, 1.0);
}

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
uniform sampler2D u_Depth;
layout(std140) uniform ExplosionWaves {
    mat4 u_InvViewProj;
    vec4 u_Frame;
    vec4 u_DepthTransform;
    vec4 u_FlashColor;
    vec4 u_Shells[24];
};
layout(location = 0) in vec2 v_TexCoord;
layout(location = 0) out vec4 color;
const float PI = 3.14159265359;
vec3 unproject(vec2 uv, float z) {
    vec4 p = u_InvViewProj * vec4(uv * 2.0 - 1.0, z, 1.0);
    return p.xyz / (abs(p.w) > 1e-8 ? p.w : 1e-8);
}
float sceneDistance(vec2 uv) {
    float d = texture(u_Depth, uv).r;
    bool valid = u_DepthTransform.x < 1.5 ? d > 1e-6 : d < 1.0 - 1e-6;
    return valid ? length(unproject(uv, d * u_DepthTransform.x + u_DepthTransform.y)) : 1e8;
}
vec2 safeOffset(vec2 uv, vec2 displacement, float originalDepth) {
    vec2 target = clamp(uv + displacement, vec2(0.0), vec2(1.0));
    if (u_Frame.z > 0.5) {
        float sampled = sceneDistance(target);
        float delta = abs(sampled - originalDepth);
        float threshold = max(0.5, originalDepth * 0.04);
        float weight = 1.0 - smoothstep(threshold, threshold * 4.0, delta);
        target = mix(uv, target, weight);
    }
    return target;
}
void main() {
    vec2 uv = v_TexCoord;
    vec4 base = texture(u_Texture, uv);
    vec2 resolution = vec2(textureSize(u_Texture, 0));
    float aspect = resolution.x / max(resolution.y, 1.0);
    vec3 ray = normalize(unproject(uv, u_DepthTransform.z));
    float limit = u_Frame.z > 0.5 ? sceneDistance(uv) : 1e8;
    vec2 displacement = vec2(0.0);
    float coverage = 0.0;
    float rim = 0.0;
    for (int i = 0; i < int(u_Frame.x + 0.5); ++i) {
        vec4 shell = u_Shells[i * 3];
        vec4 material = u_Shells[i * 3 + 1];
        vec4 screen = u_Shells[i * 3 + 2];
        float width = max(material.x, 0.001);
        float outer = shell.w + width;
        float along = dot(ray, shell.xyz);
        float perpendicularSq = max(dot(shell.xyz, shell.xyz) - along * along, 0.0);
        if (perpendicularSq > outer * outer) continue;
        float chord = sqrt(max(outer * outer - perpendicularSq, 0.0));
        if (along + chord <= 0.0 || max(0.0, along - chord) > limit + 0.05) continue;
        bool inside = screen.w < outer && (screen.w >= shell.w - width || along <= 0.0 || screen.z < 0.5);
        float signedBand = inside ? (screen.w - shell.w) / width : (sqrt(perpendicularSq) - shell.w) / width;
        float band = (1.0 - smoothstep(0.0, 1.0, abs(signedBand))) * material.y;
        if (band <= 0.0001) continue;
        vec2 radial = (uv - (inside ? vec2(0.5) : screen.xy)) * vec2(aspect, 1.0);
        vec2 direction = radial / max(length(radial), 1e-5) / vec2(aspect, 1.0);
        float wave = sin(clamp(signedBand, -1.0, 1.0) * PI) * max(0.0, 1.0 - abs(signedBand));
        displacement += direction * wave * material.z;
        coverage += band * (1.0 - coverage);
        rim += material.w * band;
    }
    vec2 pixels = displacement * resolution;
    displacement *= min(1.0, 64.0 / max(length(pixels), 1.0));
    vec3 result = base.rgb;
    if (length(displacement) > 1e-6) {
        float spread = u_Frame.y * clamp(coverage, 0.0, 1.0);
        if (spread > 0.001) {
            result.r = texture(u_Texture, safeOffset(uv, displacement * (1.0 + spread), limit)).r;
            result.g = texture(u_Texture, safeOffset(uv, displacement, limit)).g;
            result.b = texture(u_Texture, safeOffset(uv, displacement * (1.0 - spread), limit)).b;
        } else result = texture(u_Texture, safeOffset(uv, displacement, limit)).rgb;
    }
    vec3 tint = combatantMaterialColor(u_FlashColor.rgb);
    result += tint * (rim * 0.35 * u_FlashColor.a);
    result = mix(result, tint, clamp(u_Frame.w * u_FlashColor.a, 0.0, 1.0));
    color = vec4(combatantMaterialOutput(result), base.a);
}

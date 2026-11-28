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
layout(std140) uniform GlassVapor {
    mat4 u_InvViewProj;
    vec4 u_Frame;
    vec4 u_DepthTransform;
    vec4 u_Optics;
    vec4 u_Material;
    vec4 u_Blobs[512];
    vec4 u_Tiles[288];
};
layout(location = 0) in vec2 v_TexCoord;
layout(location = 0) out vec4 color;
const float PI = 3.14159265359;
const float ISO = 0.5;

float sceneDistance(vec2 uv) {
    float d = texture(u_Depth, uv).r;
    bool valid = u_DepthTransform.x < 1.5 ? d > 1e-6 : d < 1.0 - 1e-6;
    if (!valid) return 1e8;
    vec4 p = u_InvViewProj * vec4(uv * 2.0 - 1.0, d * u_DepthTransform.x + u_DepthTransform.y, 1.0);
    return length(p.xyz / max(abs(p.w), 1e-8));
}

vec2 samplePosition(vec2 uv, vec2 offset, float depth) {
    vec2 target = clamp(uv + offset, vec2(0.0), vec2(1.0));
    if (u_Frame.w > 0.5) {
        float delta = abs(sceneDistance(target) - depth);
        float tolerance = max(0.35, depth * 0.025);
        target = mix(uv, target, 1.0 - smoothstep(tolerance, tolerance * 4.0, delta));
    }
    return target;
}

// The packed tile words contain at most 16 bits; this works in GLSL 330 without findLSB.
int lowBit(uint word) {
    int bit = 0;
    if ((word & 255u) == 0u) { bit += 8; word >>= 8u; }
    if ((word & 15u) == 0u) { bit += 4; word >>= 4u; }
    if ((word & 3u) == 0u) { bit += 2; word >>= 2u; }
    if ((word & 1u) == 0u) bit++;
    return bit;
}

float hashCell(vec3 p) {
    p = fract(p * vec3(0.1031, 0.11369, 0.13787));
    p += dot(p, p.yzx + 19.19);
    return fract((p.x + p.y) * p.z);
}
float valueNoise(vec3 p) {
    vec3 cell = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = mix(hashCell(cell), hashCell(cell + vec3(1,0,0)), f.x);
    float b = mix(hashCell(cell + vec3(0,1,0)), hashCell(cell + vec3(1,1,0)), f.x);
    float c = mix(hashCell(cell + vec3(0,0,1)), hashCell(cell + vec3(1,0,1)), f.x);
    float d = mix(hashCell(cell + vec3(0,1,1)), hashCell(cell + vec3(1,1,1)), f.x);
    return mix(mix(a,b,f.y), mix(c,d,f.y), f.z) * 2.0 - 1.0;
}

void main() {
    vec2 uv = v_TexCoord;
    vec4 base = texture(u_Texture, uv);
    ivec2 cell = clamp(ivec2(uv * vec2(16.0, 9.0)), ivec2(0), ivec2(15, 8));
    int tile = (cell.y * 16 + cell.x) * 2;
    vec4 first = u_Tiles[tile], second = u_Tiles[tile + 1];
    if (all(equal(first, vec4(0.0))) && all(equal(second, vec4(0.0)))) { color = base; return; }
    float depth = u_Frame.w > 0.5 ? sceneDistance(uv) : 1e8;
    vec2 aspect = vec2(u_Frame.y, 1.0);
    float field = 0.0;
    vec2 gradient = vec2(0.0);
    vec3 tintSum = vec3(0.0);
    float alphaSum = 0.0;
    for (int group = 0; group < 8; group++) {
        uint word = uint(group < 4 ? first[group] : second[group - 4]);
        while (word != 0u) {
            int i = group * 16 + lowBit(word);
            word &= word - 1u;
            if (i >= int(u_Frame.x)) continue;
            vec4 blob = u_Blobs[i * 4];
            vec4 inv = u_Blobs[i * 4 + 1];
            vec4 tint = u_Blobs[i * 4 + 2];
            vec4 shape = u_Blobs[i * 4 + 3];
            vec2 delta = uv - blob.xy;
            if (any(greaterThan(abs(delta), shape.yz * 1.11))) continue;
            float fade = 1.0;
            if (u_Frame.w > 0.5) {
                fade = 1.0 - smoothstep(0.10, 0.90, blob.z - depth - shape.w * 0.20);
                if (fade <= 0.0) continue;
            }
            vec2 p = vec2(dot(inv.xy, delta * aspect), dot(inv.zw, delta * aspect));
            if (dot(p,p) > 1.21) continue;
            float angle = atan(p.y, p.x + 1e-8);
            float phase = shape.x;
            float wobble = 1.0 + 0.06 * sin(angle * 3.0 + u_Frame.z * 2.1 + phase)
                               + 0.04 * sin(angle * 5.0 - u_Frame.z * 1.6 + phase * 1.7);
            p /= wobble;
            float kernel = 1.0 - dot(p,p);
            if (kernel <= 0.0) continue;
            float amplitude = blob.w * fade;
            float w = kernel * kernel * amplitude;
            field += w;
            gradient -= 4.0 * kernel * amplitude * (inv.xy * p.x + inv.zw * p.y) / wobble;
            tintSum += tint.rgb * w;
            alphaSum += tint.a * w;
        }
    }
    if (field <= ISO * 0.82) { color = base; return; }
    float mask = smoothstep(ISO * 0.82, ISO * 1.18, field);
    float lens = sin(clamp((field - ISO * 0.82) / (ISO * 1.9), 0.0, 1.0) * PI);
    vec2 direction = length(gradient) > 1e-6 ? normalize(gradient) : vec2(0.0);
    vec2 noise = vec2(0.0);
    if (u_Optics.y > 0.0) {
        vec3 pos = vec3(uv * 22.0, u_Frame.z * 0.35);
        noise = vec2(valueNoise(pos), valueNoise(pos + vec3(11.2, 8.1, 3.7))) * u_Optics.y * mask;
    }
    vec2 offset = (-direction * lens * u_Optics.x + noise) / aspect;
    vec3 refracted = base.rgb;
    if (length(offset) > 1e-7) {
        if (u_Optics.w > 0.001) {
            refracted.r = texture(u_Texture, samplePosition(uv, offset * (1.0 + u_Optics.w), depth)).r;
            refracted.g = texture(u_Texture, samplePosition(uv, offset, depth)).g;
            refracted.b = texture(u_Texture, samplePosition(uv, offset * (1.0 - u_Optics.w), depth)).b;
        } else refracted = texture(u_Texture, samplePosition(uv, offset, depth)).rgb;
    }
    if (u_Material.z > 0.001) {
        vec2 reflectedOffset = direction * (0.035 * lens + 0.006 * mask) / aspect;
        vec3 reflected = texture(u_Texture, samplePosition(uv, reflectedOffset, depth)).rgb;
        refracted = mix(refracted, reflected, u_Material.z * (0.25 + 0.50 * lens));
    }
    vec3 tint = combatantMaterialColor(tintSum / max(field, 1e-5));
    float luminance = dot(refracted, vec3(0.2126, 0.7152, 0.0722));
    vec3 lit = refracted + max(vec3(1.0) - refracted, vec3(0.0)) * (clamp(luminance, 0.0, 1.0) * 0.35 * mask);
    vec3 glass = mix(lit, lit * (tint * 0.85 + 0.35) + tint * 0.10, u_Material.y * mask);
    float edge = smoothstep(ISO * 0.82, ISO * 1.05, field) * (1.0 - smoothstep(ISO * 1.05, ISO * 1.85, field));
    glass += (vec3(0.30) + tint * 0.70) * edge * u_Optics.z;
    float specular = pow(max(dot(-direction, normalize(vec2(-0.42, 0.86))), 0.0), 7.0);
    glass += vec3(specular * 0.73 * lens * u_Optics.z);
    float coverage = mask * u_Material.x * clamp(alphaSum / max(field, 1e-5), 0.0, 1.0);
    color = vec4(combatantMaterialOutput(mix(base.rgb, glass, coverage)), base.a);
}

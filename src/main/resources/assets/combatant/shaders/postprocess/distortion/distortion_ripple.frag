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
layout(std140) uniform DistortionRipples {
    mat4 u_InvViewProj;
    vec4 u_Frame;
    vec4 u_Material;
    vec4 u_Glow;
    vec4 u_DepthTransform;
    vec4 u_Ripples[112];
};
layout(location = 0) in vec2 v_TexCoord;
layout(location = 0) out vec4 color;
const float PI = 3.14159265359;
const float TAU = 6.28318530718;
const float INF = 1.0e8;

vec3 unproject(vec2 uv, float z) {
    vec4 p = u_InvViewProj * vec4(uv * 2.0 - 1.0, z, 1.0);
    return p.xyz / (abs(p.w) > 1e-8 ? p.w : 1e-8);
}

float sceneDistance(vec2 uv) {
    float d = texture(u_Depth, uv).r;
    bool valid = u_DepthTransform.x < 1.5 ? d > 1e-6 : d < 1.0 - 1e-6;
    return valid ? length(unproject(uv, d * u_DepthTransform.x + u_DepthTransform.y)) : INF;
}

vec4 palette(int start, float angle) {
    float sector = fract(angle / TAU + 1.0) * 4.0;
    int a = int(floor(sector));
    vec4 c = mix(u_Ripples[start + 3 + a], u_Ripples[start + 3 + ((a + 1) & 3)], fract(sector));
    return vec4(combatantMaterialColor(c.rgb), c.a);
}

// Intersect the projected ray with a vertical cylinder; a ray
// with no XZ component that starts inside the cylinder has no radial entry or exit constraint.
bool cylinderInterval(vec2 origin, vec2 direction, float radius, out vec2 interval) {
    float a = dot(direction, direction);
    float c = dot(origin, origin) - radius * radius;
    if (a < 1e-10) {
        interval = vec2(-INF, INF);
        return c <= 0.0;
    }
    float b = dot(origin, direction);
    float disc = b * b - a * c;
    if (disc < 0.0) return false;
    float h = sqrt(disc);
    interval = vec2(-b - h, -b + h) / a;
    return true;
}

vec2 screenDirection(vec2 radial) {
    vec2 g = vec2(dot(radial, u_InvViewProj[0].xz), dot(radial, u_InvViewProj[1].xz));
    return g / max(length(g), 1e-6);
}

void integrateCurtain(int start, vec3 ray, vec3 center, float radius, float footprint,
                      float height, float halfWidth, float envelope, float seed,
                      vec2 interval, inout float opticalDepth, inout vec3 radiance,
                      inout vec2 directionSum) {
    if (interval.y <= interval.x) return;
    const int STEPS = 12;
    float stepLength = (interval.y - interval.x) / float(STEPS);
    for (int k = 0; k < STEPS; ++k) {
        vec3 local = ray * (interval.x + (float(k) + 0.5) * stepLength) - center;
        float h = local.y / height;
        if (h <= 0.0 || h >= 1.0) continue;
        float r = length(local.xz);
        float angle = atan(local.z, local.x);
        float time = u_Frame.y;
        float wobble = (sin(3.0 * angle + 4.0 * h + 0.8 * time + seed)
                       + 0.5 * sin(6.0 * angle - 5.0 * h - 1.1 * time + seed * 1.7)) / 1.5;
        float wall = radius + footprint * wobble * (wobble < 0.0 ? 0.07 : 0.04);
        float width = halfWidth * (1.0 + 1.3 * h);
        float across = 1.0 - smoothstep(width * 0.35, width, abs(r - wall));
        float churn = 0.78 + 0.22 * sin(5.0 * angle + 2.5 * time - 6.0 * h + seed * 2.3);
        float density = across * (1.0 - h) * (1.0 - h) * churn * envelope;
        float mass = density * stepLength;
        vec4 tint = palette(start, angle);
        opticalDepth += mass;
        radiance += tint.rgb * tint.a * mass;
        directionSum += screenDirection(local.xz) * mass;
    }
}

void main() {
    vec2 uv = v_TexCoord;
    vec4 base = texture(u_Texture, uv);
    vec2 resolution = vec2(textureSize(u_Texture, 0));
    vec3 ray = normalize(unproject(uv, u_DepthTransform.x < 1.5 ? 0.5 : 0.0));
    bool useDepth = u_Glow.z > 0.5;
    float limit = useDepth ? sceneDistance(uv) : INF;
    vec2 offset = vec2(0.0);
    float influence = 0.0;
    float tintWeight = 0.0;
    vec3 tintSum = vec3(0.0);
    vec3 smoke = vec3(0.0);
    for (int i = 0; i < int(u_Frame.x + 0.5); ++i) {
        int start = i * 7;
        vec4 geometry = u_Ripples[start];
        vec4 wave = u_Ripples[start + 1];
        vec3 center = geometry.xyz;
        float radius = geometry.w;
        float width = max(wave.x, 1e-4);
        float footprint = wave.y;
        float envelope = wave.z;
        float seed = u_Ripples[start + 2].x;
        float height = footprint * u_Material.z * envelope;
        float halfWidth = max(width * 1.6, footprint * 0.10) * u_Material.w;
        if (height > 1e-4 && halfWidth > 1e-4 && u_Glow.y > 0.0) {
            vec2 slab = vec2(0.0, limit);
            if (abs(ray.y) > 1e-6) {
                vec2 h = vec2(center.y, center.y + height) / ray.y;
                slab = vec2(max(0.0, min(h.x, h.y)), min(limit, max(h.x, h.y)));
            } else if (center.y > 0.0 || center.y + height < 0.0) {
                slab = vec2(1.0, 0.0);
            }
            float margin = halfWidth * 2.3 + footprint * 0.07;
            vec2 outer;
            if (slab.y > slab.x && cylinderInterval(-center.xz, ray.xz, radius + margin, outer)) {
                vec2 segment = vec2(max(slab.x, outer.x), min(slab.y, outer.y));
                if (segment.y > segment.x) {
                    float mass = 0.0;
                    vec3 emission = vec3(0.0);
                    vec2 direction = vec2(0.0);
                    vec2 hole;
                    float innerRadius = radius - margin;
                    if (innerRadius > 0.0 && cylinderInterval(-center.xz, ray.xz, innerRadius, hole)
                            && hole.y > segment.x && hole.x < segment.y) {
                        integrateCurtain(start, ray, center, radius, footprint, height, halfWidth, envelope, seed,
                                vec2(segment.x, min(segment.y, hole.x)), mass, emission, direction);
                        integrateCurtain(start, ray, center, radius, footprint, height, halfWidth, envelope, seed,
                                vec2(max(segment.x, hole.y), segment.y), mass, emission, direction);
                    } else {
                        integrateCurtain(start, ray, center, radius, footprint, height, halfWidth, envelope, seed,
                                segment, mass, emission, direction);
                    }
                    if (mass > 1e-5) {
                        float coverage = 1.0 - exp(-2.2 * mass);
                        vec3 hue = emission / mass;
                        float luminance = dot(hue, vec3(0.2126, 0.7152, 0.0722));
                        smoke += mix(vec3(luminance), hue, u_Glow.x) * (0.6 * coverage * u_Glow.y);
                        offset += direction / mass * (0.012 * coverage);
                    }
                }
            }
        }
        if (abs(ray.y) < 1e-5) continue;
        float t = center.y / ray.y;
        if (t <= 0.0 || t > limit + max(0.02, limit * 0.001)) continue;
        vec3 hit = ray * t;
        vec2 radial = hit.xz - center.xz;
        float r = length(radial);
        float w = (r - radius) / width;
        if (abs(w) >= 1.0) continue;
        float band = smoothstep(0.0, 1.0, 1.0 - abs(w)) * envelope;
        vec4 tint = palette(start, atan(radial.y, radial.x));
        influence += band * (1.0 - influence);
        tintWeight += band;
        tintSum += tint.rgb * tint.a * band;
        vec2 dir = screenDirection(radial);
        offset += dir * (sin(PI * w) * (1.0 - abs(w)) * wave.w);
        if (u_Frame.z > 0.0) {
            // Anchor the turbulence to the ripple, not the moving camera.
            vec2 local = radial + vec2(seed * 2.0, seed);
            vec2 turb = vec2(sin(local.y * 2.0 + u_Frame.y * 3.0) + 0.5 * sin(local.y * 4.0 - u_Frame.y * 2.0),
                             cos(local.x * 2.0 - u_Frame.y * 3.0) + 0.5 * cos(local.x * 4.0 + u_Frame.y * 2.0));
            offset += turb * (u_Frame.z * band);
        }
    }
    float aspect = resolution.x / resolution.y;
    offset.x /= aspect;
    float pixels = length(offset * resolution);
    offset *= min(1.0, 48.0 / max(pixels, 1e-6));
    if (pixels <= 1e-4 && influence <= 0.0 && dot(smoke, smoke) <= 0.0) {
        color = base;
        return;
    }
    vec3 col = base.rgb;
    if (pixels > 1e-4) {
        vec2 shifted = uv + offset;
        vec2 safe = clamp(shifted, 0.5 / resolution, 1.0 - 0.5 / resolution);
        float mask = 1.0 - smoothstep(0.0, 2.0, length((shifted - safe) * resolution));
        if (useDepth) {
            float other = sceneDistance(safe);
            if ((limit >= INF) != (other >= INF)) mask = 0.0;
            else if (limit < INF) {
                float threshold = max(0.08, limit * 0.025);
                mask *= 1.0 - smoothstep(threshold, threshold * 3.0, abs(other - limit));
            }
        }
        if (mask > 0.0) {
            vec3 sampled = texture(u_Texture, safe).rgb;
            if (u_Frame.w > 0.0) {
                vec2 split = offset * (0.12 * u_Frame.w);
                vec2 redUv = clamp(safe + split, 0.5 / resolution, 1.0 - 0.5 / resolution);
                vec2 blueUv = clamp(safe - split, 0.5 / resolution, 1.0 - 0.5 / resolution);
                sampled.r = texture(u_Texture, redUv).r;
                sampled.b = texture(u_Texture, blueUv).b;
            }
            col = mix(col, sampled, mask);
        }
    }
    if (influence > 0.0) {
        float lum = dot(col, vec3(0.2126, 0.7152, 0.0722));
        col = max(mix(vec3(lum), col, mix(1.0, u_Material.x, influence)), vec3(0.0));
        col += tintSum / max(tintWeight, 1e-5) * (influence * u_Material.y);
    }
    color = vec4(combatantMaterialOutput(col + smoke), base.a);
}

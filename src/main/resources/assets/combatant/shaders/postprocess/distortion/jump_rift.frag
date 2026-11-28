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
uniform sampler2D u_RiftGlow;
layout(std140) uniform JumpRifts {
    mat4 u_InvViewProj;
    vec4 u_Frame;
    vec4 u_DepthTransform;
    vec4 u_Material;
    vec4 u_Rifts[96];
};
layout(std140) uniform RiftPathsA { vec4 u_PathsA[1024]; };
layout(std140) uniform RiftPathsB { vec4 u_PathsB[1024]; };
layout(location = 0) in vec2 v_TexCoord;
layout(location = 0) out vec4 color;
const float INF = 1e8;
const float TAU = 6.28318530718;

vec3 unproject(vec2 uv, float z) {
    vec4 p = u_InvViewProj * vec4(uv * 2.0 - 1.0, z, 1.0);
    return p.xyz / (abs(p.w) > 1e-8 ? p.w : 1e-8);
}
float sceneDistance(vec2 uv) {
    float d = texture(u_Depth, uv).r;
    bool valid = u_DepthTransform.x < 1.5 ? d > 1e-6 : d < 1.0 - 1e-6;
    return valid ? length(unproject(uv, d * u_DepthTransform.x + u_DepthTransform.y)) : INF;
}
vec4 tint(int i, vec2 radial) {
    float angle = dot(radial, radial) > 1e-12 ? atan(radial.y, radial.x) : 0.0;
    float sector = fract(angle / TAU + 1.0) * 4.0;
    int k = int(floor(sector));
    vec4 c = mix(u_Rifts[i * 6 + 2 + k], u_Rifts[i * 6 + 2 + ((k + 1) & 3)], fract(sector));
    return vec4(combatantMaterialColor(c.rgb), c.a);
}
vec4 pathVector(int i, int branch, int vectorIndex) {
    int offset = ((i % 8) * 16 + branch) * 8 + vectorIndex;
    return i < 8 ? u_PathsA[offset] : u_PathsB[offset];
}
vec2 pointAt(int i, int branch, int pointIndex) {
    vec4 pair = pathVector(i, branch, pointIndex / 2);
    return (pointIndex & 1) == 0 ? pair.xy : pair.zw;
}
float distanceToPath(int i, int branch, vec2 q, int stride, out float along, out vec2 delta) {
    float best = INF;
    along = 0.0;
    delta = vec2(0.0);
    vec2 a = pointAt(i, branch, 0);
    for (int j = stride; j <= 12; j += stride) {
        vec2 b = pointAt(i, branch, j);
        vec2 ab = b - a;
        float t = clamp(dot(q - a, ab) / max(dot(ab, ab), 1e-9), 0.0, 1.0);
        vec2 d = q - (a + ab * t);
        float sq = dot(d, d);
        if (sq < best) {
            best = sq;
            along = (float(j - stride) + t * float(stride)) / 12.0;
            delta = d;
        }
        a = b;
    }
    return sqrt(best);
}
float gaussian(float d, float w) {
    float x = d / max(w, 1e-5);
    return exp(-x * x);
}
bool cylinder(vec2 origin, vec2 direction, float radius, inout vec2 span) {
    float a = dot(direction, direction), c = dot(origin, origin) - radius * radius;
    if (a < 1e-10) return c <= 0.0 && span.y > span.x;
    float b = dot(origin, direction), disc = b * b - a * c;
    if (disc <= 0.0) return false;
    float root = sqrt(disc);
    span = vec2(max(span.x, (-b - root) / a), min(span.y, (-b + root) / a));
    return span.y > span.x;
}
vec2 slab(vec3 ray, vec3 center, float height, float limit) {
    if (abs(ray.y) < 1e-6) return center.y <= 0.0 && center.y + height >= 0.0
            ? vec2(0.0, limit) : vec2(1.0, 0.0);
    vec2 y = vec2(center.y, center.y + height) / ray.y;
    return vec2(max(0.0, min(y.x, y.y)), min(limit, max(y.x, y.y)));
}
float depthMatch(float a, float b) {
    if ((a >= INF) != (b >= INF)) return 0.0;
    if (a >= INF) return 1.0;
    float tolerance = max(0.06, a * 0.015);
    return 1.0 - smoothstep(tolerance, tolerance * 3.0, abs(a - b));
}
vec3 upsampleGlow(vec2 uv, float limit, bool useDepth) {
    vec3 filtered = texture(u_RiftGlow, uv).rgb;
    if (!useDepth || dot(filtered, filtered) < 1e-12) return filtered;
    vec2 size = vec2(textureSize(u_RiftGlow, 0));
    vec2 pixel = uv * size - 0.5;
    vec2 f = fract(pixel);
    vec2 origin = floor(pixel);
    vec3 sum = vec3(0.0);
    float weight = 0.0;
    for (int y = 0; y <= 1; ++y) for (int x = 0; x <= 1; ++x) {
        vec2 q = (clamp(origin + vec2(x, y), vec2(0.0), size - 1.0) + 0.5) / size;
        float w = (x == 0 ? 1.0 - f.x : f.x) * (y == 0 ? 1.0 - f.y : f.y);
        w *= depthMatch(limit, sceneDistance(q));
        sum += texture(u_RiftGlow, q).rgb * w;
        weight += w;
    }
    return sum / max(weight, 0.25);
}
void main() {
    vec2 uv = v_TexCoord;
    bool volume = u_Material.w > 0.5 && u_Material.w < 1.5;
    bool useDepth = u_DepthTransform.z > 0.5;
    float limit = useDepth ? sceneDistance(uv) : INF;
    vec3 ray = normalize(unproject(uv, u_DepthTransform.x < 1.5 ? 0.5 : 0.0));
    vec3 rayDx = dFdx(ray), rayDy = dFdy(ray);
    vec3 emission = vec3(0.0);
    float opacity = 0.0;
    vec2 shift = vec2(0.0);
    for (int i = 0; i < int(u_Frame.x + 0.5); ++i) {
        vec4 shape = u_Rifts[i * 6];
        vec4 life = u_Rifts[i * 6 + 1];
        vec3 center = shape.xyz;
        float radius = shape.w;
        float progress = life.x, env = life.y, age = life.z;
        float width0 = radius * 0.03 * u_Frame.z;
        float height = u_Material.y * env;
        if (volume) {
            if (height <= 1e-5) continue;
            vec2 span = slab(ray, center, height, limit);
            if (!cylinder(-center.xz, ray.xz, life.w, span)) continue;
            float mass = 0.0;
            vec3 hue = vec3(0.0);
            for (int b = 0; b < int(u_Frame.y + 0.5); ++b) {
                vec4 tail = pathVector(i, b, 6), bounds = pathVector(i, b, 7);
                float branchHeight = height * (0.65 + 0.35 * fract(tail.w * 0.73));
                float width = mix(width0 * 0.7, width0 * 1.2 * tail.z, bounds.w);
                vec2 part = slab(ray, center, branchHeight, limit);
                part = vec2(max(span.x, part.x), min(span.y, part.y));
                if (!cylinder(-center.xz - bounds.xy, ray.xz, bounds.z + width * 11.0, part)) continue;
                float stepLength = (part.y - part.x) / 8.0;
                for (int k = 0; k < 8; ++k) {
                    vec3 local = ray * (part.x + (float(k) + 0.5) * stepLength) - center;
                    float h = local.y / branchHeight;
                    if (h <= 0.0 || h >= 1.0) continue;
                    float along; vec2 delta;
                    float d = distanceToPath(i, b, local.xz, 2, along, delta);
                    float sigma = width * 2.0 * (1.0 + h * 1.2);
                    if (d > sigma * 2.5) continue;
                    float churn = 0.8 + 0.2 * sin(tail.w + age * 2.5 - h * 6.0 + along * 9.0);
                    float m = gaussian(d, sigma) * (1.0 - h) * (1.0 - h) * churn * stepLength;
                    vec4 c = tint(i, local.xz);
                    hue += c.rgb * c.a * m;
                    mass += m;
                }
            }
            if (mass > 1e-6) emission += hue / mass * (1.0 - exp(-mass * 8.0 / max(radius, 0.1))) * u_Material.x * env * 0.75;
            continue;
        }
        if (abs(ray.y) < 1e-6) continue;
        float plane = center.y / ray.y;
        if (plane <= 0.0 || plane > limit + 0.02) continue;
        vec2 q = (ray * plane - center).xz;
        float radial = length(q);
        if (radial > life.w) continue;
        vec2 dx = plane * (rayDx.xz - ray.xz * rayDx.y / ray.y);
        vec2 dy = plane * (rayDy.xz - ray.xz * rayDy.y / ray.y);
        float aa = max(1e-5, (length(dx) + length(dy)) * 0.4);
        aa = min(aa, width0 * 2.0);
        float core = 0.0, halo = 0.0;
        vec2 localShift = vec2(0.0);
        for (int b = 0; b < int(u_Frame.y + 0.5); ++b) {
            vec4 tail = pathVector(i, b, 6), bounds = pathVector(i, b, 7);
            float maxWidth = width0 * max(1.0, 1.4 * tail.z);
            if (length(q - bounds.xy) > bounds.z + maxWidth * 6.0 + radius * 0.12) continue;
            float along; vec2 delta;
            float d = distanceToPath(i, b, q, 1, along, delta);
            float u = progress < 0.52 ? along : 1.0 - along;
            float width = mix(width0 * (0.25 + 0.75 * u), width0 * 1.4 * tail.z, bounds.w);
            float body = 0.82 + 0.18 * sin(u * 28.0 - age * 6.0 - tail.w);
            float c = (1.0 - smoothstep(max(0.0, width * 0.55 - aa), width + aa, d)) * body;
            float g = gaussian(d, width * 2.2) * 0.6 + gaussian(d, width * 5.0) * 0.05;
            core = max(core, c);
            halo += (1.0 - halo) * g;
            if (u_DepthTransform.w > 0.0 && d > 1e-6) localShift += delta / d * g;
            if (u_Material.z > 0.5 && bounds.w > 0.01) {
                for (int k = 0; k < 2; ++k) {
                    float a = tail.w + float(k) * 2.3 + age * (0.9 + float(k) * 0.5);
                    float r = radius * (0.05 + 0.06 * fract(tail.w * 0.91)) * bounds.w
                            * (0.6 + 0.4 * sin(age * 2.7 + float(k) * 1.9 + tail.w));
                    float dist = length(q - tail.xy - vec2(cos(a), sin(a)) * r);
                    float w = width0 * 0.55;
                    core = max(core, (1.0 - smoothstep(max(0.0, w * 0.5 - aa), w + aa, dist)) * bounds.w);
                    halo += (1.0 - halo) * gaussian(dist, w * 2.5) * 0.5 * bounds.w;
                }
            }
        }
        float central = max(1.0 - smoothstep(0.0, 0.12, progress), smoothstep(0.82, 0.95, progress));
        halo += (1.0 - halo) * gaussian(radial, radius * 0.12) * central;
        core = max(core, (1.0 - smoothstep(radius * 0.015, radius * 0.035, radial)) * central);
        vec4 c = tint(i, q);
        float a = core * env * c.a;
        vec3 rgb = mix(c.rgb, vec3(1.0), u_Frame.w) * a + c.rgb * halo * env * c.a * u_Material.x;
        emission = emission * (1.0 - a) + rgb;
        opacity += (1.0 - opacity) * a;
        shift += vec2(dot(localShift, u_InvViewProj[0].xz), dot(localShift, u_InvViewProj[1].xz)) * env * 0.002;
    }
    if (volume) {
        color = vec4(combatantMaterialOutput(emission), 0.0);
        return;
    }
    vec4 base = texture(u_Texture, uv);
    if (u_DepthTransform.w > 0.0) {
        vec2 resolution = vec2(textureSize(u_Texture, 0));
        shift *= u_DepthTransform.w;
        shift *= min(1.0, 12.0 / max(length(shift * resolution), 1e-6));
        vec2 safe = clamp(uv + shift, 0.5 / resolution, 1.0 - 0.5 / resolution);
        if (dot(shift, shift) > 1e-12) {
            float mask = useDepth ? depthMatch(limit, sceneDistance(safe)) : 1.0;
            base.rgb = mix(base.rgb, texture(u_Texture, safe).rgb, mask);
        }
    }
    vec3 glow = u_Material.w > 1.5 ? upsampleGlow(uv, limit, useDepth) : vec3(0.0);
    color = vec4(combatantMaterialOutput(base.rgb * (1.0 - opacity) + emission + glow), base.a);
}

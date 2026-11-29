/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

const float ambHole_CRITICAL = 2.598076211;
const float ambHole_MIN_IMPACT = 0.3;
const float ambHole_MAX_IMPACT = 36.0;
const float ambHole_IMPACT_SCALE = 20.0;
const float ambHole_EPSILON = 0.00001;
const float ambHole_MAX_ESCAPE = 20.0;

float ambHole_transferX(float b) {
    const float halfWidth = 512.0;
    float column;
    if (b < ambHole_CRITICAL) {
        float t = sqrt(clamp((ambHole_CRITICAL - ambHole_EPSILON - b) /
                      (ambHole_CRITICAL - ambHole_EPSILON - ambHole_MIN_IMPACT), 0.0, 1.0));
        column = (1.0 - t) * (halfWidth - 1.0);
    } else {
        float t = sqrt(clamp((b - ambHole_CRITICAL - ambHole_EPSILON) /
                      (ambHole_MAX_IMPACT - ambHole_CRITICAL - ambHole_EPSILON), 0.0, 1.0));
        column = halfWidth + t * (halfWidth - 1.0);
    }
    return (column + 0.5) / 1024.0;
}

// RG stores a linear 16-bit scalar; row zero stores escape angle / 20.
float ambHole_decode(ivec2 p) {
    vec2 encoded = texelFetch(u_BlackHoleTransfer, p, 0).rg;
    return dot(encoded, vec2(65280.0, 255.0)) / 65535.0;
}

float ambHole_transfer(float x, float row) {
    vec2 texel = vec2(x * 1024.0 - 0.5, row);
    ivec2 lo = ivec2(floor(texel));
    ivec2 hi = min(lo + 1, ivec2(1023));
    vec2 f = fract(texel);
    float a = mix(ambHole_decode(lo), ambHole_decode(ivec2(hi.x, lo.y)), f.x);
    float b = mix(ambHole_decode(ivec2(lo.x, hi.y)), ambHole_decode(hi), f.x);
    return mix(a, b, f.y);
}

float ambHole_inverseRadius(float x, float phi) {
    return ambHole_transfer(x, 1.0 + clamp(phi / TAU, 0.0, 1.0) * 1022.0);
}

float ambHole_noise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash12(i), hash12(i + vec2(1.0, 0.0)), f.x),
               mix(hash12(i + vec2(0.0, 1.0)), hash12(i + vec2(1.0)), f.x), f.y);
}

vec3 ambHole_starLayer(vec3 dir, float scale, float footprint) {
    vec3 p = dir * scale;
    vec3 cell = floor(p);
    float seed = hash12(cell.xy + cell.z * vec2(17.13, 7.91));
    vec3 offset = vec3(hash12(cell.yz + cell.x * 2.17), seed,
                       hash12(cell.zx + cell.y * 3.73)) * 0.56 + 0.22;
    float distanceToStar = length(fract(p) - offset);
    float pixel = max(footprint * scale, 0.01);
    float radius = mix(0.065, 0.14, seed);
    float core = 1.0 - smoothstep(max(0.0, radius - pixel), radius + pixel, distanceToStar);
    float energy = radius / max(radius, pixel);
    return mix(vec3(0.45, 0.64, 1.0), vec3(1.0, 0.78, 0.52), offset.x)
            * core * energy * energy * smoothstep(0.965, 0.997, seed);
}

vec3 ambHole_background(vec3 ray, float footprint) {
    vec3 sky = vec3(0.002, 0.003, 0.007);
    float dust = 1.0 - abs(dot(ray, normalize(vec3(0.32, 0.86, -0.39))));
    sky += vec3(0.009, 0.012, 0.027) * dust * dust * dust * dust;
    return sky + ambHole_starLayer(ray, 58.0, footprint) * 0.50
               + ambHole_starLayer(ray, 134.0, footprint) * 0.23;
}

vec4 ambHole_disk(float invR, float aa, vec3 position, vec3 normal, vec3 side,
                  vec3 observer, float time, vec3 tint) {
    float coverage = smoothstep(1.0 / 14.0 - aa, 1.0 / 12.0 + aa, invR)
                   * (1.0 - smoothstep(1.0 / 3.1 - aa, 1.0 / 2.8 + aa, invR));
    if (coverage <= 0.0) return vec4(0.0);
    float radius = 1.0 / max(invR, 1.0 / 16.0);
    float speed = 4.0 / radius;
    float orbital = time * 0.28 * speed * sqrt(speed);
    vec3 across = cross(normal, side);
    vec2 plane = vec2(dot(position, side), dot(position, across));
    float c = cos(orbital), s = sin(orbital);
    vec2 flow = mat2(c, -s, s, c) * plane;
    float turbulence = ambHole_noise(flow * radius * 2.4);
    float fine = ambHole_noise(flow * radius * 8.0 + turbulence * 2.0);
    float phase = radius * 13.0 + turbulence * 4.0 + fine * 1.3;
    float radialAA = aa * radius * radius;
    float band = 0.5 + 0.5 * sin(phase) * (1.0 - smoothstep(0.025, 0.20, radialAA));
    fine = mix(fine, 0.5, smoothstep(0.025, 0.17, radialAA));
    float textureLight = (0.34 + 0.66 * turbulence) * (0.40 + 0.60 * band) * (0.65 + fine * 0.7);
    float heat = clamp((8.0 - radius) / 5.0, 0.0, 1.0);
    vec3 thermal = mix(vec3(0.72, 0.10, 0.018), vec3(1.0, 0.65, 0.23), heat);
    thermal = mix(thermal, vec3(1.0, 0.91, 0.72), heat * heat * heat);
    vec3 velocity = cross(normal, position);
    float doppler = 1.0 / clamp(1.0 - dot(velocity, observer) * 0.50 / sqrt(radius), 0.65, 1.4);
    float beaming = doppler * doppler * doppler;
    float emission = (0.12 + 2.8 * heat * heat) * textureLight * beaming;
    return vec4(thermal * tint * emission * coverage, coverage * (0.72 + 0.28 * turbulence));
}

vec3 ambHole_render(vec3 ray, float time, float brightness) {
    vec3 axis = normalize(vec3(0.34, 0.62, 0.71));
    vec3 side = normalize(cross(vec3(0.0, 1.0, 0.0), axis));
    vec3 observer = -axis;
    vec3 normal = normalize(cross(axis, side) + observer * 0.16);
    float facing = dot(ray, axis);
    vec3 radial = ray - axis * facing;
    float impact = length(radial) * ambHole_IMPACT_SCALE / max(facing, 0.001);
    float footprint = max(length(dFdx(ray)), length(dFdy(ray)));
    float impactAA = max(fwidth(impact) * 0.55, 0.001);
    if (facing <= 0.0 || impact >= ambHole_MAX_IMPACT ||
            any(notEqual(textureSize(u_BlackHoleTransfer, 0), ivec2(1024)))) {
        return ambHole_background(ray, footprint) * brightness;
    }
    radial /= max(length(radial), 1e-6);
    float x = ambHole_transferX(impact);
    float crossing = atan(dot(normal, observer), -dot(normal, radial));
    float first = ambHole_inverseRadius(x, crossing);
    float second = ambHole_inverseRadius(x, crossing + PI);
    float aaFirst = clamp(fwidth(first) * 0.65, 0.0003, 0.025);
    float aaSecond = clamp(fwidth(second) * 0.65, 0.0003, 0.025);
    vec3 position = observer * cos(crossing) + radial * sin(crossing);
    vec3 tint = mix(vec3(1.0), ambienceTint(atan(ray.z, ray.x), 0.5, time), 0.55);
    vec4 nearDisk = ambHole_disk(first, aaFirst, position, normal, side, observer, time, tint);
    vec4 farDisk = ambHole_disk(second, aaSecond, -position, normal, side, observer, time, tint);
    float shadow = smoothstep(ambHole_CRITICAL - impactAA, ambHole_CRITICAL + impactAA, impact);
    float escape = ambHole_transfer(x, 0.0) * ambHole_MAX_ESCAPE;
    float deflection = max(0.0, escape - PI) * (1.0 - smoothstep(24.0, ambHole_MAX_IMPACT, impact));
    float angle = atan(length(ray - axis * facing), facing) - deflection;
    vec3 bent = normalize(axis * cos(angle) + radial * sin(angle));
    float lensFootprint = footprint * (1.0 + 2.0 / max(abs(impact - ambHole_CRITICAL), 0.12));
    vec3 background = ambHole_background(bent, lensFootprint) * shadow;
    float delta = abs(impact - ambHole_CRITICAL);
    float ringWidth = 0.025;
    float ring = (1.0 - smoothstep(max(0.0, ringWidth - impactAA), ringWidth + impactAA, delta))
               * min(1.0, ringWidth / impactAA);
    float halo = 0.10 / (1.0 + 22.0 * delta * delta);
    vec3 rim = tint * vec3(1.0, 0.58, 0.25) * (ring * 1.4 + halo);
    vec3 light = nearDisk.rgb + (1.0 - nearDisk.a) *
            (farDisk.rgb * 0.72 + (1.0 - farDisk.a) * (background + rim));
    return light * brightness;
}

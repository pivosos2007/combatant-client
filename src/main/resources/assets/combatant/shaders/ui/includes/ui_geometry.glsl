/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
#ifndef COMBATANT_UI_GEOMETRY_GLSL
#define COMBATANT_UI_GEOMETRY_GLSL
/* Shared signed-distance geometry for UI shape and material shaders. */
float roundedBoxSdf(vec2 p, vec2 halfSize, float radius) {
    float r = clamp(radius, 0.0, min(halfSize.x, halfSize.y));
    vec2 q = abs(p) - halfSize + r;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

float uiCornerExtent(float value) {
    return (isnan(value) || isinf(value)) ? 0.0 : max(value, 0.0);
}

vec4 normalizeRadii(vec4 radii, vec2 size) {
    vec4 r = vec4(uiCornerExtent(radii.x), uiCornerExtent(radii.y),
            uiCornerExtent(radii.z), uiCornerExtent(radii.w));
    if (min(size.x, size.y) <= 0.0) return vec4(0.0);
    float maxR = max(max(r.x, r.y), max(r.z, r.w));
    if (maxR <= 0.5 * min(size.x, size.y)) return r;
    // Divide before summing to avoid overflow for large authored extents.
    vec4 ratios = r / maxR;
    float horizontal = max(ratios.x + ratios.y, ratios.w + ratios.z);
    float vertical = max(ratios.x + ratios.w, ratios.y + ratios.z);
    return ratios * min(maxR, min(size.x / horizontal, size.y / vertical));
}

float uiRoundedCornerDistance(vec2 inward, float radius) {
    vec2 q = vec2(radius) - inward;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - radius;
}

float roundedCornersSdf(vec2 p, vec2 halfSize, vec4 radii) {
    if (max(max(radii.x, radii.y), max(radii.z, radii.w)) <= min(halfSize.x, halfSize.y)) {
        vec2 corner = p.x < 0.0 ? vec2(radii.x, radii.w) : vec2(radii.y, radii.z);
        float radius = p.y < 0.0 ? corner.x : corner.y;
        vec2 q = abs(p) - halfSize + radius;
        return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - radius;
    }
    // A fitted corner may cross the box center. Intersect all four inward
    // rounded half-plane pairs instead of selecting the radius by quadrant.
    // The maximum is exact inside; outside it is a conservative distance to the intersection.
    float tl = uiRoundedCornerDistance(halfSize + p, radii.x);
    float tr = uiRoundedCornerDistance(halfSize + vec2(-p.x, p.y), radii.y);
    float br = uiRoundedCornerDistance(halfSize - p, radii.z);
    float bl = uiRoundedCornerDistance(halfSize + vec2(p.x, -p.y), radii.w);
    return max(max(tl, tr), max(br, bl));
}

float squircleSdf(vec2 p, vec2 halfSize, float exponent) {
    vec2 h = max(halfSize, vec2(0.0001));
    float n = clamp(exponent, 2.0, 16.0);
    vec2 q = abs(p) / h;
    vec2 qn = pow(q, vec2(n));
    float implicit = qn.x + qn.y - 1.0;
    vec2 gradient = n * vec2(
        pow(max(q.x, 0.000001), n - 1.0) / h.x,
        pow(max(q.y, 0.000001), n - 1.0) / h.y
    );
    float radial = (pow(max(qn.x + qn.y, 0.000001), 1.0 / n) - 1.0) * min(h.x, h.y);
    return length(gradient) > 0.00001 ? implicit / length(gradient) : radial;
}

float cornerCut(float u, float v, float cutX, float cutY) {
    if (cutX <= 0.0001 || cutY <= 0.0001) return -1.0;
    return (1.0 - u / cutX - v / cutY) / length(vec2(1.0 / cutX, 1.0 / cutY));
}

float chamferSdf(vec2 p, vec2 halfSize, vec4 cutX, vec4 cutY) {
    vec2 q = abs(p);
    float d = max(q.x - halfSize.x, q.y - halfSize.y);
    float left = p.x + halfSize.x;
    float right = halfSize.x - p.x;
    float top = p.y + halfSize.y;
    float bottom = halfSize.y - p.y;
    float tl = cornerCut(left, top, cutX.x, cutY.x);
    float tr = cornerCut(right, top, cutX.y, cutY.y);
    float br = cornerCut(right, bottom, cutX.z, cutY.z);
    float bl = cornerCut(left, bottom, cutX.w, cutY.w);
    return max(d, max(max(tl, tr), max(br, bl)));
}

#endif // COMBATANT_UI_GEOMETRY_GLSL

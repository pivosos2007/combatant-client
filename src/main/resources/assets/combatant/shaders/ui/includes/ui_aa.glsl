/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/* Shared analytic UI antialiasing helpers. Distances and softness are in logical pixels. */
float pixelAa(vec2 logicalScale) {
    return max(max(logicalScale.x, logicalScale.y), 0.0001);
}

/*
 * Use the Euclidean screen-space SDF gradient instead of fwidth(d)'s Manhattan norm.
 * The latter widens diagonal/rounded edges relative to horizontal and vertical ones,
 * which makes otherwise identical silhouettes look subtly different at corners.
 * Keep one framebuffer-pixel as the minimum footprint for stable fractional GUI scales.
 */
float analyticAa(float d, vec2 logicalScale, float softness) {
    vec2 derivative = vec2(dFdx(d), dFdy(d));
    float footprint = max(pixelAa(logicalScale), max(length(derivative), 0.0001));
    return footprint + max(0.0, softness);
}

float analyticAa(float d, vec2 logicalScale) {
    return analyticAa(d, logicalScale, 0.0);
}

float coverage(float d, float aa) {
    return clamp(0.5 - d / max(aa, 0.0001), 0.0, 1.0);
}

float uiHalfPlaneCoverage(float distance, vec2 gradient) {
    vec2 g = abs(gradient);
    float a = max(max(g.x, g.y), 0.0001);
    float b = min(g.x, g.y);
    if (b < 0.00001) return clamp(0.5 - distance / a, 0.0, 1.0);
    float z = 0.5 * (a + b) - distance;
    if (z <= 0.0) return 0.0;
    if (z >= a + b) return 1.0;
    if (z < b) return z * z / (2.0 * a * b);
    if (z <= a) return (z - b * 0.5) / a;
    float tail = a + b - z;
    return 1.0 - tail * tail / (2.0 * a * b);
}

float uiIntervalCoverage(float value, float low, float high, vec2 gradient) {
    return clamp(uiHalfPlaneCoverage(value - high, gradient)
            - uiHalfPlaneCoverage(value - low, gradient), 0.0, 1.0);
}

float uiRectCoverage(vec2 local, vec4 rect) {
    vec2 dx = dFdx(local);
    vec2 dy = dFdy(local);
    vec2 high = rect.xy + rect.zw;
    return uiIntervalCoverage(local.x, rect.x, high.x, vec2(dx.x, dy.x))
            * uiIntervalCoverage(local.y, rect.y, high.y, vec2(dx.y, dy.y));
}

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#include <combatant:shaders/ui/includes/ui_aa.glsl>
#include <combatant:shaders/ui/includes/ui_geometry.glsl>

float glowFalloff(float t, float profile) {
    t = clamp(t, 0.0, 1.0);
    if (profile < 0.5) return 1.0 - t;
    if (profile < 1.5) return 1.0 - smoothstep(0.0, 1.0, t);
    if (profile < 2.5) {
        const float tail = 0.0183156389;
        return max(0.0, (exp(-4.0 * t * t) - tail) / (1.0 - tail));
    }
    if (profile < 3.5) {
        const float tail = 0.0183156389;
        return max(0.0, (exp(-4.0 * t) - tail) / (1.0 - tail));
    }
    const float tail = 0.00247875218;
    float nearField = max(0.0, (exp(-6.0 * t) - tail) / (1.0 - tail));
    return mix(1.0 - smoothstep(0.0, 1.0, t), nearField, 0.65);
}

float exteriorGlowCoverage(float d, vec2 logicalScale, float softness,
                           float coreWidth, float haloRadius, float profile) {
    float aa = analyticAa(d, logicalScale);
    float outside = 1.0 - coverage(d, aa + max(softness, 0.0));
    float reach = coreWidth + haloRadius;
    if (reach <= 0.0) return 0.0;
    float outer = coverage(d - reach, aa);
    if (haloRadius <= 0.0) return outside * outer;
    float t = (max(d, 0.0) - coreWidth) / haloRadius;
    return outside * outer * glowFalloff(t, profile);
}

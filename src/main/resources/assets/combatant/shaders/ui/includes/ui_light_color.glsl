/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#ifndef COMBATANT_UI_LIGHT_COLOR
#define COMBATANT_UI_LIGHT_COLOR

// RGBA16F cannot store values above 65504. Bound every accumulation/bright-pass
// write before conversion; allow HDR headroom without infinity in deeper groups.
vec3 uiFiniteLight(vec3 energy) {
    return clamp(energy, vec3(0.0), vec3(60000.0));
}

vec3 uiLightToLinear(vec3 rgb) {
    rgb = clamp(rgb, 0.0, 1.0);
    return mix(pow((rgb + 0.055) / 1.055, vec3(2.4)), rgb / 12.92,
            lessThanEqual(rgb, vec3(0.04045)));
}

vec3 uiLightToDisplay(vec3 rgb) {
    rgb = clamp(rgb, 0.0, 1.0);
    return mix(1.055 * pow(rgb, vec3(1.0 / 2.4)) - 0.055, rgb * 12.92,
            lessThanEqual(rgb, vec3(0.0031308)));
}

// Bounded display resolve only. The energy attachment itself remains linear and unclamped.
// Energy is coverage weighted; divide by output alpha exactly once before straight-RGB resolve.
vec3 uiResolveLight(vec3 premultiplied, float alpha, vec3 energy) {
    if (alpha <= 0.0 || !any(greaterThan(energy, vec3(0.0)))) return premultiplied;
    vec3 base = uiLightToLinear(premultiplied / alpha);
    vec3 transmission = exp(-max(energy, vec3(0.0)) / alpha);
    return uiLightToDisplay(vec3(1.0) - (vec3(1.0) - base) * transmission) * alpha;
}
#endif

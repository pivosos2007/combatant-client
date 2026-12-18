/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#ifndef COMBATANT_UI_SPATIAL_COVERAGE
#define COMBATANT_UI_SPATIAL_COVERAGE

float spatialMaskAt(sampler2D mask, ivec2 p, ivec2 extent) {
    if (any(lessThan(p, ivec2(0))) || any(greaterThanEqual(p, extent))) return 0.0;
    return texelFetch(mask, p, 0).a;
}

// Bilinear subpixel displacement with transparent borders independent of sampler wrapping.
float spatialDisplacedMask(sampler2D mask, ivec2 pixel, ivec2 extent, vec2 offset) {
    vec2 p = vec2(pixel) - offset;
    ivec2 base = ivec2(floor(p));
    vec2 f = fract(p);
    float a = mix(spatialMaskAt(mask, base, extent), spatialMaskAt(mask, base + ivec2(1, 0), extent), f.x);
    float b = mix(spatialMaskAt(mask, base + ivec2(0, 1), extent), spatialMaskAt(mask, base + ivec2(1, 1), extent), f.x);
    return mix(a, b, f.y);
}
#endif

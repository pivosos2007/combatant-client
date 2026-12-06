/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
#ifndef COMBATANT_WORLD_RAY_GLSL
#define COMBATANT_WORLD_RAY_GLSL

vec3 combatantWorldRay(mat4 inverseProjection, mat4 inverseView, vec2 uv) {
    // View effects include translation in the projection. Subtract homogeneous
    // reversed-Z endpoints to remove it, including when the far plane has w=0.
    vec2 ndc = uv * 2.0 - 1.0;
    vec4 nearPoint = inverseProjection * vec4(ndc, 1.0, 1.0);
    vec4 farPoint = inverseProjection * vec4(ndc, 0.0, 1.0);
    vec3 direction = farPoint.xyz * nearPoint.w - nearPoint.xyz * farPoint.w;
    return normalize(mat3(inverseView) * direction);
}

#endif

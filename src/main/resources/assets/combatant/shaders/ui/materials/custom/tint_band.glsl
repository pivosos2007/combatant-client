/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

// @ui-material-parameters float intensity, argb tint, bool enabled
// Returns straight RGB and an opacity multiplier. Coverage and global opacity remain engine-owned.
vec4 uiMaterialShade(vec3 baseColor, vec2 local, vec2 size) {
    if (!uiParam_enabled()) return vec4(baseColor, 1.0);
    vec4 tint = uiParam_tint();
    float t = clamp(local.y / max(size.y, 0.0001), 0.0, 1.0);
    float weight = uiParam_intensity() * tint.a * (1.0 - smoothstep(0.35, 0.85, t));
    return vec4(mix(baseColor, tint.rgb, weight), 1.0);
}

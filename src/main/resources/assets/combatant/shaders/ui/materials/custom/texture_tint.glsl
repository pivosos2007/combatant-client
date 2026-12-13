/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

// @ui-material-parameters float intensity, texture pattern
vec4 uiMaterialShade(vec3 baseColor, vec2 local, vec2 size) {
    vec4 texel = uiSample_pattern(clamp(local / max(size, vec2(0.0001)), 0.0, 1.0));
    return vec4(mix(baseColor, texel.rgb, uiParam_intensity() * texel.a), 1.0);
}

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
// @ui-material-parameters float intensity, scene backdrop
vec4 uiMaterialShade(vec3 baseColor, vec2 local, vec2 size) {
    vec3 behind = uiSample_backdrop(vec2(0.0)).rgb;
    return vec4(mix(baseColor, behind, uiParam_intensity()), 1.0);
}

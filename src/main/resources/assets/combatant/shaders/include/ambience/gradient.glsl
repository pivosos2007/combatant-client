/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

vec3 ambienceGradientSky(vec3 rd, vec2 uv, float time, float brightness) {
    float altitude = smoothstep(-0.20, 0.80, rd.y);
    vec3 tint = ambienceTint(atan(rd.z, rd.x), altitude, time);
    return mix(vec3(0.008, 0.012, 0.024), tint * 0.32, altitude) * brightness;
}

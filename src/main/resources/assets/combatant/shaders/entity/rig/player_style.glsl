/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */

/*
 * Procedural shader styles for PlayerModel replacement surfaces.
 * styleParams.x selects the style (0 = Vanilla, which must remain untouched),
 * .y is the animation clock in seconds, .z is a deterministic per-player variant.
 */
vec3 combatantApplyPlayerStyle(vec3 shaded, vec3 albedo, vec3 normal, vec2 uv,
                               vec3 worldLight, float directional, vec4 styleParams) {
    float style = floor(styleParams.x + 0.5);
    if (style < 0.5) return shaded;
    float time = styleParams.y;
    float variant = styleParams.z;
    float phase = variant * 6.28318530718;
    float facing = clamp(abs(normal.z), 0.0, 1.0);
    float lightLevel = dot(worldLight, vec3(0.333333));

    if (style < 1.5) {
        // Neon Rim: glossy body with pulsing cyan/magenta edge light.
        vec3 cyan = vec3(0.08, 0.92, 1.0);
        vec3 magenta = vec3(1.0, 0.18, 0.86);
        float hueMix = 0.5 + 0.5 * sin(time * 0.85 + phase + normal.y * 1.8);
        vec3 neonColor = mix(cyan, magenta, hueMix);
        float rim = pow(1.0 - facing, 1.9);
        float sweep = 0.5 + 0.5 * sin(uv.y * 22.0 - time * 3.2 + phase * 2.0 + uv.x * 5.0);
        float pulse = 0.8 + 0.2 * sin(time * 2.6 + phase);
        vec3 body = shaded * mix(0.72, 0.52, rim) + shaded * 0.16;
        body += neonColor * shaded * 0.12;
        vec3 rimGlow = neonColor * (rim * 1.05 + pow(rim, 3.0) * 0.7) * pulse;
        rimGlow += neonColor * sweep * rim * 0.22;
        return clamp(body + rimGlow, 0.0, 1.0);
    }
    if (style < 2.5) {
        // Hologram: cyan scanlines, flicker and a bright horizontal sweep band.
        vec3 holoColor = vec3(0.16, 0.94, 1.0);
        float scan = 0.5 + 0.5 * sin(gl_FragCoord.y * 1.15 - time * 5.5 + phase * 3.0);
        float scanMask = smoothstep(0.32, 0.86, scan);
        float bandPos = fract(gl_FragCoord.y * 0.0032 - time * 0.17 + variant * 0.37);
        float band = 1.0 - smoothstep(0.0, 0.07, abs(bandPos - 0.5));
        float flicker = 0.9 + 0.1 * sin(time * 17.0 + phase * 5.0);
        float lum = dot(shaded, vec3(0.299, 0.587, 0.114));
        vec3 ghost = mix(vec3(lum), shaded, 0.35) * holoColor;
        ghost = mix(ghost, shaded * holoColor, 0.4);
        float rim = pow(1.0 - facing, 1.7);
        vec3 holo = ghost * (0.55 + 0.45 * scanMask) * flicker;
        holo += holoColor * (rim * 0.78 + band * 0.42);
        holo += holoColor * albedo * 0.08 * scanMask;
        holo.r += rim * 0.10;
        holo.b += rim * 0.14;
        return clamp(holo, 0.0, 1.0);
    }
    if (style < 3.5) {
        // Frost: desaturated ice tint, white-blue rim and crystalline shimmers.
        vec3 frostTint = vec3(0.70, 0.89, 1.0);
        float lum = dot(shaded, vec3(0.299, 0.587, 0.114));
        vec3 frosted = mix(shaded, vec3(lum) * frostTint, 0.38);
        vec3 ice = frosted * vec3(0.88, 0.97, 1.10);
        float rim = pow(1.0 - facing, 1.6);
        float sparkle = pow(max(0.0, 0.5 + 0.5 * sin(uv.x * 47.0 + uv.y * 31.0
                + time * 2.1 + phase * 4.0)), 9.0);
        float glint = 0.5 + 0.5 * sin(uv.y * 26.0 - time * 1.4 + uv.x * 13.0 + phase);
        ice += frostTint * (rim * 0.58 + sparkle * 0.32 + lightLevel * 0.10);
        ice += vec3(0.86, 0.96, 1.0) * sparkle * glint * 0.18;
        ice *= 0.94 + 0.06 * directional;
        return clamp(ice, 0.0, 1.0);
    }
    if (style < 4.5) {
        // Ember / Inferno: charred warm body with animated molten cracks and rim fire.
        float heatA = 0.5 + 0.5 * sin(uv.x * 27.0 + uv.y * 17.0 + phase * 4.0);
        float heatB = 0.5 + 0.5 * cos(uv.y * 35.0 - time * 2.8 + uv.x * 9.0 + phase * 3.0);
        float cracks = clamp(pow(clamp(heatA * heatB, 0.0, 1.0), 3.0) * 2.0, 0.0, 1.0);
        float rim = pow(1.0 - facing, 1.8);
        float flicker = 0.84 + 0.16 * sin(time * 7.5 + phase * 6.0 + uv.y * 4.0);
        vec3 charred = shaded * vec3(1.12, 0.58, 0.32) * 0.74;
        vec3 hot = mix(vec3(1.0, 0.20, 0.04), vec3(1.0, 0.78, 0.24), cracks);
        vec3 ember = charred + hot * (cracks * 0.85 + rim * 0.60) * flicker;
        ember += worldLight * vec3(0.14, 0.035, 0.005) * flicker;
        return clamp(ember, 0.0, 1.0);
    }
    if (style < 5.5) {
        // Prism / Chromatic: iridescent rainbow sheen with chromatic rim shear.
        float hue = fract(time * 0.07 + variant + normal.y * 0.22 + uv.x * 0.35 + uv.y * 0.15);
        vec3 spectrum = 0.5 + 0.5 * cos(6.28318530718 * (hue + vec3(0.0, 0.333333, 0.666667)));
        float rim = pow(1.0 - facing, 1.45);
        float pulse = 0.78 + 0.22 * sin(time * 2.2 + phase);
        float lum = dot(shaded, vec3(0.299, 0.587, 0.114));
        vec3 sheen = mix(shaded, vec3(lum) * vec3(0.88, 0.92, 1.06), 0.22);
        vec3 prism = sheen * (0.86 + 0.14 * spectrum);
        prism += spectrum * (rim * 0.88 + 0.06) * pulse;
        float shear = sin(time * 2.1 + uv.y * 18.0 + phase) * 0.08 * rim;
        prism.r *= 1.0 + shear;
        prism.b *= 1.0 - shear;
        prism += spectrum * 0.10 * (0.5 + 0.5 * sin(uv.x * 17.0 + uv.y * 23.0 + time * 1.6 + phase));
        return clamp(prism, 0.0, 1.0);
    }
    return shaded;
}

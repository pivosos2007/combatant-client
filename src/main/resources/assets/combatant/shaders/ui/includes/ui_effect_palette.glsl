/*
 * Shared palette ABI for native UI effects. Four flat uvec4 inputs carry sixteen packed AARRGGBB slots.
 * Effects interpret slots through their own ramp/stop parameters; no component defaults live here.
 */
layout(location = 7) flat in uvec4 v_Palette0;
layout(location = 8) flat in uvec4 v_Palette1;
layout(location = 9) flat in uvec4 v_Palette2;
layout(location = 10) flat in uvec4 v_Palette3;

uint uiPaletteWord(int index) {
    if (index < 4) {
        if (index == 0) return v_Palette0.x;
        if (index == 1) return v_Palette0.y;
        if (index == 2) return v_Palette0.z;
        return v_Palette0.w;
    }
    if (index < 8) {
        int i = index - 4;
        if (i == 0) return v_Palette1.x;
        if (i == 1) return v_Palette1.y;
        if (i == 2) return v_Palette1.z;
        return v_Palette1.w;
    }
    if (index < 12) {
        int i = index - 8;
        if (i == 0) return v_Palette2.x;
        if (i == 1) return v_Palette2.y;
        if (i == 2) return v_Palette2.z;
        return v_Palette2.w;
    }
    int i = index - 12;
    if (i == 0) return v_Palette3.x;
    if (i == 1) return v_Palette3.y;
    if (i == 2) return v_Palette3.z;
    if (i == 3) return v_Palette3.w;
    return 0u;
}

vec4 uiPalette(int index) {
    uint c = uiPaletteWord(clamp(index, 0, 15));
    return vec4(float((c >> 16u) & 255u), float((c >> 8u) & 255u), float(c & 255u), float((c >> 24u) & 255u)) / 255.0;
}

vec3 uiPaletteRgb(int index) {
    return uiPalette(index).rgb;
}

vec3 uiPaletteRamp(int base, int count, float t) {
    int stops = clamp(count, 1, 16);
    if (stops == 1) return uiPaletteRgb(base);
    float x = clamp(t, 0.0, 1.0) * float(stops - 1);
    int lower = int(floor(x));
    int upper = min(lower + 1, stops - 1);
    return mix(uiPaletteRgb(base + lower), uiPaletteRgb(base + upper), fract(x));
}

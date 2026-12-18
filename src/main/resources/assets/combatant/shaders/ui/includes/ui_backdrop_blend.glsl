/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#ifndef COMBATANT_UI_BACKDROP_BLEND_GLSL
#define COMBATANT_UI_BACKDROP_BLEND_GLSL

float combatantBlendLuma(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

// Standard color blends are independent of coverage, alpha representation and optics.
// IDs match UiBackdropBlendMode.shaderId(); 6..10 remain reserved for optical responses.
const int COMBATANT_BLEND_NORMAL = 0;
const int COMBATANT_BLEND_MULTIPLY = 1;
const int COMBATANT_BLEND_SCREEN = 2;
const int COMBATANT_BLEND_OVERLAY = 3;
const int COMBATANT_BLEND_DIFFERENCE = 4;
const int COMBATANT_BLEND_EXCLUSION = 5;
const int COMBATANT_BLEND_DARKEN = 11;
const int COMBATANT_BLEND_LIGHTEN = 12;
const int COMBATANT_BLEND_COLOR_DODGE = 13;
const int COMBATANT_BLEND_COLOR_BURN = 14;
const int COMBATANT_BLEND_HARD_LIGHT = 15;
const int COMBATANT_BLEND_SOFT_LIGHT = 16;
const int COMBATANT_BLEND_HUE = 17;
const int COMBATANT_BLEND_SATURATION = 18;
const int COMBATANT_BLEND_COLOR = 19;
const int COMBATANT_BLEND_LUMINOSITY = 20;

vec3 combatantBlendOverlay(vec3 backdrop, vec3 source) {
    vec3 low = 2.0 * backdrop * source;
    vec3 high = 1.0 - 2.0 * (1.0 - backdrop) * (1.0 - source);
    return mix(low, high, step(vec3(0.5), backdrop));
}

// The endpoint order matters: dodge(0,1) is zero; burn(1,0) is one.
float combatantBlendDodge(float b, float s) {
    if (b == 0.0) return 0.0;
    if (s == 1.0) return 1.0;
    return min(1.0, b / (1.0 - s));
}

float combatantBlendBurn(float b, float s) {
    if (b == 1.0) return 1.0;
    if (s == 0.0) return 0.0;
    return 1.0 - min(1.0, (1.0 - b) / s);
}

float combatantBlendSoftLight(float b, float s) {
    if (s <= 0.5) return b - (1.0 - 2.0 * s) * b * (1.0 - b);
    float d = b <= 0.25 ? ((16.0 * b - 12.0) * b + 4.0) * b : sqrt(b);
    return b + (2.0 * s - 1.0) * (d - b);
}

float combatantBlendMin(vec3 c) { return min(c.r, min(c.g, c.b)); }
float combatantBlendMax(vec3 c) { return max(c.r, max(c.g, c.b)); }

// W3C compositing luminosity, intentionally distinct from the Rec.709 optical gray response.
float combatantBlendLum(vec3 c) { return dot(c, vec3(0.30, 0.59, 0.11)); }
float combatantBlendSat(vec3 c) { return combatantBlendMax(c) - combatantBlendMin(c); }

vec3 combatantBlendSetSat(vec3 c, float saturation) {
    float lo = combatantBlendMin(c);
    float span = combatantBlendMax(c) - lo;
    // Normalizing the whole vector preserves component order, including ties, without sorting.
    if (span <= 0.0) return vec3(0.0);
    return ((c - vec3(lo)) / span) * saturation;
}

vec3 combatantBlendSetLum(vec3 c, float luminosity) {
    c += vec3(luminosity - combatantBlendLum(c));
    float lo = combatantBlendMin(c);
    float hi = combatantBlendMax(c);
    // Compress out-of-gamut channels toward the requested luminosity, rather than clipping
    // channels independently and changing hue/luminosity. Inputs have a span <= 1.
    if (lo < 0.0) c = vec3(luminosity) + (c - vec3(luminosity)) * (luminosity / (luminosity - lo));
    if (hi > 1.0) c = vec3(luminosity) + (c - vec3(luminosity)) * ((1.0 - luminosity) / (hi - luminosity));
    return clamp(c, 0.0, 1.0);
}

// B(Cb,Cs), per W3C Compositing and Blending Level 1, section 10.
// Both inputs are straight display RGB; alpha, Porter-Duff composition, texture reads and
// transfer functions are caller responsibilities. Unknown or optical opcodes return Cs.
vec3 combatantBlendRgb(vec3 backdrop, vec3 source, int mode) {
    backdrop = clamp(backdrop, 0.0, 1.0);
    source = clamp(source, 0.0, 1.0);
    if (mode == COMBATANT_BLEND_MULTIPLY) return backdrop * source;
    if (mode == COMBATANT_BLEND_SCREEN) return 1.0 - (1.0 - backdrop) * (1.0 - source);
    if (mode == COMBATANT_BLEND_OVERLAY) return combatantBlendOverlay(backdrop, source);
    if (mode == COMBATANT_BLEND_DIFFERENCE) return abs(backdrop - source);
    if (mode == COMBATANT_BLEND_EXCLUSION) return backdrop + source - 2.0 * backdrop * source;
    if (mode == COMBATANT_BLEND_DARKEN) return min(backdrop, source);
    if (mode == COMBATANT_BLEND_LIGHTEN) return max(backdrop, source);
    if (mode == COMBATANT_BLEND_COLOR_DODGE) return vec3(
            combatantBlendDodge(backdrop.r, source.r), combatantBlendDodge(backdrop.g, source.g), combatantBlendDodge(backdrop.b, source.b));
    if (mode == COMBATANT_BLEND_COLOR_BURN) return vec3(
            combatantBlendBurn(backdrop.r, source.r), combatantBlendBurn(backdrop.g, source.g), combatantBlendBurn(backdrop.b, source.b));
    if (mode == COMBATANT_BLEND_HARD_LIGHT) return combatantBlendOverlay(source, backdrop);
    if (mode == COMBATANT_BLEND_SOFT_LIGHT) return vec3(
            combatantBlendSoftLight(backdrop.r, source.r), combatantBlendSoftLight(backdrop.g, source.g), combatantBlendSoftLight(backdrop.b, source.b));
    if (mode == COMBATANT_BLEND_HUE) return combatantBlendSetLum(
            combatantBlendSetSat(source, combatantBlendSat(backdrop)), combatantBlendLum(backdrop));
    if (mode == COMBATANT_BLEND_SATURATION) return combatantBlendSetLum(
            combatantBlendSetSat(backdrop, combatantBlendSat(source)), combatantBlendLum(backdrop));
    if (mode == COMBATANT_BLEND_COLOR) return combatantBlendSetLum(source, combatantBlendLum(backdrop));
    if (mode == COMBATANT_BLEND_LUMINOSITY) return combatantBlendSetLum(backdrop, combatantBlendLum(source));
    return source;
}

// Straight source RGB adjusted for blend strength and backdrop alpha, before source-over.
// The caller retains the original source alpha and premultiplies this result only if its
// output contract requires it. A transparent backdrop cannot tint the source. This helper
// does not itself composite, change alpha, or sample an attachment.
vec3 combatantBlendSource(vec3 backdrop, vec3 source, float backdropAlpha, int mode, float strength) {
    source = clamp(source, 0.0, 1.0);
    float weight = clamp(backdropAlpha, 0.0, 1.0) * clamp(strength, 0.0, 1.0);
    if (weight == 0.0 || mode == COMBATANT_BLEND_NORMAL) return source;
    return mix(source, clamp(combatantBlendRgb(backdrop, source, mode), 0.0, 1.0), weight);
}

// Existing optical responses operate on already resolved material colors, not raw framebuffer pixels.
vec3 combatantOpticalResponse(vec3 backdrop,
                              vec3 source,
                              vec3 accent,
                              int mode,
                              vec3 tone0,
                              vec3 tone1,
                              float pivot,
                              float softness) {
    backdrop = clamp(backdrop, 0.0, 1.0);
    source = clamp(source, 0.0, 1.0);
    accent = clamp(accent, 0.0, 1.0);

    if (mode == 6) { // NEGATIVE
        // Invert the optical source itself. Do not mix source with its complement: that collapses
        // toward neutral gray. Blur/refraction remain visible because they are already encoded in
        // source before the inversion is applied.
        return vec3(1.0) - source;
    }
    if (mode == 7) { // MONOCHROME
        vec3 opticalBackdrop = mix(backdrop, source, 0.12);
        float l = combatantBlendLuma(opticalBackdrop);
        return vec3(l);
    }
    if (mode == 8) { // MONO_NEGATIVE
        vec3 opticalBackdrop = mix(backdrop, source, 0.12);
        float l = 1.0 - combatantBlendLuma(opticalBackdrop);
        return vec3(l);
    }
    if (mode == 9) { // DUOTONE
        vec3 opticalBackdrop = mix(backdrop, source, 0.12);
        float l = combatantBlendLuma(opticalBackdrop);
        float width = max(softness, 0.001);
        float t = smoothstep(pivot - width, pivot + width, l);
        vec3 lowTone = mix(tone0, tone0 * (0.84 + accent * 0.16), 0.20);
        vec3 highTone = mix(tone1, tone1 * (0.90 + accent * 0.10), 0.18);
        return mix(lowTone, highTone, t);
    }
    if (mode == 10) { // SOLARIZE
        float width = max(softness, 0.001);
        vec3 opticalBackdrop = mix(backdrop, source, 0.10);
        vec3 gate = smoothstep(vec3(pivot - width), vec3(pivot + width), opticalBackdrop);
        vec3 solarized = mix(opticalBackdrop, vec3(1.0) - opticalBackdrop, gate);
        return mix(solarized, solarized + (accent - 0.5) * 0.10, 0.28);
    }

    return source; // Unrecognized optical response
}

vec3 combatantResolveBackdropBlend(vec3 backdrop,
                                   vec3 source,
                                   vec3 accent,
                                   vec4 params,
                                   vec4 tone0,
                                   vec4 tone1) {
    float strength = clamp(params.y, 0.0, 1.0);
    int mode = int(floor(params.x + 0.5));
    // The glass material already resolves the optical scene and optional underlay into RGB.
    // Its backdrop is treated as opaque; general compositors must supply actual alpha instead.
    if (mode < 6 || mode > 10) return combatantBlendSource(backdrop, source, 1.0, mode, strength);
    vec3 blended = combatantOpticalResponse(
            backdrop,
            source,
            accent,
            mode,
            clamp(tone0.rgb, 0.0, 1.0),
            clamp(tone1.rgb, 0.0, 1.0),
            clamp(params.z, 0.0, 1.0),
            clamp(params.w, 0.001, 0.5)
    );
    return mix(source, clamp(blended, 0.0, 1.0), strength);
}

#endif

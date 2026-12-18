/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
#ifndef COMBATANT_UI_SURFACE_EFFECT_GLSL
#define COMBATANT_UI_SURFACE_EFFECT_GLSL

// The response owns a different range and binding from the analytic clip table.
#ifdef COMBATANT_SURFACE_EFFECT_SSBO
#define COMBATANT_COVERAGE_READ_STORAGE 1
#define COMBATANT_COVERAGE_TABLE_BINDING 8
#endif
#include <combatant:shaders/ui/includes/ui_coverage_table.glsl>

#ifdef COMBATANT_CLIP_NATIVE_COORDS
#ifndef COMBATANT_SURFACE_EFFECT_SSBO
layout(binding = 8) uniform sampler2D uEffectTable;
#endif
layout(std140, binding = 9) uniform UIEffectState {
    ivec4 uEffectRange; // first texel, response count, reserved, reserved
    vec4 uEffectScreen; // framebuffer size, logical viewport size
};
#else
uniform sampler2D uEffectTable;
layout(std140) uniform UIEffectState {
    ivec4 uEffectRange; // first texel, response count, reserved, reserved
    vec4 uEffectScreen; // framebuffer size, logical viewport size
};
#endif

#ifdef COMBATANT_SURFACE_EFFECT_SSBO
#define COMBATANT_RESPONSE_WORD(word, index) combatantCoverageWords[(word) + (index)]
#define COMBATANT_RESPONSE_COVERAGE(word, terms, pos) combatantCoverageProgram((word), (terms), (pos))
#else
#define COMBATANT_RESPONSE_WORD(word, index) combatantReadTableWord(uEffectTable, (word), (index))
#define COMBATANT_RESPONSE_COVERAGE(word, terms, pos) combatantCoverageProgram(uEffectTable, (word), (terms), (pos))
#endif

// Operation parameters are packed 0xRRGGBB in display space, without alpha.
vec3 combatantResponseRgb(uint rgb) {
    return vec3(float((rgb >> 16u) & 255u), float((rgb >> 8u) & 255u), float(rgb & 255u)) / 255.0;
}

// The ordinary UI graphics path uses the same top-left mapping as analytic clipping.
// The descriptor explicitly selects straight or premultiplied display-space color.
vec4 combatantApplySurfaceEffect(vec4 source) {
#ifdef COMBATANT_CLIP_NATIVE_COORDS
    // Native logical coordinates already account for the Vulkan origin and layer extent.
    vec2 logicalPosition = combatantLogicalFragCoord();
#else
    vec2 scale = max(uEffectScreen.zw, vec2(1.0)) / max(uEffectScreen.xy, vec2(1.0));
#ifdef VULKAN
    // Ordinary Vulkan fragment coordinates already use the upper-left origin.
    vec2 logicalPosition = gl_FragCoord.xy * scale;
#else
    vec2 logicalPosition = vec2(gl_FragCoord.x * scale.x,
                              uEffectScreen.w - gl_FragCoord.y * scale.y);
#endif
#endif
    int word = uEffectRange.x;
    for (int i = 0; i < uEffectRange.y; ++i) {
        uint op = COMBATANT_RESPONSE_WORD(word, 0);
        int terms = int(COMBATANT_RESPONSE_WORD(word, 1));
        uint rgb = COMBATANT_RESPONSE_WORD(word, 2);
        float value = uintBitsToFloat(COMBATANT_RESPONSE_WORD(word, 3));
        // Duotone and Solarize have a second four-word parameter block, before the field.
        int headerWords = (op == 8u || op == 9u) ? 8 : 4;
        float coverage = COMBATANT_RESPONSE_COVERAGE(word + headerWords, terms, logicalPosition);
        if (op == 1u) {
            vec3 target = combatantResponseRgb(rgb);
#ifdef COMBATANT_SURFACE_EFFECT_PREMULTIPLIED
            // The target color is straight RGB; convert with the current source alpha.
            // No unpremultiply/division, including zero-alpha pixels and clipped edges.
            source.rgb = mix(source.rgb, target * source.a, coverage * value);
#else
            source.rgb = mix(source.rgb, target, coverage * value);
#endif
        } else if (op == 2u || op == 6u) {
            // A mask consumes the final coverage fold, so inversion is after all boolean terms.
            float opacity = op == 6u ? (value > 0.5 ? 1.0 - coverage : coverage)
                                     : mix(1.0, value, coverage);
#ifdef COMBATANT_SURFACE_EFFECT_PREMULTIPLIED
            source *= opacity;
#else
            source.a *= opacity;
#endif
        } else if (op >= 3u && op <= 5u) {
            float factor = 1.0 + (value - 1.0) * coverage;
            if (factor != 1.0) {
#ifdef COMBATANT_SURFACE_EFFECT_PREMULTIPLIED
                float limit = source.a;
#else
                float limit = 1.0;
#endif
                // Premultiplication commutes with these RGB transforms when the pivot and clamp scale with alpha.
                float pivot = op == 3u ? dot(source.rgb, vec3(0.2126, 0.7152, 0.0722))
                            : op == 5u ? 0.5 * limit : 0.0;
                source.rgb = clamp(vec3(pivot) + (source.rgb - vec3(pivot)) * factor, vec3(0.0), vec3(limit));
            }
        } else if (op >= 7u && op <= 9u) {
            float strength = coverage * value;
#ifdef COMBATANT_SURFACE_EFFECT_PREMULTIPLIED
            float limit = source.a;
#else
            float limit = 1.0;
#endif
            // Work in the admitted display-RGB representation. A transparent premultiplied
            // fragment cannot emit RGB; never divide by zero. No destination texture is read.
            if (strength > 0.0 && limit > 0.0) {
                vec3 inverted = vec3(limit) - source.rgb;
                if (op == 7u) {
                    source.rgb = mix(source.rgb, inverted, strength);
                } else if (op == 8u) {
                    float gray = clamp(dot(source.rgb / limit, vec3(0.2126, 0.7152, 0.0722)), 0.0, 1.0);
                    vec3 shadow = combatantResponseRgb(rgb);
                    vec3 highlight = combatantResponseRgb(COMBATANT_RESPONSE_WORD(word, 4));
                    source.rgb = mix(source.rgb, mix(shadow, highlight, gray) * limit, strength);
                } else {
                    float threshold = uintBitsToFloat(rgb);
                    float softness = uintBitsToFloat(COMBATANT_RESPONSE_WORD(word, 4));
                    float low = threshold - softness;
                    float high = threshold + softness;
                    vec3 normalized = source.rgb / limit;
                    vec3 gate = high <= low ? step(vec3(threshold), normalized)
                            : smoothstep(vec3(low), vec3(high), normalized);
                    source.rgb = mix(source.rgb, inverted, gate * strength);
                }
            }
        }
        word += headerWords + terms * COMBATANT_FIELD_RECORD_WORDS;
    }
    return source;
}
#undef COMBATANT_RESPONSE_WORD
#undef COMBATANT_RESPONSE_COVERAGE
#ifdef COMBATANT_SURFACE_EFFECT_SSBO
#undef COMBATANT_COVERAGE_READ_STORAGE
#undef COMBATANT_COVERAGE_TABLE_BINDING
#endif
#endif

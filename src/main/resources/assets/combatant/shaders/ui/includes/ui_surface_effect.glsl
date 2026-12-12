/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
#ifndef COMBATANT_UI_SURFACE_EFFECT_GLSL
#define COMBATANT_UI_SURFACE_EFFECT_GLSL

#include <combatant:shaders/ui/includes/ui_coverage_table.glsl>

uniform sampler2D uEffectTable;
layout(std140) uniform UIEffectState {
    ivec4 uEffectRange; // first texel, response count, reserved, reserved
    vec4 uEffectScreen; // framebuffer size, logical viewport size
};

// The ordinary UI graphics path uses the same top-left mapping as analytic clipping.
// This permutation is admitted only for straight-alpha display-space UI color output.
vec4 combatantApplySurfaceEffect(vec4 source) {
    vec2 scale = max(uEffectScreen.zw, vec2(1.0)) / max(uEffectScreen.xy, vec2(1.0));
    vec2 logicalPosition = vec2(gl_FragCoord.x * scale.x,
                              uEffectScreen.w - gl_FragCoord.y * scale.y);
    int word = uEffectRange.x;
    for (int i = 0; i < uEffectRange.y; ++i) {
        uint op = combatantReadTableWord(uEffectTable, word, 0);
        int terms = int(combatantReadTableWord(uEffectTable, word, 1));
        uint rgb = combatantReadTableWord(uEffectTable, word, 2);
        float value = uintBitsToFloat(combatantReadTableWord(uEffectTable, word, 3));
        float coverage = combatantCoverageProgram(uEffectTable, word + 4, terms, logicalPosition);
        if (op == 1u) {
            vec3 target = vec3(float((rgb >> 16u) & 255u), float((rgb >> 8u) & 255u), float(rgb & 255u)) / 255.0;
            source.rgb = mix(source.rgb, target, coverage * value);
        } else if (op == 2u) {
            source.a *= mix(1.0, value, coverage);
        }
        word += 4 + terms * COMBATANT_FIELD_RECORD_WORDS;
    }
    return source;
}
#endif

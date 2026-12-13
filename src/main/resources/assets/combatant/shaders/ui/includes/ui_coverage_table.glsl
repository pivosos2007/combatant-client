/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
#ifndef COMBATANT_UI_COVERAGE_TABLE_GLSL
#define COMBATANT_UI_COVERAGE_TABLE_GLSL

#include <combatant:shaders/common/rhi_read_table.glsl>
#include <combatant:shaders/ui/includes/ui_coverage_field.glsl>

const int COMBATANT_FIELD_RECORD_WORDS = 16;

// Storage consumes a range relative to the bound word buffer; sampled consumes a texel range.
// Field storage has its own explicit binding, independent of a simultaneous clip table. Both
// use the same RHI ReadOnlyTableArena; this is a separate range, not a separate allocator.
// A sampled caller supplies a sampler and texel range; no sampled binding is declared here.
#ifdef COMBATANT_COVERAGE_READ_STORAGE
layout(std430, binding = COMBATANT_COVERAGE_TABLE_BINDING) readonly buffer CombatantCoverageFieldTable {
    uint combatantCoverageWords[];
};
#define COMBATANT_FIELD_DATA_PARAM
#define COMBATANT_FIELD_DATA_ARG
#define COMBATANT_FIELD_BITS(i) combatantCoverageWords[firstWord + (i)]
#else
#define COMBATANT_FIELD_DATA_PARAM sampler2D fieldData,
#define COMBATANT_FIELD_DATA_ARG fieldData,
#define COMBATANT_FIELD_BITS(i) combatantReadTableWord(fieldData, firstWord, (i))
#endif

vec4 combatantFieldVector(COMBATANT_FIELD_DATA_PARAM int firstWord, int word) {
    return uintBitsToFloat(uvec4(COMBATANT_FIELD_BITS(word), COMBATANT_FIELD_BITS(word + 1),
                                  COMBATANT_FIELD_BITS(word + 2), COMBATANT_FIELD_BITS(word + 3)));
}

float combatantCoverageProgram(COMBATANT_FIELD_DATA_PARAM int firstWord, int count, vec2 logicalPosition) {
    float result = 0.0;
    for (int i = 0; i < count; ++i) {
        int word = i * COMBATANT_FIELD_RECORD_WORDS;
        uint metric = COMBATANT_FIELD_BITS(word);
        uint op = COMBATANT_FIELD_BITS(word + 1);
        uint curve = COMBATANT_FIELD_BITS(word + 2);
        vec4 originRow0 = combatantFieldVector(COMBATANT_FIELD_DATA_ARG firstWord, word + 4);
        vec4 row1Ramp = combatantFieldVector(COMBATANT_FIELD_DATA_ARG firstWord, word + 8);
        vec2 endpoints = combatantFieldVector(COMBATANT_FIELD_DATA_ARG firstWord, word + 12).xy;
        float value = combatantFieldValue(metric, curve, logicalPosition, originRow0, row1Ramp, endpoints);
        result = combatantFieldCombine(op, result, value);
    }
    return result;
}

#undef COMBATANT_FIELD_DATA_PARAM
#undef COMBATANT_FIELD_DATA_ARG
#undef COMBATANT_FIELD_BITS
#endif

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#ifndef COMBATANT_UI_SHADER_MATERIAL_TABLE_GLSL
#define COMBATANT_UI_SHADER_MATERIAL_TABLE_GLSL
#include <combatant:shaders/common/rhi_read_table.glsl>
#ifdef COMBATANT_MATERIAL_COMBINED
#define COMBATANT_MATERIAL_TABLE_SLOT 6
#define COMBATANT_MATERIAL_RANGE_SLOT 7
#else
#define COMBATANT_MATERIAL_TABLE_SLOT 4
#define COMBATANT_MATERIAL_RANGE_SLOT 5
#endif
layout(std140, binding = COMBATANT_MATERIAL_RANGE_SLOT) uniform UIShaderMaterialRange {
    ivec4 uShaderMaterialRange; // first texel, word count, reserved, reserved
};
#ifdef COMBATANT_MATERIAL_STORAGE
layout(std430, binding = COMBATANT_MATERIAL_TABLE_SLOT) readonly buffer UIShaderMaterialWords {
    uint uiMaterialWords[];
};
int uiMaterialWordCount() {
    return uiMaterialWords.length() == uShaderMaterialRange.y ? uShaderMaterialRange.y : 0;
}
uint uiMaterialWord(int index) { return uiMaterialWords[index]; }
#else
layout(binding = COMBATANT_MATERIAL_TABLE_SLOT) uniform sampler2D uShaderMaterialTable;
int uiMaterialWordCount() { return uShaderMaterialRange.y; }
uint uiMaterialWord(int index) {
    return combatantReadTableWord(uShaderMaterialTable, uShaderMaterialRange.x, index);
}
#endif
bool uiMaterialTableValid() {
    return uiMaterialWordCount() == 2 + COMBATANT_MATERIAL_PARAMETER_COUNT
            && uiMaterialWord(0) == 1u && uiMaterialWord(1) == uint(COMBATANT_MATERIAL_PARAMETER_COUNT);
}
float uiMaterialFloat(int index) { return uintBitsToFloat(uiMaterialWord(2 + index)); }
int uiMaterialInt(int index) { return int(uiMaterialWord(2 + index)); }
vec2 uiMaterialVec2(int index) {
    return vec2(uiMaterialFloat(index), uiMaterialFloat(index + 1));
}
vec3 uiMaterialVec3(int index) {
    return vec3(uiMaterialFloat(index), uiMaterialFloat(index + 1), uiMaterialFloat(index + 2));
}
vec4 uiMaterialVec4(int index) {
    return vec4(uiMaterialFloat(index), uiMaterialFloat(index + 1),
            uiMaterialFloat(index + 2), uiMaterialFloat(index + 3));
}
vec4 uiMaterialColor(int index) {
    uint c = uiMaterialWord(2 + index);
    return vec4(uvec4((c >> 16u) & 255u, (c >> 8u) & 255u, c & 255u, c >> 24u)) / 255.0;
}
bool uiMaterialBool(int index) { return uiMaterialWord(2 + index) != 0u; }
#endif

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#ifndef COMBATANT_UI_CLIP_TABLE_GLSL
#define COMBATANT_UI_CLIP_TABLE_GLSL

#include <combatant:shaders/common/rhi_read_table.glsl>

const int COMBATANT_CLIP_RECORD_WORDS = 21;

#ifdef COMBATANT_READ_TABLE_SSBO
int combatantClipCount() {
    return combatantReadTableWords.length() / COMBATANT_CLIP_RECORD_WORDS;
}
uint combatantClipBits(int index) {
    return combatantReadTableWord(index);
}
#else
// Native variants supply explicit slots; RenderPearl resolves the ordinary named bindings.
#ifdef COMBATANT_CLIP_READ_TABLE
layout(binding = COMBATANT_READ_TABLE_BINDING) uniform sampler2D uClipTable;
layout(std140, binding = COMBATANT_CLIP_RANGE_BINDING) uniform UIClipTableRange {
    ivec4 uClipTableRange; // first texel, physical record count, reserved, reserved
};
#else
uniform sampler2D uClipTable;
layout(std140) uniform UIClipTableRange {
    ivec4 uClipTableRange;
};
#endif
int combatantClipCount() {
    return uClipTableRange.y;
}
uint combatantClipBits(int index) {
    return combatantReadTableWord(uClipTable, uClipTableRange.x, index);
}
#endif

float combatantClipWord(int index) {
    return uintBitsToFloat(combatantClipBits(index));
}

int combatantClipExtendedVertexCount(int record) {
    return int(combatantClipBits(record * COMBATANT_CLIP_RECORD_WORDS + 5));
}

vec2 combatantClipExtendedPoint(int record, int vertex) {
    int word = (record + 1) * COMBATANT_CLIP_RECORD_WORDS + vertex * 2;
    return vec2(combatantClipWord(word), combatantClipWord(word + 1));
}

vec4 combatantClipVector(int record, int word) {
    int offset = record * COMBATANT_CLIP_RECORD_WORDS + word;
    return vec4(combatantClipWord(offset), combatantClipWord(offset + 1),
                combatantClipWord(offset + 2), combatantClipWord(offset + 3));
}

#define COMBATANT_CLIP_KIND(i) combatantClipWord((i) * COMBATANT_CLIP_RECORD_WORDS)
#define COMBATANT_CLIP_BOUNDS(i) combatantClipVector((i), 1)
#define COMBATANT_CLIP_PARAMS0(i) combatantClipVector((i), 5)
#define COMBATANT_CLIP_PARAMS1(i) combatantClipVector((i), 9)
#define COMBATANT_CLIP_PARAMS2(i) combatantClipVector((i), 13)
#define COMBATANT_CLIP_PARAMS3(i) combatantClipVector((i), 17)

#endif

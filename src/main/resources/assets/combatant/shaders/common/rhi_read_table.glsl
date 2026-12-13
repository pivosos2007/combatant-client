/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#ifndef COMBATANT_RHI_READ_TABLE_GLSL
#define COMBATANT_RHI_READ_TABLE_GLSL

#ifdef COMBATANT_READ_TABLE_SSBO
// Native graphics stages opt into a runtime-sized, read-only storage range.
layout(std430, binding = COMBATANT_READ_TABLE_BINDING) readonly buffer CombatantReadTable {
    uint combatantReadTableWords[];
};

uint combatantReadTableWord(int index) {
    return combatantReadTableWords[index];
}
#endif

// The sampled decoder also remains available when a separate storage table is active.
// One little-endian uint32 per RGBA8_UNORM texel.
// Fetch exactly, without filtering or color-space conversion; word counts are supplied by the caller.
uint combatantReadTableWord(sampler2D data, int firstTexel, int index) {
    int address = firstTexel + index;
    int width = textureSize(data, 0).x;
    uvec4 bytes = uvec4(round(texelFetch(data, ivec2(address % width, address / width), 0) * 255.0));
    return bytes.x | (bytes.y << 8u) | (bytes.z << 16u) | (bytes.w << 24u);
}

#endif

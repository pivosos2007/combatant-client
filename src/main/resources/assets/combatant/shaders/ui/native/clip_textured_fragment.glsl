/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#define COMBATANT_CLIP_READ_TABLE 1
#define COMBATANT_CLIP_NATIVE_COORDS 1
#define COMBATANT_READ_TABLE_BINDING 2
#define COMBATANT_CLIP_RANGE_BINDING 3

#include <combatant:shaders/ui/native/clip_batch.glsl>
#include <combatant:shaders/ui/includes/ui_clip.glsl>

layout(binding = 1) uniform sampler2D u_Texture;
layout(location = 0) in vec2 v_TexCoord;
layout(location = 2) in vec4 v_Color;
layout(location = 0) out vec4 color;

void main() {
    vec4 value = texture(u_Texture, v_TexCoord) * v_Color;
    vec2 logicalScale = max(uScreen.zw, vec2(1.0)) / max(uScreen.xy, vec2(1.0));
    value.a *= combatantClipCoverage(combatantClipDistance(combatantLogicalFragCoord()), logicalScale);
    if (value.a <= 0.001) discard;
    color = value;
}

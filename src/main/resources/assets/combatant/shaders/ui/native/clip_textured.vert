#version 420 core
/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

layout(location = 0) in vec2 Position;
layout(location = 1) in vec2 UV0;
layout(location = 2) in vec4 Color;
layout(location = 0) out vec2 v_TexCoord;
layout(location = 2) out vec4 v_Color;

#include <combatant:shaders/ui/native/clip_batch.glsl>

void main() {
    vec2 clip = (Position - uLayer.xy) / max(uLayer.zw, vec2(1.0)) * 2.0 - 1.0;
#ifdef VULKAN
    gl_Position = vec4(clip, 0.0, 1.0);
#else
    gl_Position = vec4(clip.x, -clip.y, 0.0, 1.0);
#endif
    v_TexCoord = UV0;
    v_Color = Color;
}

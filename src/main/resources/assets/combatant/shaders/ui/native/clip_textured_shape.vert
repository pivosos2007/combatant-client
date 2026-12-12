#version 420 core
/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

layout (location = 0) in vec2 Position;
layout (location = 1) in vec2 UV0;
layout (location = 2) in vec4 Local;
layout (location = 3) in vec4 Color;
layout (location = 4) in vec4 Rect;
layout (location = 5) in vec4 Params;

#include <combatant:shaders/ui/native/clip_batch.glsl>

layout(location = 0) out vec2 v_TexCoord;
layout(location = 1) out vec4 v_Local;
layout(location = 2) out vec4 v_Color;
layout(location = 3) out vec4 v_Rect;
layout(location = 4) out vec4 v_Params;

void main() {
    vec2 clip = (Position - uLayer.xy) / max(uLayer.zw, vec2(1.0)) * 2.0 - 1.0;
#ifdef VULKAN
    gl_Position = vec4(clip, 0.0, 1.0);
#else
    gl_Position = vec4(clip.x, -clip.y, 0.0, 1.0);
#endif
    // Keep clip W at one: Local.xy and UV0 carry the existing inverse-W interpolation contract.
    float invW = abs(Local.z) > 0.000001 ? Local.z : 1.0;
    v_TexCoord = UV0 * invW;
    v_Local = Local;
    v_Color = Color;
    v_Rect = Rect;
    v_Params = Params;
}

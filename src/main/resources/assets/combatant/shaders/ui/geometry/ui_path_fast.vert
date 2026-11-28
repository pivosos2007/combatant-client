#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

layout (location = 0) in vec2 Position;
layout (location = 1) in vec4 Color;
layout (location = 2) in vec4 Params;

#include <combatant:shaders/ui/includes/ui_batch.glsl>

layout(location = 2) out vec4 v_Color;
layout(location = 4) out vec4 v_Path;

void main() {
    vec2 logicalSize = max(uLayer.zw, vec2(1.0));
    vec2 clip = (Position.xy - uLayer.xy) / logicalSize * 2.0 - 1.0;
    gl_Position = vec4(clip.x, -clip.y, 0.0, 1.0);
    v_Color = Color;
    v_Path = Params;
}

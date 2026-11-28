#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

layout (location = 0) in vec2 Position;
layout (location = 1) in vec4 Local;
layout (location = 2) in vec4 Color;
layout (location = 3) in vec4 Rect;
layout (location = 4) in vec4 Params;
layout (location = 5) in vec4 Params2;
layout (location = 6) in vec4 Params3;

#include <combatant:shaders/ui/includes/ui_batch.glsl>
#include <combatant:shaders/ui/includes/ui_warp.glsl>

layout(location = 1) out vec4 v_Local;
layout(location = 2) out vec4 v_Color;
layout(location = 3) out vec4 v_Rect;
layout(location = 4) out vec4 v_Params;
layout(location = 5) out vec4 v_Params2;
layout(location = 6) out vec4 v_Params3;

void main() {
    // Position.xy is already CPU-mapped by RenderWarp; Local carries source * invW and invW.
    // Supplying the matching homogeneous W preserves source-space SDF coordinates.
    gl_Position = uiProjectiveClipPosition(Position.xy, uLayer, Local);
    v_Local = uiProjectiveSourceLocal(Local);
    v_Color = Color;
    v_Rect = Rect;
    v_Params = Params;
    v_Params2 = Params2;
    v_Params3 = Params3;
}

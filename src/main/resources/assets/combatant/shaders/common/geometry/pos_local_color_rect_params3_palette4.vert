#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

layout(location = 0) in vec2 Position;
layout(location = 1) in vec4 Local;
layout(location = 2) in vec4 Color;
layout(location = 3) in vec4 Rect;
layout(location = 4) in vec4 Params;
layout(location = 5) in vec4 Params2;
layout(location = 6) in vec4 Params3;
layout(location = 7) in uvec4 Palette0;
layout(location = 8) in uvec4 Palette1;
layout(location = 9) in uvec4 Palette2;
layout(location = 10) in uvec4 Palette3;

layout(std140) uniform MeshData {
    mat4 u_Proj;
    mat4 u_ModelView;
};

layout(location = 1) out vec4 v_Local;
layout(location = 2) out vec4 v_Color;
layout(location = 3) out vec4 v_Rect;
layout(location = 4) out vec4 v_Params;
layout(location = 5) out vec4 v_Params2;
layout(location = 6) out vec4 v_Params3;
layout(location = 7) flat out uvec4 v_Palette0;
layout(location = 8) flat out uvec4 v_Palette1;
layout(location = 9) flat out uvec4 v_Palette2;
layout(location = 10) flat out uvec4 v_Palette3;

void main() {
    gl_Position = u_Proj * u_ModelView * vec4(Position, 0.0, 1.0);
    v_Local = Local;
    v_Color = Color;
    v_Rect = Rect;
    v_Params = Params;
    v_Params2 = Params2;
    v_Params3 = Params3;
    v_Palette0 = Palette0;
    v_Palette1 = Palette1;
    v_Palette2 = Palette2;
    v_Palette3 = Palette3;
}

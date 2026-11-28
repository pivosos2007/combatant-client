#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#include <minecraft:fog.glsl>
layout(location = 0) in vec3 Position;
layout(location = 1) in vec2 UV0;
layout(location = 2) in vec4 Color;
layout(location = 3) in vec3 Normal;
layout(location = 4) in vec2 LightCoord;
layout(std140) uniform MeshData {
    mat4 u_Proj;
    mat4 u_ModelView;
};
layout(location = 0) out vec2 v_UV;
layout(location = 1) out vec2 v_LightCoord;
layout(location = 2) out vec4 v_Color;
layout(location = 4) out vec3 v_Normal;
layout(location = 6) out vec2 v_FogDistances;
void main() {
    vec4 view = u_ModelView * vec4(Position, 1.0);
    gl_Position = u_Proj * view;
    v_UV = UV0;
    v_Color = Color;
    v_LightCoord = LightCoord;
    v_Normal = mat3(u_ModelView) * Normal;
    v_FogDistances = vec2(fog_spherical_distance(view.xyz), fog_cylindrical_distance(view.xyz));
}

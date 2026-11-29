#version 330 core
#extension GL_ARB_separate_shader_objects : require
/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
#include <combatant:shaders/ui/logo/logo_frame.glsl>
layout(location=0) in vec3 Position;
layout(location=1) in vec4 NormalMaterial;
layout(location=0) out vec3 v_Position;
layout(location=1) out vec3 v_Normal;
layout(location=2) flat out int v_Material;
layout(location=3) out vec3 v_Local;
void main() {
    float cx=cos(u_View.z), sx=sin(u_View.z), cy=cos(u_View.w), sy=sin(u_View.w);
    mat3 rx=mat3(1,0,0,0,cx,sx,0,-sx,cx);
    mat3 ry=mat3(cy,0,-sy,0,1,0,sy,0,cy);
    mat3 rot=ry*rx;
    v_Local=Position;
    float depthScale=max(1.0,u_Effects.w);
    v_Position=rot*(Position*vec3(1.0,1.0,depthScale));
    v_Normal=rot*(depthScale>1.0?normalize(NormalMaterial.xyz/vec3(1.0,1.0,depthScale)):NormalMaterial.xyz);
    v_Material=int(NormalMaterial.w+0.5);
    float clipW=1.0-v_Position.z*0.7;
    float depth=0.5+v_Position.z*0.6;
    if (depthScale>1.0) {
        gl_Position=vec4(v_Position.xy*u_View.xy,depth*clipW,clipW);
    } else {
        gl_Position=vec4(v_Position.xy*u_View.xy*(1.0/clipW),depth,1.0);
    }
}

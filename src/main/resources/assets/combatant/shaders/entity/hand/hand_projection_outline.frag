#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

layout(location = 0) in vec2 v_TexCoord;
layout(location = 0) out vec4 fragColor;

uniform sampler2D u_Src;
uniform sampler2D u_Mask;
uniform sampler2D u_Blur;
layout(std140) uniform HandProjection {
    vec4 u_Color;
    vec4 u_PaletteEnd;
    vec4 u_PaletteOptions;
    vec4 u_Frame; // time in seconds, step in seconds, framebuffer inverse width, inverse height
    vec4 u_Options;
    vec4 u_Extra;
    vec4 u_Left;
    vec4 u_Right;
};
#include <combatant:shaders/entity/hand/includes/hand_palette.glsl>
#include <combatant:shared/scene_color.glsl>
#include <combatant:shaders/entity/hand/includes/hand_projection_bounds.glsl>
float handMask(vec2 uv) { return texture(u_Mask,clamp(uv,0.0,1.0)).a; }
vec3 palette(vec2 uv) { return handPaletteColor(u_PaletteOptions.x>0.5?handLocalUv(uv):uv,u_Frame.x,u_Color,u_PaletteEnd,u_PaletteOptions).rgb; }
void main() {
    vec2 uv=v_TexCoord, px=u_Frame.zw;
    vec4 base=texture(u_Src,uv);
    float center=handMask(uv);
    float glow= (1.0-exp(-texture(u_Blur,uv).a*u_Options.x*1.35))*(1.0-smoothstep(0.0,1.0,center));
    float lo=step(0.05,center), hi=lo;
    for(int i=0;i<4;i++) {
        vec2 d=i<2?vec2(i==0?px.x:-px.x,0):vec2(0,i==2?px.y:-px.y);
        float a=step(0.05,handMask(uv+d)); lo=min(lo,a); hi=max(hi,a);
    }
    float outline=(hi-lo)*u_Options.y;
    float coverage=outline+glow*(1.0-outline);
    vec3 color=combatantMaterialColor(palette(uv));
    vec3 result=u_Options.z>0.5?base.rgb+color*coverage:mix(base.rgb,color,coverage);
    fragColor=vec4(combatantMaterialOutput(result),base.a);
}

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
uniform sampler2D u_History;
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
float handMask(vec2 uv) { return texture(u_Mask,clamp(uv,0.0,1.0)).a; }
vec3 palette(vec2 uv) { return handPaletteColor(uv,u_Frame.x,u_Color,u_PaletteEnd,u_PaletteOptions).rgb; }
void main() {
    vec2 uv=v_TexCoord, px=u_Frame.zw;
    vec4 scene=texture(u_Src,uv);
    if(texture(u_History,uv).a<0.001){fragColor=scene;return;}
    vec2 d=px*2.65;
    vec4 trail=texture(u_History,uv)*0.36;
    for(int i=0;i<4;i++) {
        float a=float(i)*1.5707963268; vec2 dir=vec2(cos(a),sin(a));
        trail+=texture(u_History,uv+dir*d)*0.11;
        trail+=texture(u_History,uv+vec2(dir.x-dir.y,dir.x+dir.y)*d)*0.05;
    }
    float cover=smoothstep(0.04,0.40,handMask(uv));
    float field=smoothstep(0.006,0.40,trail.a)*(1.0-cover*0.98);
    vec3 encoded=scene.rgb;
#ifdef COMBATANT_SCENE_LINEAR_COLOR
    encoded=combatantLinearToSrgb(max(encoded,vec3(0)));
#endif
    float dark=1.0-smoothstep(0.16,0.72,dot(encoded,vec3(0.299,0.587,0.114)));
    float brightness=0.42+(1.0-exp(-u_Extra.x*0.8))*0.64;
    float energy=pow(trail.a,0.48)*field;
    float veil=clamp(energy*(0.20+brightness*0.22)*(1.0+dark*0.38),0.0,0.66)+cover*smoothstep(0.05,0.32,trail.a)*0.10;
    vec3 base=scene.rgb;
    float blur=field*smoothstep(0.10,0.52,trail.a);
    if(blur>0.01){
        vec2 q=px*(4.0+blur*4.5);vec3 softened=base*0.28;
        for(int i=0;i<4;i++){float a=float(i)*1.5707963268;vec2 dir=vec2(cos(a),sin(a));softened+=texture(u_Src,uv+dir*q).rgb*0.12;softened+=texture(u_Src,uv+vec2(dir.x-dir.y,dir.x+dir.y)*q).rgb*0.06;}
        base=mix(base,softened,blur);
    }
    base*=1.0-veil*dark*0.18;
    vec3 fill=combatantMaterialColor(min(trail.rgb*(0.78+brightness*0.42)+0.025,vec3(1)));
    vec3 result=mix(base,fill,veil);
    float pulse=0.94+sin((uv.y+uv.x*0.35)*16.0+u_Frame.x*3.6)*0.035;
    result+=combatantMaterialColor(trail.rgb)*energy*pulse*(0.78+brightness*0.54);
    result+=combatantMaterialColor(min(trail.rgb*1.22+0.04,vec3(1)))*pow(trail.a*field,2.15)*(0.10+brightness*0.10);
    fragColor=vec4(combatantMaterialOutput(result),scene.a);
}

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
uniform sampler2D u_Scene;
uniform sampler2D u_Mask;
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
float hash1(float p) { return fract(sin(p*127.1)*43758.5453123); }
float hash2(vec2 p) { return fract(sin(dot(p,vec2(127.1,311.7)))*43758.5453123); }
float ringMask(vec2 uv,vec2 d) {
    float m=0.0;
    for(int i=0;i<8;i++) { float a=float(i)*0.7853981634; m=max(m,handMask(uv+vec2(cos(a),sin(a))*d)); }
    return m;
}
void main() {
    vec2 uv=v_TexCoord, px=u_Frame.zw;
    float time=u_Frame.x, density=u_Options.z, glitch=u_Extra.x, flicker=u_Extra.y, glow=1.0;
    vec4 src=texture(u_Src,uv), before=texture(u_Scene,uv);
    vec3 background=mix(src.rgb,before.rgb,handMask(uv));
    float y=uv.y/px.y;
    float band=floor(y/26.0), epoch=floor(time*7.0);
    float bandActive=step(1.0-glitch*0.34,hash1(band+epoch*13.0));
    float shift=(hash1(band*3.7+epoch)-0.5)*glitch*26.0*px.x*bandActive;
    vec2 handUv=clamp(uv+vec2(shift,0),0.0,1.0);
    float mask=handMask(handUv);
    float rim=ringMask(handUv,px*(1.6+glow*2.2));
    float outer=ringMask(handUv,px*(3.4+glow*6.5));
    if(max(max(mask,rim),outer)<0.004) { fragColor=vec4(background,src.a);return; }
    float split=(0.9+glitch*3.6+bandActive*glitch*5.0)*px.x;
    vec3 item=vec3(texture(u_Src,handUv+vec2(split,0)).r,texture(u_Src,handUv).g,texture(u_Src,handUv-vec2(split,0)).b);
#ifdef COMBATANT_SCENE_LINEAR_COLOR
    item=combatantLinearToSrgb(max(item,vec3(0.0)));
#endif
    float shade=pow(clamp(dot(item,vec3(0.299,0.587,0.114)),0.0,1.0),0.78);
    float scan=0.5+0.5*sin((y-time*u_Options.w*60.0)*density*0.5);
    scan=mix(1.0,0.34+0.66*scan,0.72*clamp(density,0.0,1.0));
    float sweep=smoothstep(0.0,1.0,fract(uv.y*0.9-time*0.28));
    float bar=1.0+0.30*exp(-pow((sweep-0.5)*7.0,2.0));
    float flick=1.0-flicker*0.35*hash1(floor(time*24.0));
    float grain=1.0-0.10*hash2(uv/px+floor(time*24.0));
    vec3 tint=palette(handUv);
    vec3 body=tint*(0.22+shade*1.15)*scan*bar*flick*grain;
    vec3 solid=combatantMaterialColor(mix(item,body,u_Options.x));
    vec3 ghost=before.rgb+solid*0.85;
    vec3 result=mix(background,mix(solid,ghost,u_Options.y),mask);
    result+=combatantMaterialColor(mix(tint,vec3(1),0.45))*smoothstep(0.05,0.65,max(rim-mask,0.0))*1.4*flick;
    result+=combatantMaterialColor(tint)*smoothstep(0.02,0.55,max(outer-rim,0.0))*0.55*flick;
    fragColor=vec4(combatantMaterialOutput(result),src.a);
}

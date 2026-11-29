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
#include <combatant:shaders/entity/hand/includes/hand_projection_bounds.glsl>
float handMask(vec2 uv) { return texture(u_Mask,clamp(uv,0.0,1.0)).a; }
vec3 palette(vec2 uv) { return handPaletteColor(u_PaletteOptions.x>0.5?handLocalUv(uv):uv,u_Frame.x,u_Color,u_PaletteEnd,u_PaletteOptions).rgb; }
float noiseHash(vec2 p) {return fract(sin(dot(p,vec2(127.1,311.7)))*43758.5453123);}
float noiseField(vec2 p) {
    vec2 i=floor(p), f=fract(p);f=f*f*(3.0-2.0*f);
    return mix(mix(noiseHash(i),noiseHash(i+vec2(1,0)),f.x),mix(noiseHash(i+vec2(0,1)),noiseHash(i+1.0),f.x),f.y);
}
float fbm(vec2 p,int count) {
    float sum=0.0,w=0.5;
    for(int i=0;i<3;i++){if(i>=count)break;sum+=w*noiseField(p);p=p*2.03+vec2(17.13,9.27);w*=0.5;}
    return sum;
}
float emissionMask(vec2 uv) {
    float allowed=uv.x<0.5?u_Left.a:u_Right.a;
    return handMask(uv)*mix(1.0,allowed,u_Extra.z);
}
vec4 historyAt(vec2 p){return texture(u_History,clamp(p,0.0,1.0));}
void main() {
    vec2 uv=v_TexCoord, px=u_Frame.zw;
    float dt=clamp(u_Frame.y,0.0005,0.05), t=u_Frame.x;
    float strength=u_Options.x,rise=u_Options.y,wobble=u_Options.z,len=u_Options.w,brightness=u_Extra.x;
    float lengthCurve=clamp(len/2.5,0.0,1.0), radius=mix(22.0,62.0,lengthCurve);
    float speed=0.05+smoothstep(0.0,2.0,rise)*0.80;
    float scale=clamp(dt*60.0,0.25,3.0);
    float curl=noiseField(uv*vec2(8,6)+vec2(t*0.20,t*0.11))-0.5;
    vec2 drift=vec2(sin(uv.y*18.0+t*2.35)*px.x*wobble*2.6+curl*px.x*(2.0+wobble*3.2),-px.y*speed)*scale;
    vec2 hu=uv+drift, soft=px*(2.1+wobble*0.65);
    vec4 history=historyAt(hu)*0.34;
    float center=emissionMask(uv);
    float current=1.70*center;
    for(int i=0;i<4;i++) {
        float a=float(i)*1.5707963268; vec2 dir=vec2(cos(a),sin(a));
        history+=historyAt(hu+dir*soft)*0.105;
        history+=historyAt(hu+vec2(dir.x-dir.y,dir.x+dir.y)*soft)*0.045;
        if(center>0.01) current+=0.70*emissionMask(uv+dir*radius*px*0.45)+0.30*emissionMask(uv+dir*radius*px);
    }
    current=center>0.01?smoothstep(0.020,0.68,current/5.70):0.0;
    if(max(current,history.a)<0.0015){fragColor=vec4(0);return;}
    float envelope=max(current,history.a*exp(-28.68*dt));
    vec2 flow=uv+vec2(sin(uv.y*28.0+t*(1.5+wobble*2.5))*wobble*0.22,-t*(0.08+rise*0.50));
    float n=0.72*fbm(flow*vec2(4.4,5.2+len*2.7),3)+0.28*fbm(flow*vec2(8.2,9.5)+vec2(3.7,-t*0.35),2);
    float shape=smoothstep(0.18,0.78,mix(n,1.0,smoothstep(0.15,0.55,envelope)*0.78));
    float source=clamp(current*mix(0.64,1.35,shape),0.0,1.0);
    source*= (1.0-exp(-strength*0.95))*(0.45+(1.0-exp(-brightness*0.85))*0.70)*1.22;
    source=clamp(source,0.0,0.92);
    vec3 base=palette(uv);
    if(u_Extra.y>0.5){vec4 item=uv.x<0.5?u_Left:u_Right; if(item.a>0.5) base=item.rgb; float peak=max(base.r,max(base.g,base.b));base*=0.65/max(peak,0.001);}
    else {float luma=dot(base,vec3(0.299,0.587,0.114));base*=min(1.0,0.45/max(luma,0.001));}
    float distance=1.0-clamp(envelope*1.5,0.0,1.0);
    vec3 fire=mix(min(base*1.4+0.06,vec3(1)),base*0.85,smoothstep(0.0,0.35,distance));
    fire=mix(fire,base*0.35,smoothstep(0.25,0.9,distance));
    fire*=0.92+0.08*sin(t*7.3+uv.x*20.0+uv.y*15.0);
    float fade=exp(dt*mix(-4.353,-3.078,lengthCurve));
    float blend=1.0-pow(1.0-clamp(source*0.56+0.10,0.08,0.66),60.0*dt);
    float alpha=max(mix(history.a*fade,source,blend),history.a*fade);
    vec3 color=mix(history.rgb,fire,blend*smoothstep(0.015,0.22,current));
    fragColor=alpha>0.001?vec4(color,clamp(alpha,0.0,0.95)):vec4(0);
}

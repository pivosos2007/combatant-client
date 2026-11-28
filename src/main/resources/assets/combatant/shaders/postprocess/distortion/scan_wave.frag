#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#include <combatant:shared/scene_color.glsl>
uniform sampler2D u_Texture;
uniform sampler2D u_Depth;
layout(std140) uniform ScanWaves {
    mat4 u_InvViewProj;
    vec4 u_Frame;
    vec4 u_GridOrigin;
    vec4 u_Waves[96];
};
layout(location=0) in vec2 v_TexCoord;
layout(location=0) out vec4 color;
float hashCell(vec2 p) {
    p = mod(p, 1024.0);
    vec3 q = fract(vec3(p.xyx) * vec3(0.1031, 0.11369, 0.13787));
    q += dot(q, q.yzx + 19.19);
    return fract((q.x+q.y)*q.z);
}
vec3 reconstruct(vec2 uv,float d) {
    vec4 p=u_InvViewProj*vec4(uv*2.0-1.0,d*u_Frame.z+u_Frame.w,1.0);
    return p.xyz/(abs(p.w)>1e-7?p.w:1e-7);
}
bool validDepth(float d) { return u_Frame.z<1.5?d>1e-6:d<1.0-1e-6; }
void main() {
    vec2 uv=v_TexCoord;
    vec4 base=texture(u_Texture,uv);
    float depth=texture(u_Depth,uv).r;
    bool valid=u_Frame.y>0.5 && validDepth(depth);
    vec3 pos=reconstruct(uv,valid?depth:0.5);
    vec3 dx=dFdx(pos), dy=dFdy(pos);
    vec3 normal=abs(cross(dx,dy));
    float aa=clamp(length(dx)+length(dy),0.008,0.30);
    vec3 grid=pos+u_GridOrigin.xyz;
    vec2 planar=normal.y>=max(normal.x,normal.z)?grid.xz:(normal.x>=normal.z?grid.zy:grid.xy);
    vec2 cell=floor(planar/0.18), cellUV=fract(planar/0.18);
    float square=1.0-smoothstep(0.36,0.50,max(abs(cellUV.x-0.5),abs(cellUV.y-0.5)));
    float noise=hashCell(cell);
    vec3 emission=vec3(0.0);
    vec2 offset=vec2(0.0);
    float desaturate=0.0;
    vec2 resolution=vec2(textureSize(u_Texture,0));
    float aspect=resolution.x/max(1.0,resolution.y);
    for(int i=0;i<int(u_Frame.x+0.5);++i) {
        vec4 sphere=u_Waves[i*6], c0=u_Waves[i*6+1], c1=u_Waves[i*6+2];
        vec4 band=u_Waves[i*6+3], screen=u_Waves[i*6+4], options=u_Waves[i*6+5];
        vec3 mainColor=combatantMaterialColor(c0.rgb)*c0.a;
        vec3 secondColor=combatantMaterialColor(c1.rgb)*c1.a;
        if(valid) {
            float d=length(pos-sphere.xyz);
            float x=1.0-(sphere.w-d)/max(band.x,0.001);
            float edge=(1.0-smoothstep(sphere.w-aa,sphere.w+aa,d))*smoothstep(0.0,0.14,x);
            if(x>0.0 && d<sphere.w+aa) {
                float q=clamp(x,0.0,1.0);
                float front=pow(q,3.4);
                float trail=smoothstep(0.05,0.48,q);
                float flicker=hashCell(cell+floor(band.y*vec2(18.0,11.0)));
                float infection=max(smoothstep(noise*0.14,0.88,q),trail*(0.42+0.28*flicker));
                float sparks=step(0.82,flicker)*square*front;
                vec3 tint=mix(secondColor*0.18,mainColor,infection);
                tint=mix(tint,mix(mainColor,vec3(c0.a),0.45),front);
                float lines=0.75+0.25*sin(gl_FragCoord.y*1.0);
                float intensity=(infection*(0.55+0.35*square)+front*1.0+trail*0.22+sparks*0.35)*edge;
                emission+=(tint*intensity+secondColor*lines*square*(front*0.32+sparks*0.28))*band.z;
            }
        }
        if(screen.z>0.0 && options.y>0.5) {
            vec2 radial=(uv-screen.xy)*vec2(aspect,1.0);
            float d=length(radial), t=clamp(band.y/(band.w>0.5?0.85:0.28),0.0,1.0);
            float radius=(0.5-0.5*cos(t*3.14159265))*(band.w>0.5?0.85:1.4);
            float w=mix(0.12,0.06,t), x=(d-radius)/w;
            float wave=sin(clamp(x,-1.0,1.0)*3.14159265)*(1.0-smoothstep(0.0,1.0,abs(x)));
            offset+=radial/max(d,0.0001)/vec2(aspect,1.0)*wave*sin(t*3.14159265)*screen.z*0.035;
        }
        if(screen.w>0.0) {
            vec2 p=uv*2.0-1.0;
            float angle=atan(p.y,p.x);
            float spike=pow(0.5+0.5*sin(angle*21.0+sin(angle*7.0)*2.0),5.0);
            float boundary=max(abs(p.x),abs(p.y));
            float shape=smoothstep(1.0-0.30*screen.w*spike-0.055*screen.w,1.0,boundary);
            emission+=mix(mainColor,vec3(c0.a),0.4)*shape*screen.w*0.75;
        }
        desaturate=max(desaturate,options.x*0.65);
    }
    offset*=min(1.0,48.0/max(length(offset*resolution),1.0));
    vec2 sampleUv=clamp(uv+offset,vec2(0),vec2(1));
    if(valid && length(offset)>1e-6) {
        float d=texture(u_Depth,sampleUv).r;
        float difference=validDepth(d)?abs(length(reconstruct(sampleUv,d))-length(pos)):1e6;
        float threshold=max(0.5,length(pos)*0.035);
        sampleUv=mix(uv,sampleUv,1.0-smoothstep(threshold,threshold*4.0,difference));
    }
    vec3 scene=texture(u_Texture,sampleUv).rgb;
    scene=mix(scene,vec3(dot(scene,vec3(0.2126,0.7152,0.0722))),desaturate);
    color=vec4(combatantMaterialOutput(scene+emission),base.a);
}

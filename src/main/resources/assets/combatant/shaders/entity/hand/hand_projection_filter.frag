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

uniform sampler2D u_Input;
layout(std140) uniform HandProjectionFilter {
    vec4 u_Filter; // operation (down/up/Gauss), offset or sigma, horizontal, support
};
void main() {
    vec2 uv=v_TexCoord;
    vec2 px=1.0/vec2(textureSize(u_Input,0));
    if(u_Filter.x<0.5) {
        vec2 d=px*u_Filter.y;
        vec3 sum=texture(u_Input,uv).rgb*4.0;
        for(int i=0;i<4;i++) sum+=texture(u_Input,uv+vec2((i&1)==0?-d.x:d.x,(i&2)==0?-d.y:d.y)).rgb;
        fragColor=vec4(sum/8.0,1.0);
    } else if(u_Filter.x<1.5) {
        vec2 d=px*u_Filter.y;
        vec3 sum=texture(u_Input,uv+vec2(d.x*2.0,0)).rgb+texture(u_Input,uv-vec2(d.x*2.0,0)).rgb
            +texture(u_Input,uv+vec2(0,d.y*2.0)).rgb+texture(u_Input,uv-vec2(0,d.y*2.0)).rgb;
        for(int i=0;i<4;i++) sum+=2.0*texture(u_Input,uv+vec2((i&1)==0?-d.x:d.x,(i&2)==0?-d.y:d.y)).rgb;
        fragColor=vec4(sum/12.0,1.0);
    } else if(u_Filter.x<2.5) {
        vec2 d=px*(u_Filter.z>0.5?vec2(1,0):vec2(0,1));
        float variance=max(u_Filter.y*u_Filter.y,0.0001);
        float sum=texture(u_Input,uv).a, weight=1.0;
        for(int i=1;i<=32;i++) {
            if(float(i)>u_Filter.w) break;
            float w=exp(-0.5*float(i*i)/variance);
            sum+=(texture(u_Input,uv+d*float(i)).a+texture(u_Input,uv-d*float(i)).a)*w;
            weight+=2.0*w;
        }
        fragColor=vec4(0,0,0,sum/weight);
    } else {
        fragColor=vec4(0,0,0,texture(u_Input,uv).a);
    }
}

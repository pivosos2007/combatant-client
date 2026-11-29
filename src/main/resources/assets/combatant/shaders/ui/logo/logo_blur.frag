#version 330 core
#extension GL_ARB_separate_shader_objects : require
/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
#include <combatant:shaders/include/shared/mask_blur.glsl>
layout(location=0) in vec2 v_TexCoord;
layout(location=0) out vec4 color;
uniform sampler2D u_Emission;
void main() {
#ifdef LOGO_REDUCE
    ivec2 size=textureSize(u_Emission,0);
    vec2 destination=round(1.0/max(fwidth(v_TexCoord),vec2(1e-8)));
    vec2 ratio=vec2(size)/destination;
    vec2 lo=floor(v_TexCoord*destination)*ratio;
    vec2 hi=min(lo+ratio,vec2(size));
    vec4 sum=vec4(0.0);
    for (int y=int(floor(lo.y));y<int(ceil(hi.y));++y) {
        float wy=max(0.0,min(hi.y,float(y+1))-max(lo.y,float(y)));
        for (int x=int(floor(lo.x));x<int(ceil(hi.x));++x) {
            float wx=max(0.0,min(hi.x,float(x+1))-max(lo.x,float(x)));
            sum+=texelFetch(u_Emission,clamp(ivec2(x,y),ivec2(0),size-1),0)*(wx*wy);
        }
    }
    color=sum/max((hi.x-lo.x)*(hi.y-lo.y),1e-6);
#else
    ivec2 size=textureSize(u_Emission,0);
    ivec2 p=clamp(ivec2(v_TexCoord*vec2(size)),ivec2(0),size-1);
#ifdef LOGO_BLUR_VERTICAL
    ivec2 axis=ivec2(0,1);
#else
    ivec2 axis=ivec2(1,0);
#endif
    color=maskBlurGaussian(u_Emission,p,size,axis,clamp(float(size.x)*.065,1.0,63.0),false);
#endif
}

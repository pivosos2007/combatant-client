#version 330 core
#extension GL_ARB_separate_shader_objects : require
/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
#include <combatant:shaders/ui/logo/logo_frame.glsl>
layout(location=0) in vec2 v_TexCoord;
layout(location=0) out vec4 color;
uniform sampler2D u_Surface;
uniform sampler2D u_Emission;
uniform sampler2D u_Halo;
vec3 encode(vec3 c) { return mix(c*12.92,1.055*pow(max(c,0.0),vec3(1.0/2.4))-.055,step(vec3(.0031308),c)); }
vec3 emission(vec2 uv) {
    vec3 e=texture(u_Emission,uv).rgb;
#ifdef LOGO_SDR_STORAGE
    e*=max(4.0,u_EmissionLight.a);
#endif
    return e;
}
vec3 toneSurface(vec4 base,vec3 core) {
    float a=clamp(base.a,0.0,1.0);
    vec3 surface=base.rgb/max(a,.0001);
#ifdef LOGO_SDR_STORAGE
    surface=surface/max(vec3(1.0)-surface,vec3(.02));
#endif
    surface+=core*u_Effects.x/max(a,.0001);
    return surface/(1.0+surface);
}

// Resolve coverage and tone-mapped premultiplied radiance over the physical output pixel.
vec4 resolveShowroom() {
    ivec2 size=textureSize(u_Surface,0);
    vec2 destination=round(1.0/max(fwidth(v_TexCoord),vec2(1e-8)));
    vec2 ratio=vec2(size)/destination;
    vec2 lo=floor(v_TexCoord*destination)*ratio;
    vec2 hi=min(lo+ratio,vec2(size));
    vec4 sum=vec4(0.0);
    for (int y=int(floor(lo.y));y<int(ceil(hi.y));++y) {
        float wy=max(0.0,min(hi.y,float(y+1))-max(lo.y,float(y)));
        for (int x=int(floor(lo.x));x<int(ceil(hi.x));++x) {
            float wx=max(0.0,min(hi.x,float(x+1))-max(lo.x,float(x)));
            ivec2 p=clamp(ivec2(x,y),ivec2(0),size-1);
            vec4 base=texelFetch(u_Surface,p,0);
            vec3 core=texelFetch(u_Emission,p,0).rgb;
#ifdef LOGO_SDR_STORAGE
            core*=max(4.0,u_EmissionLight.a);
#endif
            float a=clamp(base.a,0.0,1.0);
            sum+=vec4(toneSurface(base,core)*a,a)*(wx*wy);
        }
    }
    return sum/max((hi.x-lo.x)*(hi.y-lo.y),1e-6);
}

void main() {
    vec4 base=texture(u_Surface,v_TexCoord);
    float a=clamp(base.a,0.0,1.0);
    vec3 premul;
    bool showroom=u_Effects.w>1.0;
    if (showroom) {
        vec4 resolved=resolveShowroom();
        a=resolved.a;
        premul=resolved.rgb;
    } else {
        premul=toneSurface(base,emission(v_TexCoord))*a;
    }
    vec3 halo=texture(u_Halo,v_TexCoord).rgb;
#ifdef LOGO_SDR_STORAGE
    halo*=max(4.0,u_EmissionLight.a);
#endif
    halo*=u_Animation.w;
    float haloEnergy=max(max(halo.r,halo.g),halo.b);
    float haloAlpha=(1.0-exp(-haloEnergy))*(1.0-a);
    vec3 haloColor=halo/max(haloEnergy,.0001);
    float coverage=a+haloAlpha;
    // The blurred alpha is the mesh silhouette, including non-emissive surfaces.
    float shadow=showroom?texture(u_Halo,v_TexCoord+vec2(-.012,.028)).a*.48:0.0;
    coverage+=(1.0-coverage)*shadow;
    vec3 rgb=(premul+haloColor*haloAlpha)/max(coverage,.0001);
    color=vec4(encode(clamp(rgb,0.0,1.0)),coverage*u_Animation.x);
}

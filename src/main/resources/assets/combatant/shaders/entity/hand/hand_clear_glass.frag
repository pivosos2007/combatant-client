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
layout(std140) uniform HandClearGlass {
    vec4 u_Tint;
    vec4 u_Optics;
    vec4 u_Frame;
    vec4 u_PaletteEnd;
    vec4 u_PaletteOptions;
};
#include <combatant:shaders/entity/hand/includes/hand_palette.glsl>
#include <combatant:shared/scene_color.glsl>
#include <combatant:shaders/entity/hand/includes/hand_projection_bounds.glsl>
float permute289(float x) { return mod((34.0*x+1.0)*x,289.0); }
float simplexCorner(vec3 cell, vec3 offset) {
    float p=permute289(permute289(permute289(mod(cell.z,289.0))+mod(cell.y,289.0))+mod(cell.x,289.0));
    float j=mod(p,49.0);
    float x=floor(j/7.0)*(2.0/7.0)-13.0/14.0;
    float y=mod(j,7.0)*(2.0/7.0)-13.0/14.0;
    float z=1.0-abs(x)-abs(y);
    if(z<=0.0) { x-=2.0*floor(x)+1.0; y-=2.0*floor(y)+1.0; }
    vec3 g=vec3(x,y,z);
    float weight=max(0.6-dot(offset,offset),0.0);
    return weight*weight*weight*weight*dot(g,offset)*(1.79284291400159-0.85373472095314*dot(g,g));
}
float simplexGlass(vec3 p) {
    vec3 cell=floor(p+dot(p,vec3(1.0/3.0)));
    vec3 x=p-cell+dot(cell,vec3(1.0/6.0));
    vec3 ranks=step(x.yzx,x.xyz);
    vec3 lo=min(ranks,1.0-ranks.zxy), hi=max(ranks,1.0-ranks.zxy);
    return 42.0*(simplexCorner(cell,x)+simplexCorner(cell+lo,x-lo+1.0/6.0)
        +simplexCorner(cell+hi,x-hi+1.0/3.0)+simplexCorner(cell+1.0,x-0.5));
}
void main() {
    vec2 uv=v_TexCoord;
    vec4 base=texture(u_Src,uv);
    float mask=texture(u_Mask,uv).a;
    if(mask<=0.001) { fragColor=base; return; }
    float distortion=simplexGlass(vec3(uv*22.0,1.0))*u_Optics.z;
    vec3 scene=texture(u_Scene,clamp(uv+distortion,0.0,1.0)).rgb;
#ifdef COMBATANT_SCENE_LINEAR_COLOR
    // Saturation and luminance coefficients expect display-encoded RGB.
    scene=combatantLinearToSrgb(max(scene,vec3(0.0)));
#endif
    float luma=dot(scene,vec3(0.299,0.587,0.114));
    vec3 saturated=max(mix(vec3(luma),scene,u_Optics.x),vec3(0.0));
    vec3 lit=mix(saturated,vec3(1.0),clamp(luma,0.0,1.0)*u_Optics.y);
    vec3 tint=handPaletteColor(u_PaletteOptions.x>0.5?handLocalUv(uv):uv,u_Frame.x,u_Tint,u_PaletteEnd,u_PaletteOptions).rgb;
    vec3 glass=combatantMaterialColor(mix(lit,lit*tint,u_Optics.w));
    fragColor=vec4(combatantMaterialOutput(mix(base.rgb,glass,mask)),base.a);
}

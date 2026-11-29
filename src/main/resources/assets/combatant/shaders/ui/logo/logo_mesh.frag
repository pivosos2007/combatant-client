#version 330 core
#extension GL_ARB_separate_shader_objects : require
/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
#include <combatant:shaders/ui/logo/logo_frame.glsl>
layout(location=0) in vec3 v_Position;
layout(location=1) in vec3 v_Normal;
layout(location=2) flat in int v_Material;
layout(location=3) in vec3 v_Local;
layout(location=0) out vec4 surface;
layout(location=1) out vec4 emissive;
const float PI=3.14159265;
vec3 linearColor(vec3 c) { return mix(c/12.92,pow((c+.055)/1.055,vec3(2.4)),step(vec3(.04045),c)); }
vec3 fresnel(vec3 f0,float cosTheta) { return f0+(1.0-f0)*pow(1.0-clamp(cosTheta,0.0,1.0),5.0); }
float softbox(vec3 r,vec3 direction,float roughness,float power) {
    return pow(max(dot(r,normalize(direction)),0.0),mix(power,2.0,roughness*roughness));
}
float studioPanel(vec3 p,vec3 r,vec2 center,vec2 halfSize,float roughness) {
    if (r.z<=.015) return 0.0;
    vec2 hit=p.xy+r.xy*((.88-p.z)/r.z);
    vec2 d=abs(hit-center)-halfSize;
    float sd=length(max(d,0.0))+min(max(d.x,d.y),0.0);
    float penumbra=.035+roughness*roughness*.60;
    return (1.0-smoothstep(-penumbra,penumbra,sd))*smoothstep(.015,.15,r.z);
}
void main() {
    vec4 base=v_Material==0?u_CColor:v_Material==1?u_BColor:u_RedColor;
    vec4 optics=v_Material==0?u_COptics:v_Material==1?u_BOptics:u_RedOptics;
    vec3 albedo=linearColor(base.rgb);
    float rough=optics.x, metal=base.a;
    vec3 n=normalize(v_Normal), v=normalize(vec3(0,0,1.6)-v_Position);
    vec3 l=normalize(vec3(-.45+u_Animation.z*.45,.8,1.0));
    vec3 h=normalize(v+l), r=reflect(-v,n);
    float nv=max(dot(n,v),.001), nl=max(dot(n,l),0.0), nh=max(dot(n,h),.001);
    vec3 f0=mix(vec3(.04),albedo,metal);
    vec3 tangent=normalize(vec3(1,0,0)-n*n.x+vec3(0,.0001,.0001));
    vec3 bitangent=normalize(cross(n,tangent));
    float a=rough*rough;
    float ax=max(.012,a*(1.0+optics.y)), ay=max(.012,a*(1.0-optics.y*.8));
    float d=pow(dot(h,tangent)/ax,2.0)+pow(dot(h,bitangent)/ay,2.0)+nh*nh;
    float distribution=1.0/(PI*ax*ay*d*d+.00001);
    float k=pow(rough+1.0,2.0)/8.0;
    float geometry=(nv/(nv*(1.0-k)+k))*(nl/(nl*(1.0-k)+k));
    vec3 f=fresnel(f0,dot(h,v));
    vec3 direct=((1.0-f)*(1.0-metal)*albedo/PI+f*distribution*geometry/max(4.0*nv*nl,.001))*nl*1.6;
    // Analytic studio environment, with roughness-dependent angular lobes.
    float studio=.34+1.5*softbox(r,vec3(-.5,.65,1),rough,10.0)
                    +.8*softbox(r,vec3(.8,-.35,.8),rough,22.0)
                    +.55*softbox(r,vec3(.05,.95,.3),rough,30.0);
    if (u_Effects.w>1.0) {
        studio+=1.5*softbox(r,vec3(-.96,-.12,.45),rough,36.0)
                +.60*softbox(r,vec3(-.35,-.85,.55),rough,20.0);
    }
    vec3 studioColor=vec3(studio);
    if (u_Effects.w>1.0) {
        studioColor*=.48;
        studioColor+=vec3(2.3,2.5,2.8)*studioPanel(v_Position,r,vec2(-1.22,.25),vec2(.30,.76),rough);
        studioColor+=vec3(1.5,1.40,1.30)*studioPanel(v_Position,r,vec2(-.62,-.28),vec2(.11,.76),rough);
        studioColor+=vec3(.36,.43,.55)*studioPanel(v_Position,r,vec2(-1.75,-.40),vec2(.42,.25),rough);
    }
    vec3 environment=optics.z*(fresnel(f0,nv)*studioColor+albedo*(1.0-metal)*.38);
    float brushed=sin(v_Local.y*3200.0+sin(v_Local.x*71.0)*.8);
    float brushAA=1.0-smoothstep(.8,3.0,fwidth(v_Local.y*3200.0));
    float bevel=1.0-abs(normalize(v_Normal).z);
    float edgeLight=(v_Material==0?u_Bevel.x:v_Material==1?u_Bevel.y:u_Bevel.z)*bevel;
    vec3 clearcoat=vec3(optics.w*.22*softbox(r,l,rough,55.0));
    vec3 lit=(direct+environment+clearcoat)*(1.0+brushed*brushAA*.07*optics.y)+edgeLight*vec3(.12,.15,.18);
    float cx=cos(u_View.z), sx=sin(u_View.z), cy=cos(u_View.w), sy=sin(u_View.w);
    mat3 rx=mat3(1,0,0,0,cx,sx,0,-sx,cx);
    mat3 ry=mat3(cy,0,-sy,0,1,0,sy,0,cy);
    vec3 segment=ry*rx*vec3(.33,.166,.025*max(1.0,u_Effects.w));
    vec3 delta=segment-v_Position;
    float distanceToLight=length(delta);
    float spill=max(dot(n,normalize(delta+vec3(0,0,.025))),0.0)*pow(max(0.0,1.0-distanceToLight/u_Bevel.w),2.0);
    float contact=1.0-u_Effects.z*exp(-distanceToLight*35.0)*bevel;
    lit*=contact;
    vec3 lightColor=linearColor(u_EmissionLight.rgb);
    if (v_Material!=2) lit+=lightColor*spill*u_Animation.y*u_Effects.y*(u_EmissionLight.a/3.5);
    vec3 energy=v_Material==2?lightColor*u_Animation.y*u_EmissionLight.a:vec3(0.0);
    lit=max(lit,vec3(0));
#ifdef LOGO_SDR_STORAGE
    lit=lit/(1.0+lit);
    energy/=max(4.0,u_EmissionLight.a);
#endif
    surface=vec4(lit,1.0);
    emissive=vec4(energy,1.0);
}

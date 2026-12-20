#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#include <combatant:shared/scene_color.glsl>

layout(location = 0) in vec2 v_TexCoord;
layout(location = 2) in vec4 v_Color;
layout(location = 4) in vec4 v_Params;
layout(location = 5) in vec4 v_Params2;
layout(location = 6) in vec3 v_WorldPosition;
layout(location = 7) in vec3 v_WorldNormal;
layout(location = 0) out vec4 color;

float sat(float x) { return clamp(x, 0.0, 1.0); }

void main() {
    vec4 material = combatantMaterial(v_Color);
    vec3 base = max(material.rgb, combatantMaterialColor(vec3(0.03)));
    vec3 hot = mix(base, combatantMaterialColor(vec3(0.97, 0.99, 1.0)), 0.74);
    vec3 normal = normalize(v_WorldNormal);
    vec3 viewDir = normalize(-v_WorldPosition);
    float facing = sat(abs(dot(normal, viewDir)));
    float silhouette = mix(0.52, 1.0, smoothstep(0.10, 0.85, 1.0 - facing));
    float hit = sat(v_Params.z);
    float intensity = clamp(v_Params.w, 0.0, 2.0);

    // Screen-space distance from the actual edge centerline; smooth falloff before the ribbon boundary.
    vec2 uvWidth = max(fwidth(v_TexCoord), vec2(1.0e-5));
    float centerPx = abs(v_TexCoord.y - 0.5) / uvWidth.y;
    float core = 1.0 - smoothstep(0.55, 2.1, centerPx);
    float halo = exp(-centerPx * 0.26);
    float ribbonEdge = smoothstep(0.0, 0.24, min(v_TexCoord.y, 1.0 - v_TexCoord.y));
    float energy = intensity * silhouette;
    float alpha = sat(material.a * energy * (core * 1.15 + halo * ribbonEdge * 0.62));
    if (alpha <= 0.003) discard;

    vec3 rgb = mix(base, hot, sat(core * 0.55 + halo * ribbonEdge * 0.30));
    vec3 hitTint = combatantMaterialColor(vec3(1.0, 0.075, 0.055));
    rgb = mix(rgb, hitTint * (0.60 + 0.40 * rgb), hit * 0.52);
    color = vec4(combatantMaterialOutput(rgb), alpha);
}

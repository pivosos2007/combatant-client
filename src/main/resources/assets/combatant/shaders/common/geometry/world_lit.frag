#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#include <minecraft:fog.glsl>
#include <combatant:shared/scene_color.glsl>
#ifdef COMBATANT_LIT_TEXTURED
uniform sampler2D u_Texture;
#endif
uniform sampler2D u_Lightmap;
layout(std140) uniform Lighting {
    vec3 Light0_Direction;
    vec3 Light1_Direction;
};
layout(location = 0) in vec2 v_UV;
layout(location = 1) in vec2 v_LightCoord;
layout(location = 2) in vec4 v_Color;
layout(location = 4) in vec3 v_Normal;
layout(location = 6) in vec2 v_FogDistances;
layout(location = 0) out vec4 color;
void main() {
    vec4 albedo = v_Color;
#ifdef COMBATANT_LIT_TEXTURED
    albedo *= texture(u_Texture, v_UV);
#endif
    if (albedo.a < 0.1) discard;
    vec3 normal = normalize(v_Normal);
    float directional = min(1.0, 0.4 + 0.6 *
            (max(0.0, dot(normal, Light0_Direction)) + max(0.0, dot(normal, Light1_Direction))));
    vec3 worldLight = texture(u_Lightmap, clamp(v_LightCoord, vec2(0.5 / 16.0), vec2(15.5 / 16.0))).rgb;
    vec3 lit = albedo.rgb * worldLight * directional;
    vec4 fogColor = FogColor;
#ifdef COMBATANT_SCENE_LINEAR_COLOR
    lit = combatantLegacyToSceneLinear(lit);
    fogColor.rgb = combatantSrgbToLinear(fogColor.rgb);
#endif
    color = apply_fog(vec4(lit, 1.0), v_FogDistances.x, v_FogDistances.y,
            FogEnvironmentalStart, FogEnvironmentalEnd,
            FogRenderDistanceStart, FogRenderDistanceEnd, fogColor);
}

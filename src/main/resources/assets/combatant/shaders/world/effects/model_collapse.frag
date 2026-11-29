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
uniform sampler2D u_Texture;
layout(location = 0) in vec2 v_UV;
layout(location = 2) in vec4 v_Color;
layout(location = 6) in vec2 v_FogDistances;
layout(location = 0) out vec4 color;
void main() {
    vec4 texel = texture(u_Texture, v_UV);
    if (texel.a < 0.1) discard;
    vec4 value = vec4(texel.rgb * v_Color.rgb, 1.0);
    vec4 fogColor = FogColor;
#ifdef COMBATANT_SCENE_LINEAR_COLOR
    value.rgb = combatantMaterialColor(texel.rgb) * combatantMaterialColor(v_Color.rgb);
    fogColor.rgb = combatantSrgbToLinear(fogColor.rgb);
#endif
    color = apply_fog(value, v_FogDistances.x, v_FogDistances.y,
            FogEnvironmentalStart, FogEnvironmentalEnd,
            FogRenderDistanceStart, FogRenderDistanceEnd, fogColor);
}

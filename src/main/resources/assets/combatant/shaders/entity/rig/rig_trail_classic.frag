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
layout(location = 4) in vec3 v_Normal;
layout(location = 5) in vec4 v_DeformCoord;
layout(location = 0) out vec4 color;

float sat(float x) { return clamp(x, 0.0, 1.0); }

void main() {
    vec4 material = combatantMaterial(v_Color);
    float u = sat(v_TexCoord.x);
    float side = abs(v_TexCoord.y * 2.0 - 1.0);

    float tailFade = smoothstep(0.0, 0.10, u);
    float headFade = 1.0 - smoothstep(0.985, 1.0, u);
    float path = tailFade * headFade;

    float edge = smoothstep(0.76, 0.91, side);
    float edgeCore = smoothstep(0.90, 0.985, side);
    float fill = 1.0 - smoothstep(0.92, 1.0, side);

    float alpha = material.a * path * (fill * 0.58 + edge * 0.24 + edgeCore * 0.38);
    if (alpha <= 0.003) discard;

    vec3 base = max(material.rgb, combatantMaterialColor(vec3(0.001)));
    vec3 stroke = mix(base, vec3(1.0), 0.28);
    vec3 outColor = base * (0.76 + fill * 0.10);
    outColor = mix(outColor, stroke, edge * 0.32 + edgeCore * 0.42);
    color = vec4(outColor, sat(alpha));
}

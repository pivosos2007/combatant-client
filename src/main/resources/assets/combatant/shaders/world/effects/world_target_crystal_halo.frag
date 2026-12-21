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
layout(location = 0) out vec4 color;

float sat(float x) { return clamp(x, 0.0, 1.0); }

void main() {
    vec4 material = combatantMaterial(v_Color);
    vec2 p = v_TexCoord * 2.0 - 1.0;
    float d2 = dot(p, p);
    if (d2 >= 1.0) discard;

    float d = sqrt(d2);
    float falloff = exp(-d2 * 2.7);
    float edge = 1.0 - smoothstep(0.55, 1.0, d);
    float shape = sat(falloff * edge);
    float alpha = shape * material.a;
    if (alpha <= 0.002) discard;

    vec3 base = max(material.rgb, combatantMaterialColor(vec3(0.03)));
    vec3 tint = mix(base, combatantMaterialColor(vec3(0.96, 0.98, 1.0)), 0.20 * shape);
    color = vec4(combatantMaterialOutput(tint), sat(alpha));
}

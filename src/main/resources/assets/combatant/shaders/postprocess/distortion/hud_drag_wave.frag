#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

uniform sampler2D u_Texture;
layout(std140) uniform HudDragWave {
    vec4 u_Wave; // center UV, radius, width in screen-height units
    vec4 u_Frame; // aspect, time, amplitude, unused
};
layout(location = 0) in vec2 v_TexCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    vec2 delta = v_TexCoord - u_Wave.xy;
    delta.x *= u_Frame.x;
    float distance = length(delta);
    float angle = atan(delta.y, delta.x);
    float wobble = sin(angle * 4.0 + u_Frame.y * 1.7) * 0.6
                 + sin(angle * 7.0 - u_Frame.y * 1.1) * 0.4;
    float radius = u_Wave.z * (1.0 + 0.02 * wobble);
    float band = (distance - radius) / max(u_Wave.w, 0.0001);
    vec2 offset = vec2(0.0);
    if (abs(band) < 1.0) {
        float wave = sin(band * 3.141592653589793) * (1.0 - abs(band));
        vec2 direction = distance > 0.00001 ? delta / distance : vec2(0.0);
        direction.x /= u_Frame.x;
        offset = direction * wave * u_Frame.z;
    }
    fragColor = texture(u_Texture, clamp(v_TexCoord + offset, vec2(0.0), vec2(1.0)));
}

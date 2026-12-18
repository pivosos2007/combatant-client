#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
#include <combatant:shaders/ui/includes/ui_light_color.glsl>

layout(location = 0) in vec2 v_TexCoord;
layout(location = 0) out vec4 color;
uniform sampler2D u_TransportCoverage;
uniform sampler2D u_TransportIncoming;
uniform sampler2D u_TransportPrevious;
uniform sampler2D u_TransportClip;
layout(std140) uniform UIComposite {
    vec4 uCompositeParams;
};

void main() {
    ivec2 extent = textureSize(u_TransportPrevious, 0);
    ivec2 p = clamp(ivec2(v_TexCoord * vec2(extent)), ivec2(0), extent - ivec2(1));
    int mode = int(uCompositeParams.x); // 0: source-over, 1: additive merge, 2: copy
    int flags = int(uCompositeParams.w);
    vec3 previous = texelFetch(u_TransportPrevious, p, 0).rgb;
    vec3 incoming = (flags & 16) != 0 ? texelFetch(u_TransportIncoming, p, 0).rgb : vec3(0.0);
    float opacity = uCompositeParams.z;
    if (mode == 2) { // Copy must preserve pixels outside a masked over operation exactly.
        color = vec4(previous, 0.0);
        return;
    }
    vec3 energy = previous;
    if (mode == 0) {
        if ((flags & 32) != 0) opacity *= texelFetch(u_TransportClip, p, 0).a;
        if (opacity == 0.0) {
            color = vec4(previous, 0.0);
            return;
        }
        float coverage = (flags & 3) == 2 ? 1.0 : texelFetch(u_TransportCoverage, p, 0).a;
        energy = incoming * opacity + previous * (1.0 - coverage * opacity);
    } else if (mode == 1) {
        energy = previous + incoming;
    }
    color = vec4(uiFiniteLight(energy), 0.0);
}

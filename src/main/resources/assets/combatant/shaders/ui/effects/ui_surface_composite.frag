#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#include <combatant:shaders/ui/includes/ui_backdrop_blend.glsl>
#include <combatant:shaders/ui/includes/ui_light_color.glsl>

layout(location = 0) in vec2 v_TexCoord;
layout(location = 0) out vec4 color;
uniform sampler2D u_CompositeSource;
uniform sampler2D u_CompositeDestination;
uniform sampler2D u_CompositeEmission;
uniform sampler2D u_CompositeClip;
layout(std140) uniform UIComposite {
    vec4 uCompositeParams; // operation, strength, opacity, packed alpha encodings, emission bit 4, clip bit 5
};

// The destination snapshot and the source are distinct, equal-size base-mip textures.
// Use the fullscreen texture-coordinate convention, with exact texel reads (no resampling).
vec4 compositeRead(sampler2D tex) {
    ivec2 extent = textureSize(tex, 0);
    ivec2 pixel = clamp(ivec2(v_TexCoord * vec2(extent)), ivec2(0), extent - ivec2(1));
    return texelFetch(tex, pixel, 0);
}

float compositeAlpha(vec4 value, int encoding) {
    return encoding == 2 ? 1.0 : value.a;
}

vec3 compositeStraight(vec4 value, int encoding) {
    if (encoding != 1) return clamp(value.rgb, 0.0, 1.0);
    return value.a > 0.0 ? clamp(value.rgb / value.a, 0.0, 1.0) : vec3(0.0);
}

vec4 compositeEncode(vec3 premultiplied, float alpha, int encoding) {
    if (encoding == 1) return vec4(clamp(premultiplied, vec3(0.0), vec3(alpha)), alpha);
    return vec4(alpha > 0.0 ? clamp(premultiplied / alpha, 0.0, 1.0) : vec3(0.0),
            encoding == 2 ? 1.0 : alpha);
}

void main() {
    int encodings = int(uCompositeParams.w);
    int sourceEncoding = encodings & 3;
    int destinationEncoding = (encodings >> 2) & 3;
    bool hasEmission = (encodings & 16) != 0;
    int operation = int(uCompositeParams.x);
    vec4 destination = compositeRead(u_CompositeDestination);
    vec4 source = compositeRead(u_CompositeSource);
    float opacity = uCompositeParams.z;
    if ((encodings & 32) != 0) opacity *= compositeRead(u_CompositeClip).a;
    float a = compositeAlpha(source, sourceEncoding) * opacity;

    vec3 energy = hasEmission ? compositeRead(u_CompositeEmission).rgb * opacity : vec3(0.0);
    // Preserve the exact destination where neither coverage nor independent light contributes.
    if ((a == 0.0 && !any(greaterThan(energy, vec3(0.0)))) || (operation == -1 && uCompositeParams.y == 0.0)) {
        color = destination;
        return;
    }

    float da = compositeAlpha(destination, destinationEncoding);
    vec3 d = compositeStraight(destination, destinationEncoding);
    if (operation == -1) {
        // Destination-only interpolation. Alpha is not source-over accumulated in this branch.
        if (da == 0.0) { color = destination; return; }
        vec3 inverted = mix(d, vec3(1.0) - d, a * uCompositeParams.y);
        color = compositeEncode(inverted * da, da, destinationEncoding);
        return;
    }

    vec3 s = compositeStraight(source, sourceEncoding);
    vec3 adjusted = combatantBlendSource(d, s, da, operation, uCompositeParams.y);
    float outAlpha = a + da * (1.0 - a);
    vec3 outPremultiplied = adjusted * a + d * da * (1.0 - a);
    if (hasEmission) outPremultiplied = uiResolveLight(outPremultiplied, outAlpha, energy);
    color = compositeEncode(outPremultiplied, outAlpha, destinationEncoding);
}

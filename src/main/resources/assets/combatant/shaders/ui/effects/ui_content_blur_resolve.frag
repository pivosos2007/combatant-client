#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#include <combatant:shaders/ui/includes/ui_coverage_table.glsl>

layout(location = 0) in vec2 v_TexCoord;
layout(location = 0) out vec4 color;
uniform sampler2D u_ContentBlurInput;
uniform sampler2D u_ContentBlurLevel1;
uniform sampler2D u_ContentBlurLevel2;
uniform sampler2D u_ContentBlurLevel3;
uniform sampler2D u_ContentBlurRadiusTable;
uniform sampler2D u_ContentBlurStrengthTable;
layout(std140) uniform UIContentBlurResolve {
    ivec4 uContentBlurRanges; // radius first texel/count, strength first texel/count; zero count = constant
    vec4 uContentBlurResolveParams; // radius upper bound, maximum strength, constant effective strength, reserved
    vec4 uContentBlurResolveExtent; // shared logical width/height, reserved
};

// Mix nominal variances between adjacent independently filtered levels (0, 1/4, 1/2, 1).
// Like UiContentBlur.levelCoordinate, this describes an approximation, not an exact variable convolution.
vec4 variableContent(ivec2 pixel, vec4 original, float fraction) {
    float variance = fraction * fraction;
    if (fraction <= 0.25) return mix(original, texelFetch(u_ContentBlurLevel1, pixel, 0), variance * 16.0);
    if (fraction <= 0.5) return mix(texelFetch(u_ContentBlurLevel1, pixel, 0),
            texelFetch(u_ContentBlurLevel2, pixel, 0), (variance - 0.0625) / 0.1875);
    return mix(texelFetch(u_ContentBlurLevel2, pixel, 0), texelFetch(u_ContentBlurLevel3, pixel, 0),
            (variance - 0.25) / 0.75);
}

void main() {
    ivec2 extent = textureSize(u_ContentBlurInput, 0);
    ivec2 pixel = clamp(ivec2(v_TexCoord * vec2(extent)), ivec2(0), extent - ivec2(1));
    vec2 logical = vec2(v_TexCoord.x, 1.0 - v_TexCoord.y) * uContentBlurResolveExtent.xy;
    vec4 original = texelFetch(u_ContentBlurInput, pixel, 0);
    float strength = uContentBlurRanges.w == 0 ? uContentBlurResolveParams.z
            : clamp(combatantCoverageProgram(u_ContentBlurStrengthTable, uContentBlurRanges.z,
                    uContentBlurRanges.w, logical), 0.0, 1.0) * uContentBlurResolveParams.y;
    if (strength <= 0.0) { color = original; return; }
    vec4 filtered;
    if (uContentBlurRanges.y == 0) filtered = texelFetch(u_ContentBlurLevel1, pixel, 0);
    else {
        float radius = combatantCoverageProgram(u_ContentBlurRadiusTable, uContentBlurRanges.x,
                uContentBlurRanges.y, logical);
        float fraction = clamp(radius / uContentBlurResolveParams.x, 0.0, 1.0);
        filtered = variableContent(pixel, original, fraction);
    }
    // The same fields select the kernel/mix for color and independent energy.
    // Energy alpha remains zero and RGB is not converted or clamped to display range.
    color = mix(original, filtered, strength);
}

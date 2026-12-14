/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

layout(location = 1) in vec4 v_Local;
layout(location = 0) in vec2 v_TexCoord;
layout(location = 2) in vec4 v_Color;
layout(location = 3) in vec4 v_Rect;
layout(location = 4) in vec4 v_Params; // radius, softness, mask mode, independent geometry coverage

layout(location = 0) out vec4 fragColor;

#include <combatant:shaders/ui/includes/ui_aa.glsl>
#include <combatant:shaders/ui/includes/ui_geometry.glsl>
#ifdef COMBATANT_ANALYTIC_CLIP
#include <combatant:shaders/ui/includes/ui_clip.glsl>
#endif

vec2 warpedLocal(vec4 local) {
    float invW = abs(local.z) > 0.000001 ? local.z : 1.0;
    return local.xy / invW;
}


void main() {
    vec2 logicalScale = uScreen.zw / max(uScreen.xy, vec2(1.0));
    vec2 frag = warpedLocal(v_Local);
    vec2 halfSize = v_Rect.zw * 0.5;
    float d = roundedBoxSdf(frag - (v_Rect.xy + halfSize), halfSize, v_Params.x);
    float shapeAlpha = coverage(d, analyticAa(d, logicalScale, max(v_Params.y, 0.0)));
#ifdef COMBATANT_ANALYTIC_CLIP
    float clipAlpha = combatantClipCoverage(
        combatantClipDistance(combatantLogicalFragCoord()), logicalScale
    );
    if (v_Params.w > 0.5) {
        // Intersection of two geometric edges must not attenuate coincident coverage twice.
        shapeAlpha = min(shapeAlpha, clipAlpha);
        clipAlpha = 1.0;
    }
#else
    if (v_Params.w > 0.5) discard;
#endif
    float invW = abs(v_Local.z) > 0.000001 ? v_Local.z : 1.0;
    vec2 projectiveUv = v_TexCoord / invW;
    vec4 texel = texture(u_Texture, projectiveUv);
    if (v_Params.z > 0.5) {
        fragColor = vec4(v_Color.rgb, v_Color.a * texel.r * shapeAlpha);
    } else {
        fragColor = vec4(texel.rgb * v_Color.rgb, texel.a * v_Color.a * shapeAlpha);
    }
#ifdef COMBATANT_ANALYTIC_CLIP
    fragColor.a *= clipAlpha;
    if (fragColor.a <= 0.001) discard;
#endif
}

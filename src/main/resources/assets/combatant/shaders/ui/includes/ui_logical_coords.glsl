/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
#ifndef COMBATANT_UI_LOGICAL_COORDS_GLSL
#define COMBATANT_UI_LOGICAL_COORDS_GLSL

// Requires the caller's existing UIBatch declaration. Shared by clips and spatial fields.
vec2 combatantLogicalFragCoord() {
    vec2 framebuffer = max(uScreen.xy, vec2(1.0));
    vec2 logical = max(uScreen.zw, vec2(1.0));
    vec2 logicalScale = logical / framebuffer;
#ifdef VULKAN
    // Vulkan fragment coordinates have an upper-left origin on both the native
    // positive-height viewport and the ordinary RenderPearl path.
    return uLayer.xy + gl_FragCoord.xy * logicalScale;
#endif
    return vec2(
        uLayer.x + gl_FragCoord.x * logicalScale.x,
        uLayer.y + uLayer.w - gl_FragCoord.y * logicalScale.y
    );
}
#endif

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/* Shared ordinary/native glass-text resource contract. Native slot numbering is
 * identical for every optical mode; the last uniform is frame OR backdrop blend. */
#ifdef COMBATANT_GLASS_TEXT_NATIVE
#include <combatant:shaders/ui/native/clip_geometry_fragment.glsl>
layout(binding = 1) uniform sampler2D u_Texture;
layout(binding = 5) uniform sampler2D u_BlurTexture;
#ifdef COMBATANT_GLASS_TEXT_SCENE
layout(binding = 6) uniform sampler2D u_SceneTexture;
#endif
#else
#include <combatant:shaders/ui/includes/ui_batch.glsl>
uniform sampler2D u_Texture;
uniform sampler2D u_BlurTexture;
#ifdef COMBATANT_GLASS_TEXT_SCENE
uniform sampler2D u_SceneTexture;
#endif
#endif

layout(location = 0) out vec4 color;
/* Keep literal block layout declarations visible to uniform codegen. */
#ifdef COMBATANT_GLASS_TEXT_NATIVE
layout(std140, binding = 4) uniform MsdfText {
    vec4 u_Msdf;
};
#else
layout(std140) uniform MsdfText {
    vec4 u_Msdf;
};
#endif
#ifdef COMBATANT_GLASS_TEXT_FRAME
#ifdef COMBATANT_GLASS_TEXT_NATIVE
layout(std140, binding = 7) uniform UIGlassFrame {
    vec4 uGlassPointer;
    vec4 uGlassMotion;
    vec4 uGlassClock;
};
#else
layout(std140) uniform UIGlassFrame {
    vec4 uGlassPointer;
    vec4 uGlassMotion;
    vec4 uGlassClock;
};
#endif
#endif
#ifdef COMBATANT_GLASS_TEXT_BLEND
#ifdef COMBATANT_GLASS_TEXT_NATIVE
layout(std140, binding = 7) uniform UIBlend {
    vec4 uBlendParams;
    vec4 uBlendTone0;
    vec4 uBlendTone1;
};
#else
layout(std140) uniform UIBlend {
    vec4 uBlendParams;
    vec4 uBlendTone0;
    vec4 uBlendTone1;
};
#endif
#endif

#ifdef COMBATANT_ANALYTIC_CLIP
#include <combatant:shaders/ui/includes/ui_clip.glsl>
#endif

// Preserve the original bottom-left optical coordinate convention independently
// from the native clip table's top-left logical coordinate convention.
vec2 combatantGlassTextFragCoord() {
#ifdef COMBATANT_GLASS_TEXT_NATIVE
#ifdef VULKAN
    return vec2(gl_FragCoord.x, uScreen.y - gl_FragCoord.y);
#endif
#endif
    return gl_FragCoord.xy;
}

float combatantGlassTextDy(float value) {
#ifdef COMBATANT_GLASS_TEXT_NATIVE
#ifdef VULKAN
    return -dFdy(value);
#endif
#endif
    return dFdy(value);
}

vec2 combatantGlassTextDy(vec2 value) {
#ifdef COMBATANT_GLASS_TEXT_NATIVE
#ifdef VULKAN
    return -dFdy(value);
#endif
#endif
    return dFdy(value);
}

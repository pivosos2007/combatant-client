/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#include <combatant:shaders/ui/native/clip_batch.glsl>

layout(location = 0) in vec2 Position;
layout(location = 1) in vec4 Local;
layout(location = 2) in vec4 Color;
layout(location = 3) in vec4 Rect;
layout(location = 4) in vec4 Params;
#ifdef COMBATANT_BLUR_CORNERS
layout(location = 5) in vec4 Params2;
#endif

layout(location = 1) out vec4 v_Local;
layout(location = 2) out vec4 v_Color;
layout(location = 3) out vec4 v_Rect;
layout(location = 4) out vec4 v_Params;
#ifdef COMBATANT_BLUR_CORNERS
layout(location = 5) out vec4 v_Params2;
#endif

void main() {
    vec2 clip = (Position - uLayer.xy) / max(uLayer.zw, vec2(1.0)) * 2.0 - 1.0;
#ifdef VULKAN
    gl_Position = vec4(clip, 0.0, 1.0);
#else
    gl_Position = vec4(clip.x, -clip.y, 0.0, 1.0);
#endif
    // Match the ordinary blur vertex contract: source * invW and invW interpolate with clip W = 1.
    v_Local = Local;
    v_Color = Color;
    v_Rect = Rect;
    v_Params = Params;
#ifdef COMBATANT_BLUR_CORNERS
    v_Params2 = Params2;
#endif
}

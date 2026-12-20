#version 420 core
/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#define COMBATANT_CLIP_RECT_UNIFORM 1
#include <combatant:shaders/ui/native/clip_geometry_fragment.glsl>
layout(std140, binding = 3) uniform UIClipRect {
    vec4 uClipRect;
};
#include <combatant:shaders/ui/primitives/ui_primitive_body.glsl>

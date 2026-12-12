#version 420 core
/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#include <combatant:shaders/ui/native/clip_geometry_fragment.glsl>
layout(binding = 1) uniform sampler2D u_Texture;
#include <combatant:shaders/ui/geometry/ui_textured_shape_body.glsl>

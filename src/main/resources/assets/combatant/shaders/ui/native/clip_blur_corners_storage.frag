#version 430 core
/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#define COMBATANT_READ_TABLE_SSBO 1
#include <combatant:shaders/ui/native/clip_geometry_fragment.glsl>
layout(binding = 1) uniform sampler2D u_Texture;
#include <combatant:shaders/ui/blur/ui_blur_batch_corners_body.glsl>

#version 430 core
/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#define COMBATANT_GRADIENT_TABLE 1
#define COMBATANT_GRADIENT_STORAGE 1
#define COMBATANT_CLIP_NATIVE_COORDS 1
#include <combatant:shaders/ui/native/clip_batch.glsl>
#include <combatant:shaders/ui/includes/ui_logical_coords.glsl>
#include <combatant:shaders/ui/primitives/ui_primitive_body.glsl>

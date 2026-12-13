#version 430 core
/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#define COMBATANT_READ_TABLE_SSBO 1
#define COMBATANT_CLIMATE_FIELD 1
#define COMBATANT_CLIMATE_FIELD_BINDING 5
#define COMBATANT_CLIMATE_BACKDROP_BINDING 6
#include <combatant:shaders/ui/native/clip_geometry_fragment.glsl>
#include <combatant:shaders/ui/includes/ui_material_primitive_body.glsl>

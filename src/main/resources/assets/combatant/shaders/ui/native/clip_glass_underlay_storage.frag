#version 430 core
/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#define COMBATANT_READ_TABLE_SSBO 1
#define COMBATANT_UI_UNDERLAY 1
#include <combatant:shaders/ui/native/clip_geometry_fragment.glsl>
#include <combatant:shaders/ui/includes/ui_glass_surface.glsl>

void main() {
    combatantDrawGlass();
}

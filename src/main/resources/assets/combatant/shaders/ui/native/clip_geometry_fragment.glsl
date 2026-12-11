/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/* Native geometry uses the same analytic shape/path body as RenderPearl.
 * Only its clip table transport and native framebuffer coordinates differ. */
#define COMBATANT_ANALYTIC_CLIP 1
#define COMBATANT_CLIP_READ_TABLE 1
#define COMBATANT_CLIP_NATIVE_COORDS 1
#define COMBATANT_READ_TABLE_BINDING 2
#define COMBATANT_CLIP_RANGE_BINDING 3

#include <combatant:shaders/ui/native/clip_batch.glsl>

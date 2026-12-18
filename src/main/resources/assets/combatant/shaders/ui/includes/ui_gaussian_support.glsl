/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
#ifndef COMBATANT_UI_GAUSSIAN_SUPPORT
#define COMBATANT_UI_GAUSSIAN_SUPPORT

// Match UiCoverageFilter.MAX_DIRECT_SUPPORT for alpha and RGB energy kernels.
const int UI_MAX_DIRECT_SUPPORT = 32;
float uiGaussianWeight(int tap, float radius) {
    float sigma = max(radius / 3.0, 0.0001);
    float x = float(tap) / sigma;
    return exp(-0.5 * x * x) * clamp(radius + 1.0 - float(tap), 0.0, 1.0);
}
#endif

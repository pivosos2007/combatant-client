/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { range, type UiRangeProjection } from '../../src/main/resources/assets/combatant/ui/api/range.js';
import { color } from '../../src/main/resources/assets/combatant/ui/api/paint.js';

const projection: UiRangeProjection = range.project(0.01, 0, 1);
const fraction: number = range.fraction(projection.value, 0, 1);
const alpha: number = color.clamp(fraction * 255, 0, 255);
void alpha;
// @ts-expect-error projections expose a readonly view, not an editable binding.
projection.value = 2;
// @ts-expect-error strings are not numeric values.
range.fraction('1', 0, 2);
// @ts-expect-error missing bounds must be explicit.
range.project(1, 0);
// @ts-expect-error BigInt is not a binary64 presentation value.
range.clamp(1n, 0, 2);

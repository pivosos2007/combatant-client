/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiEvents } from "./ui.js";

export type { UiActionRef } from "./ui.js";

/** Canonical node event names; existing refs are string IDs, not mounted capabilities or callbacks. */
export type UiActionEvent = keyof UiEvents;

/** Same sparse event map accepted by every canonical node factory. */
export type UiActionMap = UiEvents;

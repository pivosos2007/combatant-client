/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiAsset } from "./ui.js";

export type { UiAssetKind, UiAsset } from "./ui.js";

/** Authored asset request fields consumed by UiAssetResolver; not resolved metadata, GPU handle or lease. */
export type UiAssetRef = UiAsset;

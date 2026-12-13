/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiComponentModule, UiRenderContext, UiRenderFunction } from "./ui.js";

export type { UiInt64, UiSnapshotValue, UiSnapshot, UiRenderContext, UiRenderFunction, UiRenderOutput, UiRenderChild, UiComponentModule } from "./ui.js";

/** Compatibility name for the canonical snapshot render context. */
export type UiScriptRenderContext<P extends object = Record<string, unknown>> = UiRenderContext<P>;

/** Compatibility name for a render module; no script dispose hook is called by JavetUiEngine. */
export type UiScriptComponent<P extends object = Record<string, unknown>> = UiComponentModule<P>;

/** Existing legacy buildTemplate entry accepted by the native binder. Prefer render. */
export type UiBuildTemplateModule<P extends object = Record<string, unknown>> = {
  meta?: Record<string, unknown>;
  buildTemplate: UiRenderFunction<P>;
};

/** Default exports accepted by the native binder. */
export type UiScriptDefaultExport<P extends object = Record<string, unknown>> =
  UiRenderFunction<P> | UiComponentModule<P> | UiBuildTemplateModule<P>;

/** Supported module namespace shapes; named render, named buildTemplate, or a supported default export. */
export type UiScriptEntry<P extends object = Record<string, unknown>> =
  UiComponentModule<P> | UiBuildTemplateModule<P> | { default: UiScriptDefaultExport<P> };

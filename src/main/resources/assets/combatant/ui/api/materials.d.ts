/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiMaterialMetadata, UiMaterialParameterMetadata } from './ui.js';

type UiMaterialValue<P extends UiMaterialParameterMetadata> = P extends { kind: 'bool' } ? boolean
  : P extends { kind: 'argb' } ? number | `#${string}` : number;
/** Names and value kinds come from the supplied native metadata, not a JS family table. */
export type UiMaterialOverrides<M extends UiMaterialMetadata> = Readonly<{
  [P in M['parameters'][number] as P['name']]?: UiMaterialValue<P>;
}>;
export type UiMaterialAuthoring<M extends UiMaterialMetadata> = Readonly<{
  metadata: UiMaterialMetadata;
  /** Sparse detached overrides; absent parameters use current native defaults. Colors are signed ARGB and floats are binary32. */
  overrides(values?: UiMaterialOverrides<M>): Readonly<Partial<Record<Extract<M['parameters'][number]['name'], string>, number | boolean>>>;
}>;
export declare const materials: Readonly<{
  /** Compile up to 256 editable parameters from detached metadata. Recompile on metadata replacement.
   * The returned object is not a native definition, resource lease, input permission or mounted capability. */
  define<const M extends UiMaterialMetadata>(metadata: M): UiMaterialAuthoring<M>;
}>;

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, type UiInt64, type UiMaterialMetadata, type UiMaterialParameterMetadata, type UiRenderContext, type UiRenderFunction,
  type UiSurfaceMaterialEntry, type UiSurfaceMaterialPathSegment, type UiSurfaceMaterials }
  from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { materials, type UiMaterialResolvedValue } from '../../src/main/resources/assets/combatant/ui/api/materials.js';

const empty: UiSurfaceMaterials = { revision: 1, entries: [] };
const exactLarge: UiInt64 = 9007199254740993n;
const segment: UiSurfaceMaterialPathSegment = { key: 'root', type: 'panel' };
const material: UiMaterialMetadata = {
  id: 'test:material/family',
  parameters: [
    { name: 'strength', unit: 'FRACTION', kind: 'float', defaultValue: .5, range: [0, 1] },
    { name: 'tint', unit: 'ARGB', kind: 'argb', defaultValue: -1, range: null },
  ],
  defaultInputs: { lighting: 'CAPTURED_SCENE', explicitBackdrop: false, materialTexture: false },
};
const entry: UiSurfaceMaterialEntry = { path: [segment, { key: 'surface', type: 'panel' }], material };
const bound: UiSurfaceMaterials = { revision: exactLarge, entries: [entry] };
const family = materials.define(entry.material);
const decoded = family.overrides({ strength: .25, tint: '#80123456' });
const strength: UiMaterialResolvedValue<UiMaterialParameterMetadata> | undefined = decoded.strength;
const tint: UiMaterialResolvedValue<UiMaterialParameterMetadata> | undefined = decoded.tint;

type Props = { surfaceMaterials: string; level: number };
const render: UiRenderFunction<Props> = ctx => {
  const fromProps: string = ctx.props.surfaceMaterials;
  const level: number = ctx.props.level;
  const absent: boolean = ctx.surfaceMaterials === undefined;
  const snapshot: UiSurfaceMaterials | undefined = ctx.surfaceMaterials;
  if (snapshot !== undefined) {
    const revision: UiInt64 = snapshot.revision;
    if (typeof snapshot.revision === 'bigint') {
      const exact: bigint = snapshot.revision;
      // @ts-expect-error exact i64 values above 2^53 cannot silently become number
      const lossy: number = snapshot.revision;
      void [exact, lossy];
    }
    const entries: readonly UiSurfaceMaterialEntry[] = snapshot.entries;
    const first = entries[0];
    if (first !== undefined) {
      const key: string = first.path[0].key;
      const type: UiSurfaceMaterialPathSegment['type'] = first.path[0].type;
      const id: string = first.material.id;
      const defined = materials.define(first.material);
      const nativeMetadata: UiMaterialMetadata = first.material;
      // @ts-expect-error metadata is informational and exposes no native resource handle or shader path
      const shader: unknown = first.material.shader;
      void [key, type, id, defined, nativeMetadata, shader];
    }
  }
  // @ts-expect-error context surface metadata is not the independent same-named props field
  const contextIsString: string = ctx.surfaceMaterials;
  // @ts-expect-error i64 revision is not guaranteed to be a number
  const numberOnly: number = ctx.surfaceMaterials?.revision;
  void [absent, contextIsString, numberOnly];
  return ui.text(fromProps + ':' + level + ':' + String(snapshot?.entries.length ?? -1));
};

const ordinary: UiRenderContext<Props> = {
  frame: 1, time: 0, delta: 0, width: 100, height: 100,
  props: { surfaceMaterials: 'user app field', level: 1 },
};
const absentField: UiSurfaceMaterials | undefined = ordinary.surfaceMaterials;
const boundEmpty: UiRenderContext<Props> = { ...ordinary, surfaceMaterials: empty };
const independent: UiRenderContext<Props> = {
  ...ordinary,
  props: { surfaceMaterials: 'still a props string', level: 2 },
  surfaceMaterials: { revision: 9007199254740993n, entries: [] },
};

// @ts-expect-error missing required owner revision
const missingRevision: UiSurfaceMaterials = { entries: [] };
// @ts-expect-error missing required entries array
const missingEntries: UiSurfaceMaterials = { revision: 1 };
// @ts-expect-error string is not an exact i64 revision
const stringRevision: UiSurfaceMaterials = { revision: '1', entries: [] };
// @ts-expect-error ordinary contexts may not invent a node kind outside UiNodeType
const badSegment: UiSurfaceMaterialPathSegment = { key: 'x', type: 'material' };
// @ts-expect-error entries are a readonly snapshot
empty.entries.push(entry);
// @ts-expect-error revision is read-only
empty.revision = 2;
// @ts-expect-error path segments are read-only
entry.path.push(segment);
// @ts-expect-error material parameter metadata is read-only
entry.material.parameters.push({ name: 'extra', unit: 'SCALAR', kind: 'float', defaultValue: 0, range: null });
// @ts-expect-error default input metadata is read-only
entry.material.defaultInputs.explicitBackdrop = true;
void [bound, strength, tint, render, ordinary, absentField, boundEmpty, independent, missingRevision,
  missingEntries, stringRevision, badSegment];

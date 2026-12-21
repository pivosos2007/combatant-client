/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import {
  materials, type UiMaterialOverrides, type UiMaterialResolvedOverrides, type UiMaterialResolvedValue,
} from '../../src/main/resources/assets/combatant/ui/api/materials.js';
import type { UiMaterialMetadata, UiMaterialParameterMetadata } from '../../src/main/resources/assets/combatant/ui/api/ui.js';

const metadata = {
  id: 'test:typed-family',
  parameters: [
    { name: 'mode', unit: 'VALUE', kind: 'int', defaultValue: -2, range: [-2, 3] },
    { name: 'axis', unit: 'SCALAR', kind: 'vec3', defaultValue: [0, 0.5, 1], range: [0, 1] },
    { name: 'offset', unit: 'LOGICAL_PX', kind: 'vec2', defaultValue: [-1, 0.25], range: [-4, 4] },
    { name: 'bounds', unit: 'SCALAR', kind: 'vec4', defaultValue: [0, 0.5, 1, 1], range: [0, 1] },
    { name: 'tint', unit: 'ARGB', kind: 'argb', defaultValue: -1, range: null },
    { name: 'enabled', unit: 'VALUE', kind: 'bool', defaultValue: true, range: null },
  ],
  defaultInputs: { lighting: 'NONE', explicitBackdrop: false, materialTexture: false },
} as const satisfies UiMaterialMetadata;
const intParameter: UiMaterialParameterMetadata = { name: 'mode', unit: 'VALUE', kind: 'int', defaultValue: -3, range: [-2, 3] };
const vec2Parameter: UiMaterialParameterMetadata = { name: 'offset', unit: 'LOGICAL_PX', kind: 'vec2', defaultValue: [0, 1], range: [-4, 4] };
const vec3Parameter: UiMaterialParameterMetadata = { name: 'axis', unit: 'SCALAR', kind: 'vec3', defaultValue: [0, 0.5, 1], range: [0, 1] };
const vec4Parameter: UiMaterialParameterMetadata = { name: 'bounds', unit: 'SCALAR', kind: 'vec4', defaultValue: [0, 0.5, 1, 1], range: [0, 1] };

const family = materials.define(metadata);
const authored: UiMaterialOverrides<typeof metadata> = {
  mode: -2, axis: [0, 0.5, 1], offset: [-4, 4], bounds: [0, 1, 1, 0], tint: '#80123456', enabled: false,
};
const resolved: UiMaterialResolvedOverrides<typeof metadata> = family.overrides(authored);
const mode: number | undefined = resolved.mode;
const axis: readonly [number, number, number] | undefined = resolved.axis;
const offset: readonly [number, number] | undefined = resolved.offset;
const bounds: readonly [number, number, number, number] | undefined = resolved.bounds;
const tint: number | undefined = resolved.tint;
const enabled: boolean | undefined = resolved.enabled;
const vec3Value: UiMaterialResolvedValue<typeof vec3Parameter> = [0, 0.5, 1];
const vec2Value: UiMaterialResolvedValue<typeof vec2Parameter> = [0, 1];
const vec4Value: UiMaterialResolvedValue<typeof vec4Parameter> = [0, 0.5, 1, 1];
const intValue: UiMaterialResolvedValue<typeof intParameter> = -2;

// @ts-expect-error int values are numbers, not tuples
family.overrides({ mode: [1, 2] });
// @ts-expect-error vec3 requires exactly three components
family.overrides({ axis: [0, 1] });
// @ts-expect-error vec3 rejects a fourth component
family.overrides({ axis: [0, 0.5, 1, 1] });
// @ts-expect-error vec2 requires exactly two components
family.overrides({ offset: [-1, 0, 1] });
// @ts-expect-error vec4 rejects mutable or wrong-length arrays
family.overrides({ bounds: [0, 0.5, 1] });
// @ts-expect-error vector components are numbers
family.overrides({ axis: [0, '0.5', 1] });
// @ts-expect-error int override cannot be a numeric string
family.overrides({ mode: '2' });
// @ts-expect-error metadata vector default must have exact length
const badDefaultLength: UiMaterialParameterMetadata = { name: 'axis', unit: 'SCALAR', kind: 'vec3', defaultValue: [0, 1], range: [0, 1] };
// @ts-expect-error metadata vector default components are numbers
const badDefaultType: UiMaterialParameterMetadata = { name: 'axis', unit: 'SCALAR', kind: 'vec3', defaultValue: [0, '1', 1], range: [0, 1] };
// @ts-expect-error int parameter unit must be an admitted unit
const badIntUnit: UiMaterialParameterMetadata = { name: 'mode', unit: 'ARGB', kind: 'int', defaultValue: 0, range: [-2, 3] };
// @ts-expect-error vector components require a numeric unit
const badVectorUnit: UiMaterialParameterMetadata = { name: 'axis', unit: 'ARGB', kind: 'vec3', defaultValue: [0, 0, 0], range: [0, 1] };
// @ts-expect-error vector range is a two-component interval, not a per-component tuple
const badRange: UiMaterialParameterMetadata = { name: 'axis', unit: 'SCALAR', kind: 'vec3', defaultValue: [0, 0, 0], range: [0, 1, 1] };
// @ts-expect-error metadata is immutable, including nested default tuples
metadata.parameters[1].defaultValue[0] = 1;
// @ts-expect-error resolved override tuples are read-only
resolved.axis![0] = 1;
// @ts-expect-error resolved override scalar remains a number
const badResolved: number = resolved.axis;
// @ts-expect-error ARGB override does not accept arbitrary strings
family.overrides({ tint: 'red' });
void [mode, axis, offset, bounds, tint, enabled, vec3Value, vec2Value, vec4Value, intValue,
  intParameter, vec2Parameter, vec3Parameter, vec4Parameter,
  badDefaultLength, badDefaultType, badIntUnit, badVectorUnit, badRange, badResolved];

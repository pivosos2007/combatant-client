/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import type { UiMaterialMetadata, UiMaterialParameterMetadata } from '../../src/main/resources/assets/combatant/ui/api/ui.js';

function display(parameter: UiMaterialParameterMetadata): string {
  if (parameter.kind === 'float' || parameter.kind === 'int') {
    const value: number = parameter.defaultValue;
    const range: readonly [number, number] | null = parameter.range;
    return `${value} ${parameter.unit} ${range ?? ''}`;
  }
  if (parameter.kind === 'argb') return (parameter.defaultValue >>> 0).toString(16);
  if (parameter.kind === 'vec2' || parameter.kind === 'vec3' || parameter.kind === 'vec4') {
    const value: readonly number[] = parameter.defaultValue;
    const range: readonly [number, number] | null = parameter.range;
    return `${value.join(',')} ${parameter.unit} ${range ?? ''}`;
  }
  const enabled: boolean = parameter.defaultValue;
  return String(enabled);
}

const metadata: UiMaterialMetadata = {
  id: 'addon:material/example',
  parameters: [
    { name: 'customScalar', kind: 'float', defaultValue: 0.4, unit: 'FRACTION', range: [0, 1] },
    { name: 'customColor', kind: 'argb', defaultValue: -1, unit: 'ARGB', range: null },
    { name: 'customFlag', kind: 'bool', defaultValue: false, unit: 'VALUE', range: null },
  ],
  defaultInputs: { lighting: 'NONE', explicitBackdrop: false, materialTexture: false },
};
void metadata.parameters.map(display);
// @ts-expect-error Metadata is a snapshot, not mutable model state.
metadata.parameters[0].defaultValue = 1;
// @ts-expect-error Boolean defaults cannot be numbers.
const invalid: UiMaterialParameterMetadata = { name: 'flag', unit: 'VALUE', kind: 'bool', defaultValue: 1, range: null };
// @ts-expect-error Unsupported complex native values are not exposed by scalar authoring.
const texture: UiMaterialParameterMetadata = { name: 'texture', unit: 'VALUE', kind: 'texture', defaultValue: 'asset', range: null };
// @ts-expect-error ARGB metadata has no numeric range.
const invalidRange: UiMaterialParameterMetadata = { name: 'tint', unit: 'ARGB', kind: 'argb', defaultValue: -1, range: [0, 1] };
void [invalid, texture, invalidRange];

// @ts-expect-error Native float units cannot be invented by scripts.
const unknownUnit: UiMaterialParameterMetadata = { name: 'offset', unit: 'METRES', kind: 'float', defaultValue: 1, range: null };
// @ts-expect-error Native ARGB metadata is not a float parameter.
const wrongUnit: UiMaterialParameterMetadata = { name: 'tint', unit: 'SCALAR', kind: 'argb', defaultValue: -1, range: null };
// @ts-expect-error Lighting source is a closed native enum, not an arbitrary label.
const unknownLighting: UiMaterialMetadata = { ...metadata, defaultInputs: { ...metadata.defaultInputs, lighting: 'CUSTOM' } };
const lighting: 'NONE' | 'CAPTURED_SCENE' | 'CURRENT_TARGET' = metadata.defaultInputs.lighting;
void [unknownUnit, wrongUnit, unknownLighting, lighting];

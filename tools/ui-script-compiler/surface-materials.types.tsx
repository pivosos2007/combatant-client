/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, type UiRenderContext, type UiRenderFunction, type UiSurfaceMaterials }
  from '../../src/main/resources/assets/combatant/ui/api/ui.js';

type Props = { surfaceMaterials: string };
const render: UiRenderFunction<Props> = ctx => {
  const fromProps: string = ctx.props.surfaceMaterials;
  const snapshot = ctx.surfaceMaterials;
  const summary = snapshot === undefined ? 'absent'
    : snapshot.entries.length === 0 ? 'bound-empty'
    : `${snapshot.revision}:${snapshot.entries[0].material.id}`;
  return ui.fragment(<panel key="surface-context">
    <text>{fromProps}</text>
    <text>{summary}</text>
  </panel>);
};

const context: UiRenderContext<Props> = {
  frame: 1, time: 0, delta: 0, width: 100, height: 100,
  props: { surfaceMaterials: 'props field' },
  surfaceMaterials: { revision: 9007199254740993n, entries: [] },
};
const compact: UiSurfaceMaterials = { revision: 1, entries: [] };
// @ts-expect-error snapshot props remain read-only in a JSX render
context.props.surfaceMaterials = 'mutated';
// @ts-expect-error a context metadata record is not a props string
const conflict: string = context.surfaceMaterials;
// @ts-expect-error a JSX child cannot replace unknown metadata kinds
const bad = <panel>{compact.entries[0].material.unknown}</panel>;
void [render, conflict, bad];

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { settings, type UiSettingView } from '../../src/main/resources/assets/combatant/ui/api/settings.js';
import type { UiInt64, UiRenderContext } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import type { UiMountedActionRef } from '../../src/main/resources/assets/combatant/ui/api/actions.js';
const booleanView: UiSettingView<'boolean'> = { revision: 1n, committed: false, display:false, editing:false, writable:true };
const longView: UiSettingView<'long'> = { revision: 0, committed: 9007199254740993n, display:9007199254740993n, editing:false,writable:true };
const a: UiMountedActionRef<'toggle'> | undefined = settings.toggle(booleanView,'toggle')?.onClick;
const exact: UiInt64 | undefined = settings.read('long',longView)?.display;
export function render(ctx: UiRenderContext<{ flag: UiSettingView<'boolean'> | null }>) {
  return settings.toggle(ctx.props.flag,'toggle',1);
}
// @ts-expect-error a numeric view is not a boolean binding
settings.toggle(longView,'toggle');
// @ts-expect-error the declared kind fixes the scalar type
settings.read('string',longView);
// @ts-expect-error missing is distinct from explicitly unavailable
settings.read('boolean',undefined);
// @ts-expect-error unsupported native scalar kind
settings.read('color',booleanView);
// @ts-expect-error view is read-only
booleanView.committed = true;
// @ts-expect-error safe transport may return bigint
const numberOnly: number | undefined = exact;
void a; void numberOnly;

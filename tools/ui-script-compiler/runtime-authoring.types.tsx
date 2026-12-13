/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { ui, type UiRenderOutput, type UiRenderFunction, type UiInt64 } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import type { UiScriptComponent, UiScriptEntry, UiBuildTemplateModule, UiScriptDefaultExport } from '../../src/main/resources/assets/combatant/ui/api/runtime.js';
import type { UiActionMap, UiActionEvent } from '../../src/main/resources/assets/combatant/ui/api/actions.js';
import type { UiAssetRef } from '../../src/main/resources/assets/combatant/ui/api/assets.js';

interface Props {
    id: UiInt64;
    rows: { name: string }[];
    flags: readonly [boolean, string | null];
    missing?: number;
}
const render: UiRenderFunction<Props> = ctx => {
    const exact: UiInt64 = ctx.frame;
    const rows = ctx.props.rows.map(row => ui.text(row.name));
    // @ts-expect-error Snapshot fields are read-only.
    ctx.props.rows[0].name = 'bad';
    // @ts-expect-error Snapshot arrays are read-only.
    ctx.props.rows.push({name: 'bad'});
    const image: UiAssetRef = {assetType:'custom-provider', asset:'id', intrinsicWidth:12};
    const actions: UiActionMap = {click:'activate', secondaryClick:'alt', auxiliaryClick:'aux'};
    return ui.fragment(<panel disabled={true} pointerEvents="none" intrinsicWidth={12} events={actions}>{rows}</panel>,
        ui.image(image), ui.node('shape', {shape:'rect', intrinsicHeight:8}), ui.text(String(exact)));
};
const named: UiScriptComponent<Props> = {render};
const entry: UiScriptEntry<Props> = {default:named};
const defaultFn: UiScriptDefaultExport<Props> = render;
const legacy: UiBuildTemplateModule<Props> = {buildTemplate:render};
const valid: UiRenderOutput = [ui.panel(), ['text', false, null]];
const set = new Set([ui.panel()]);
const lowered: UiRenderOutput = ui.fragment(set);
// @ts-expect-error Raw iterable cannot cross the result packet.
const raw: UiRenderOutput = set;
// @ts-expect-error Nested raw iterable cannot cross the result packet either.
const badNested: UiRenderOutput = [set];
// @ts-expect-error Render is synchronous.
const badAsync: UiRenderFunction<Props> = async () => ui.panel();
// @ts-expect-error i64 is not always a number.
const badFrame: UiRenderFunction<Props> = ctx => ui.text(String(ctx.frame + 1));
// @ts-expect-error No canonical focus event.
const phantom: UiActionEvent = 'focus';
// @ts-expect-error Actions are references, not callbacks.
const callback: UiActionMap = {click: () => {}};
// @ts-expect-error Invalid pointer event mode.
ui.panel({pointerEvents:'bad'});
// @ts-expect-error Native intrinsic size is numeric.
ui.node('shape', {intrinsicWidth:'12'});
// @ts-expect-error No JavaScript dispose hook in the current binder.
const fake: UiScriptComponent<Props> = {render, dispose() {}};
void [entry, defaultFn, legacy, valid, lowered];

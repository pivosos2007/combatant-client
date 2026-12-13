/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, type UiActionRef, type UiNode } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { actions, type UiMountedActionRef, type UiActionMap } from '../../src/main/resources/assets/combatant/ui/api/actions.js';

const local: UiMountedActionRef<'toggle'> = actions.mounted('toggle');
const outer: UiMountedActionRef<'toggle'> = actions.mounted('toggle', { hops: 2, argument: 'module:enabled' });
const events: UiActionMap = { click: local, secondaryClick: outer };
const ref: UiActionRef = local;
export const direct: UiNode = ui.button({ key: 'direct', events });
export const alias: UiNode = ui.button({ key: 'alias', onClick: ref });
export const jsx = <button key="jsx" onClick={outer} />;
// @ts-expect-error a different local name
const wrong: UiMountedActionRef<'other'> = local;
// @ts-expect-error numeric input is not a local name
actions.mounted(1);
// @ts-expect-error hops are numeric
actions.mounted('toggle', { hops: '1' });
// @ts-expect-error arguments are opaque strings, not unimplemented typed payloads
actions.mounted('toggle', { argument: { enabled: true } });
// @ts-expect-error no registration or callback supplied by script
actions.mounted('toggle', { callback: () => true });

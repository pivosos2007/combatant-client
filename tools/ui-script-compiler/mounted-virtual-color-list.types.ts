/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { settingControl, type UiColorListEntry, type UiCatalogVirtualCompositeRowsProps,
  type UiVirtualCompositeRow } from '../../src/main/resources/assets/combatant/ui/api/setting-control.js';
import { settings, type UiCollectionRowPolicy } from '../../src/main/resources/assets/combatant/ui/api/settings.js';
import { control } from '../../src/main/resources/assets/combatant/ui/api/control.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
type Row = Readonly<{entry: UiColorListEntry; policy: UiCollectionRowPolicy; expanded: boolean}>;
const Button = control.defineButton('WindowAction', 'action', {present: () => ({children:ui.text('action')})});
const Window = settingControl.defineCompositeVirtualRows<Row, {selectedId?: string}>('color-list','mounted-color-list',2,{},
  row=>settings.collectionRowActions('color-list',row.data.entry,row.data.policy),
  (props,_scope,row)=>ui.text(String(props.selectedId===row.key)),
  (_props,_scope,_row,c)=>Button({key:c.key,onClick:c.onClick,disabled:c.disabled}));
declare const rows: readonly UiVirtualCompositeRow<Row>[];
const access = {available:true,writable:true,editing:false} as const;
const props: UiCatalogVirtualCompositeRowsProps<Row> = {access,rows};
Window({key:'virtualColors',...props,selectedId:'minecraft:stone'});
// @ts-expect-error projected window must not receive the full setting state
Window({key:'virtualColors',...props,state:null});
// @ts-expect-error compact access does not carry committed values
Window({key:'virtualColors',rows,access:{...access,committed:[]}});
// @ts-expect-error native source supplies data, not JS action members
const invalid: UiVirtualCompositeRow<Row> = {...rows[0],members:[]};
void invalid;

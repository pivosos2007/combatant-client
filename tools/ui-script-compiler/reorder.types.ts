/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { reorder } from '../../src/main/resources/assets/combatant/ui/api/reorder.js';
import type { UiReorderItem, UiReorderDefinition } from '../../src/main/resources/assets/combatant/ui/api/reorder.js';

type Item = UiReorderItem & { id: string | bigint; label: string };
type Context = { prefix: string };
const definition: UiReorderDefinition<Item, Context> = {
  presentItem: (item, context) => ui.text({text:context.prefix + item.label}),
  presentMove: props => ({children:props.context.prefix + props.direction}),
};
const items: readonly Item[] = [{id:1n,label:'item',canMoveEarlier:true,canMoveLater:false,
  onMoveEarlier:'@mounted.1.earlier',onMoveLater:'@mounted.1.later'}];
const List = reorder.define<Item, Context>('List', definition);
const Window = reorder.virtual<Item, Context>('index', definition);
List({key:'list',items,context:{prefix:'x'}});
Window({key:'window',items,context:{prefix:'x'},style:{width:120,height:40}});
// @ts-expect-error full source supplies move availability
List({key:'list',items:[{id:'a',label:'a',onMoveEarlier:'earlier',onMoveLater:'later'}],context:{prefix:'x'}});
// @ts-expect-error virtual owner owns scroll structure
Window({key:'window',items,context:{prefix:'x'},style:{overflow:'hidden'}});
// @ts-expect-error context is required by definition
List({key:'list',items});
// @ts-expect-error virtual rows cannot be supplied by children
Window({key:'window',items,context:{prefix:'x'},children:ui.text({text:'x'})});

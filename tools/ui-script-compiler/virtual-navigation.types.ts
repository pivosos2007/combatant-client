/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { choice } from '../../src/main/resources/assets/combatant/ui/api/choice.js';
import { virtualNavigation } from '../../src/main/resources/assets/combatant/ui/api/virtual-navigation.js';
import type { UiVirtualNavigationDeclaration, UiVirtualSelectionView } from '../../src/main/resources/assets/combatant/ui/api/virtual-navigation.js';
const path = virtualNavigation.focusTarget([{key:'exact',type:'button'}, {key:'',type:'input_text'}]);
const decl: UiVirtualNavigationDeclaration = {axis:'y',focusTarget:path};
const view: UiVirtualSelectionView = virtualNavigation.selectionView({generation:9007199254740993n,revision:0,key:null});
// @ts-expect-error canonical native kind only
virtualNavigation.focusTarget([{key:'a',type:'input-text'}]);
// @ts-expect-error no child ordinal
virtualNavigation.focusTarget([{key:0,type:'button'}]);
// @ts-expect-error immutable path
path.path.push({key:'a',type:'button'});
// @ts-expect-error row-root key, not typed data ID
virtualNavigation.selectionView({generation:1,revision:0,key:5n});
// @ts-expect-error receipt projection is read-only
view.key = 'other';
void decl;

const Single = choice.virtual('native:single','single',{present: p=>({children:String(p.item.id)})});
const Multiple = choice.virtual('native:multiple','multiple',{present: p=>({children:String(p.item.id)})});
const props = {key:'viewport',items:[{id:1n,onClick:'act'}]};
Single({...props,selectionView:view});
Single({...props,selectionView:null});
Single({...props,selected:1n});
Multiple({...props,selected:[1n]});
// @ts-expect-error exactly one selection source
Single({...props,selectionView:view,selected:1n});
// @ts-expect-error no implicit selection source
Single(props);
// @ts-expect-error native viewport selection is single only
Multiple({...props,selectionView:view});

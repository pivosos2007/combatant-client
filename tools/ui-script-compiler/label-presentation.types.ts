/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { presentation } from '../../src/main/resources/assets/combatant/ui/api/presentation.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
const Label = presentation.defineLabel('label', {styles:{root:{gap:8},content:{flexShrink:1}}});
Label({key:'status',children:'Available',slots:{leading:ui.circle({fill:'#FF008800'}),trailing:ui.text('!')}});
Label({key:'pair',children:'Value',style:{flexDirection:'column'},regionStyles:{leading:{width:80}}});
// @ts-expect-error actions are not a passive label slot
Label({children:'Value',slots:{actions:ui.text('Action')}});
// @ts-expect-error root overrides use the root style prop
Label({children:'Value',regionStyles:{root:{width:80}}});
// @ts-expect-error unknown label region
presentation.defineLabel('label',{styles:{body:{width:80}}});

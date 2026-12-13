/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { progress } from '../../src/main/resources/assets/combatant/ui/api/progress.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
const view = progress.project(25,0,100);
if (view.mode === 'determinate') {
  const fraction: number = view.fraction;
  progress.linear({key:'linear',width:100,height:6,fraction,track:'#333333',fill:'#ffffff'});
} else {
  const fraction: null = view.fraction;
  progress.radial({key:'arc',size:40,thickness:4,fraction,track:'#333333',fill:'#ffffff',
    sample:{startAngle:20,sweepAngle:90}});
}
progress.surface({key:'loading',width:100,height:30,direction:'column',gap:4,
  children:ui.text('Loading')});
// @ts-expect-error indeterminate sample cannot be attached to a determinate value
progress.linear({key:'bad',width:100,height:6,fraction:.3,track:'#333333',fill:'#ffffff',segment:{start:0,end:1}});
// @ts-expect-error unknown progress mode is not represented by undefined
progress.project(undefined);
// @ts-expect-error immutable view
view.fraction = 1;

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/* Spectrum 2-inspired implementation; not Adobe source code. */
// TODO: Compose shared status presentation with Spectrum indicators and text; keep domain status calculation outside the component.
import { SpectrumFoundation } from './foundation.js';
export class SpectrumStatusLight {
  static render(props={}) {
    const key=ui.str(props.key,'s2:status'),p=SpectrumFoundation.colors(props.colors);
    const tone={positive:'#FF4CAF82',notice:'#FFF6B44D',negative:p.danger,
      informative:p.accent,neutral:p.muted}[props.variant]||p.muted;
    const w=Math.max(70,ui.num(props.width,160));
    return SpectrumFoundation.surface(key,w,28,[
      SpectrumFoundation.rect(`${key}:dot`,1,9,10,10,5,tone),
      SpectrumFoundation.text(`${key}:label`,props.label||'Status',19,0,w-19,28,{size:16})
    ]);
  }
}

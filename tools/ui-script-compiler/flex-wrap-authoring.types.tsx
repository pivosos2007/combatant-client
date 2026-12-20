/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { ui, type UiInlineStyle, type UiNode } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { layout, type UiFlowProfile, type UiLayoutProfile } from '../../src/main/resources/assets/combatant/ui/api/layout.js';

const flow: UiFlowProfile = { direction: 'row', gap: 4, lineGap: 6, wrap: 'wrap',
  align: 'center', justify: 'space-around', alignContent: 'space-evenly' };
const wrapped: UiInlineStyle = { flexWrap: 'wrap', lineGap: 6, alignSelf: 'center', alignContent: 'space-between' };
const profile: UiLayoutProfile = { alignSelf: 'end', flow };
const direct: UiNode = ui.panel({ key: 'wrap', flexWrap: 'wrap', gap: 4, lineGap: 6,
  alignSelf: 'center', alignContent: 'space-around', style: wrapped }, ui.shape({ key: 'child', alignSelf: 'stretch' }));
const jsx = <panel flexWrap="wrap" gap={4} lineGap={6} alignSelf="center" alignContent="space-evenly">
  <shape alignSelf="end" />
</panel>;
ui.modify(direct, layout.flow(flow));
ui.modify(direct, layout.profile(profile));
ui.modify(direct, layout.flow({ direction: 'column', wrap: 'nowrap', lineGap: 0, justify: 'evenly', alignContent: 'center' }));
ui.modify(direct, layout.profile({ alignSelf: 'start' }));
ui.modify(direct, layout.responsive({ flow: { ...flow, justify: 'between' } }, [
  { minWidth: 100, layout: { flow: { wrap: 'nowrap', alignContent: 'around' }, alignSelf: 'center' } },
])(100));
ui.modify(direct, layout.adaptive({ flow }, [{ minHeight: 50, layout: { flow: { lineGap: 2 }, alignSelf: 'stretch' } }])(100, 50));

// @ts-expect-error wrap-reverse is not an admitted native wrap mode
ui.panel({ style: { flexWrap: 'wrap-reverse' } });
// @ts-expect-error baseline is not admitted for align-content
ui.panel({ alignContent: 'baseline' });
// @ts-expect-error justifyContent does not accept stretch
ui.panel({ style: { justifyContent: 'stretch' } });
// @ts-expect-error lineGap is numeric
ui.panel({ lineGap: '6' });
// @ts-expect-error flow wrap rejects reverse mode
layout.flow({ direction: 'row', wrap: 'wrap-reverse' });
// @ts-expect-error alignSelf profile only admits the native alignment enum
layout.profile({ alignSelf: 'between' });
// @ts-expect-error alignSelf profile takes the canonical enum, not arbitrary strings
layout.profile({ alignSelf: 'flex-start' });
void jsx;

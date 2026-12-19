/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { richText, type UiTextSpan, type UiTextDocument } from '../../src/main/resources/assets/combatant/ui/api/rich-text.js';
import { paint } from '../../src/main/resources/assets/combatant/ui/api/paint.js';
import type { UiTextNode } from '../../src/main/resources/assets/combatant/ui/api/ui.js';

const spans: readonly UiTextSpan[] = ['Hello ', { text: 'world', style: { color: '#FF7788' } }];
const document: UiTextDocument = richText.compose(spans, { fontRole: 'body', fontSize: 14, color: '#FF7788' });
const node: UiTextNode = richText.node(document, { key: 'label', class: 'body', style: {
  width: 150, whiteSpace: 'normal', textOverflow: 'ellipsis', maxLines: 2
} });
void node;
richText.node(richText.compose(['plain']), { paint: paint.linear('#112233', '#445566') });
const run = document.runs[0]!;
const offset: number = run.start;
void offset;
// @ts-expect-error document ranges are immutable
run.end = 1;
// @ts-expect-error documents cannot be manually forged
richText.node({ text: '', runs: [], defaults: {} });
// @ts-expect-error inline widgets need native attributed layout
richText.compose([{ text: 'x', widget: node }]);
// @ts-expect-error decoration is not native run style
richText.compose([{ text: 'x', style: { underline: true } }]);
// @ts-expect-error only integer numeric weight is accepted by the format contract
richText.compose(['x'], { fontWeight: 'bold' });
// @ts-expect-error text paint is not a corner fill
richText.node(document, { paint: paint.corners('#000000', '#111111', '#222222', '#333333') });
// @ts-expect-error no child nodes are accepted
richText.node(document, { children: [node] });

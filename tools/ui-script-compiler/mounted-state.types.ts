/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import type { UiRenderContext, UiInt64 } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { mounted, type UiMountedProps } from '../../src/main/resources/assets/combatant/ui/api/mounted.js';

const read = mounted.define({ count: 'long', amount: 'double', enabled: 'boolean',
  language: 'locale', palette: 'theme', density: 'density', font: 'typography', motion: 'reducedMotion', preview: 'preview' });
type Props = UiMountedProps<typeof read>;
const boot: Props = { count: 9007199254740993n, amount: 0, enabled: true, language: 'und',
  palette: '', density: '', font: '', motion: false, preview: false };
export function render(ctx: UiRenderContext<Props & { unrelated: string }>) {
  const count: UiInt64 = read.count(ctx.props);
  const amount: number = read.amount(ctx.props);
  const enabled: boolean = read.enabled(ctx.props);
  const language: string = read.language(ctx.props);
  return { type: 'text', text: `${count}:${amount}:${enabled}:${language}` };
}
read.count(boot);
read.count({ count: 42 });
read.motion({ motion: false });
// @ts-expect-error a field name must be declared
read.unknown(boot);
// @ts-expect-error missing field
read.count({ enabled: true });
// @ts-expect-error no implicit coercion
read.count({ count: '42' });
// @ts-expect-error double does not accept bigint
read.amount({ amount: 1n });
// @ts-expect-error exact i64 may be bigint
const unsafe: number = read.count(boot);
// @ts-expect-error readonly projected field
boot.enabled = false;
// @ts-expect-error no setter is exposed
read.enabled.set(false);
// @ts-expect-error declaration is immutable
read.count = () => 1;
const narrow = mounted.define({ count: 'int', amount: 'float' });
const count: number = narrow.count({ count: 42 });
const amount: number = narrow.amount({ amount: 0.5 });
void count;
void amount;
// @ts-expect-error unknown native mounted kind
mounted.define({ count: 'vector' });

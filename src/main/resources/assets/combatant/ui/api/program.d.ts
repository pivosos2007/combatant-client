/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiNodeType } from './ui.js';

type Expression = { readonly $: string };
type Template = { readonly k: 'node' | 'each' | 'if' | 'group' | 'value' };
type Children = Template | Expression | string | number | false | null | undefined | readonly Children[];
type Fields = Readonly<Record<string, unknown>>;
type NodeInit = Fields & {
  key?: string | Expression;
  style?: Fields;
  children?: Children;
};
type Factory = (init?: NodeInit, ...children: Children[]) => Template;
type NodeFactory = 'root' | 'panel' | 'row' | 'column' | 'stack' | 'text' | 'image' | 'svg'
  | 'shape' | 'button' | 'scroll' | 'spacer' | 'item' | 'divider' | 'canvas';
type Unary = 'neg' | 'plus' | 'floor' | 'ceil' | 'round' | 'abs' | 'not' | 'bool' | 'str' | 'num'
  | 'trim' | 'upper' | 'lower' | 'len' | 'themeEffects' | 'paintSolid' | 'paintStroke' | 'colorNormalize';
type Binary = 'add' | 'sub' | 'mul' | 'div' | 'mod' | 'eq' | 'neq' | 'strictEq' | 'strictNeq'
  | 'lt' | 'lte' | 'gt' | 'gte' | 'startsWith' | 'endsWith' | 'includes' | 'indexOf' | 'split'
  | 'get' | 'index' | 'withOpacity';
type Collection = 'map' | 'filter' | 'find' | 'findIndex' | 'some' | 'every' | 'flatMap';
type Iteratee<T> = (item: Expression, index: Expression) => T;

/** Callbacks build descriptors once. Collection locals and inputs resolve when the program runs. */
export type UiProgramBuilder = Record<NodeFactory, Factory>
  & Record<Unary, (value: unknown) => Expression>
  & Record<Binary, (left: unknown, right: unknown) => Expression>
  & Record<'min' | 'max' | 'and' | 'or' | 'coalesce' | 'concat', (...values: unknown[]) => Expression>
  & Record<Collection, (list: unknown, body: Iteratee<unknown>) => Expression>
  & {
    input(...path: (string | number)[]): Expression;
    input(path: readonly (string | number)[]): Expression;
    literal<T>(value: T): T;
    clamp(value: unknown, min?: unknown, max?: unknown): Expression;
    select(test: unknown, whenTrue: unknown, whenFalse: unknown): Expression;
    fmt(value: unknown, digits?: unknown, fallback?: unknown): Expression;
    slice(value: unknown, start?: unknown, end?: unknown): Expression;
    join(list: unknown, separator?: unknown): Expression;
    toStringRadix(value: unknown, radix?: unknown): Expression;
    toFixed(value: unknown, digits?: unknown): Expression;
    parseInt(value: unknown, radix?: unknown): Expression;
    mixColor(from: unknown, to: unknown, amount: unknown): Expression;
    paintLinear(from: unknown, to: unknown, angle?: unknown, phase?: unknown): Expression;
    paintCorners(a: unknown, b: unknown, c: unknown, d: unknown): Expression;
    reduce(list: unknown, body: (acc: Expression, item: Expression, index: Expression) => unknown,
           initial?: unknown): Expression;
    each(list: unknown, body: Iteratee<Children>): Template;
    when(test: unknown, thenFn: () => Children, elseFn?: () => Children): Template;
    group(...items: Children[]): Template;
    node(type: UiNodeType, init?: NodeInit, children?: readonly Children[]): Template;
    absolute(x: unknown, y: unknown, width: unknown, height: unknown, extra?: Fields): Fields;
    inset(init?: Fields): Fields;
    merge(...parts: Fields[]): Fields;
    style(...parts: Fields[]): Fields;
  };

export declare function defineProgram(build: (builder: UiProgramBuilder) => Children): {
  readonly format: 'combatant-ui-retained-v1';
  readonly locals: number;
  readonly root: readonly Template[];
};

export declare const program: { readonly define: typeof defineProgram };

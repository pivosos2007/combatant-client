/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiInlineStyle, UiTextNode } from './ui.js';
import type { UiResolvedColor, UiSolidFill, UiLinearFill } from './paint.js';

/** Sparse run overrides. Omission inherits the document defaults, then the native paragraph style.
 * Size is a logical float >= 0.18, weight an integer in [1,1000], color alpha-first #AARRGGBB
 * or opaque #RRGGBB. A requested family/weight may resolve through the native font fallback.
 */
export type UiTextRunFormat = Readonly<{
  fontRole?: NonNullable<UiInlineStyle['fontRole']>;
  fontFamily?: string;
  fontWeight?: number;
  fontStyle?: NonNullable<UiInlineStyle['fontStyle']>;
  fontSize?: number;
  color?: UiResolvedColor;
}>;

/** Text in source order. Empty text contributes no run; no markup is parsed. */
export type UiTextSpan = string | Readonly<{ text: string; style?: UiTextRunFormat }>;

/** Half-open UTF-16 range with normalized effective sparse declarations.
 * Not a measured range or a valid caret/grapheme boundary guarantee.
 */
export type UiTextRun = Readonly<{ start: number; end: number; style: UiTextRunFormat }>;

declare const textDocumentBrand: unique symbol;
/** Composed detached data, valid for lowering in the creating module instance.
 * The text is verbatim, not the result of native whitespace, shaping or privacy transforms.
 * Explicitly use text for an unformatted projection; never silently discard mixed run styles.
 */
export type UiTextDocument = Readonly<{
  readonly [textDocumentBrand]: true;
  text: string;
  runs: readonly UiTextRun[];
  defaults: UiTextRunFormat;
}>;

/** Whole-node options consumed by the ordinary native TEXT route.
 * Paint is line-local for a linear fill and inherits native text-paint limitations.
 * Explicit color and paint cannot be combined. Uniform run fields override paragraph style.
 */
export type UiRichTextNodeInit = Readonly<{
  key?: string;
  class?: string;
  style?: UiInlineStyle;
  paint?: UiSolidFill | UiLinearFill;
}>;

export declare const richText: Readonly<{
  /** Composes at most 4096 spans and 1,048,576 UTF-16 units. Adjacent equal styles
   * are merged, preserving exact source offsets. No native document or layout state is created. */
  compose(spans: readonly UiTextSpan[], defaults?: UiTextRunFormat): UiTextDocument;
  /** Lowers one uniform effective run (or an empty document) to a single native TEXT node.
   * Mixed styles throw; native attributed text layout is not yet available. No JS metrics,
   * line breaking, per-span positioning, inline widgets, selection or editor lifecycle. */
  node(document: UiTextDocument, init?: UiRichTextNodeInit): UiTextNode;
}>;

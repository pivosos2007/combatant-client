/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/*
 * Shared abstract UI kit component base. Both Spectrum 2 and Material 3 derive their
 * component skins from this single implementation; kits contribute tokens and geometry
 * data only and never author unique component presentation logic.
 */
import { ui } from '../../ui.js';
import {
  column, icon as glyph, kitMotions, kitPalette, kitTheme, row, text as baseText, textStyle,
  withOpacity,
} from './base.js';
import { fieldFocusAction, fieldTextModel } from './field.js';

const N = (value, fallback) => Math.max(0, ui.num(value, fallback));
const STATE_MOTIONS = Object.freeze({
  hover: { durationMs: 150, easing: 'ease-out-cubic' },
  press: { durationMs: 110, easing: 'ease-out-cubic' },
  selected: { durationMs: 170, easing: 'ease-out-cubic' },
  focus: kitMotions.focus,
  focusVisible: { durationMs: 110, easing: 'ease-out-cubic' },
});

function leadingFor(size) {
  return size >= 32 ? 40 : size >= 24 ? 32 : size >= 18 ? 26 : size >= 16 ? 24
    : size >= 14 ? 20 : 16;
}

function contentRow(key, children, style = {}) {
  return row({ key, interactive: false, pointerEvents: 'none',
    style: { width: 'fill', height: 'fill', alignItems: 'center', ...style } }, children);
}

function flowColumn(key, children, style = {}) {
  return column({ key, interactive: false, pointerEvents: 'none',
    style: { width: 'fill', height: 'fill', alignItems: 'stretch', justifyContent: 'start', ...style } },
  children);
}

/**
 * Root of the shared component abstraction. Concrete kit skins inherit from this
 * base (directly or through a family base) and contribute only tokens/config.
 */
export class AbstractComponent {
  static skin = Object.freeze({});
  static key(props, fallback) {
    return typeof props?.key === 'string' && props.key.length > 0 ? props.key : fallback;
  }
  static motion(name, fallback) {
    const profile = this.skin?.motions ?? {};
    return profile[name] ?? fallback;
  }
  static place(node, x, y, w, h, extra = {}) {
    return ui.modify(node, ui.styleModifier(ui.absolute(x, y, w, h, extra)));
  }
  static palette(props, defaults, label) {
    return kitPalette(defaults, props?.colors, label);
  }
}
/** Interactive action family base (buttons, links, toggles, chips). */
export class AbstractActionComponent extends AbstractComponent {}
/** Selection control family base (checkbox, radio, switch, segmented choice). */
export class AbstractSelectionComponent extends AbstractComponent {}
/** Form input family base (text/number/search/color fields and sliders). */
export class AbstractFieldComponent extends AbstractComponent {}
/** Top-layer surface family base (dialog, menu, popover, tooltip, toast). */
export class AbstractOverlayComponent extends AbstractComponent {}
/** Navigation family base (tabs, navigation, breadcrumbs, tree, disclosure). */
export class AbstractNavigationComponent extends AbstractComponent {}
/** Passive display family base (cards, badges, progress, avatars, swatches). */
export class AbstractSurfaceComponent extends AbstractComponent {}
/** Collection/data family base (list/card views, tables, calendars). */
export class AbstractCollectionComponent extends AbstractComponent {}

export class AbstractKit extends AbstractComponent {
  static kitLabel = 'UI kit';
  static dark = Object.freeze({});
  static theme = kitTheme;
  static font = 'SourceSans3';
  static colors(custom = {}) {
    return kitPalette(this.dark, custom, `${this.kitLabel} colors`);
  }
static flowText(key, value, {
  size = 14, color, align = 'left', medium = false, wrap = false, lines = 2,
  reactive, style = {}, verticalAlign,
} = {}) {
  const leading = leadingFor(size);
  const textColor = color ?? this.dark.onSurface;
  return baseText(key, String(value ?? ''), {
    fontFamily: this.font, size, lineHeight: leading, weight: medium ? 500 : 400,
    color: textColor, align, wrap, maxLines: wrap ? lines : 1,
    verticalAlign: verticalAlign ?? (wrap ? 'top' : 'center'),
    style,
    ...(reactive ? { colorReactive: reactive, stateSource: 'parent' } : {}),
  });
  }

  static shape(key, x, y, w, h, radius, fill, stroke, strokeWidth = 0, extra = {}) {
    return ui.roundedRect({ key, x, y, w, h, radius, fill, stroke, strokeWidth,
      interactive: false, pointerEvents: 'none', ...extra });
  }
  /** Analytic per-corner shape. Unlike roundedRect, box honours four independent corners. */
  static cornerBox(key, x, y, w, h, radii, fill, stroke, strokeWidth = 0, extra = {}) {
    const [tl, tr, br, bl] = radii;
    return ui.shape({ key, shape: 'box', style: ui.absolute(x, y, w, h), radius: 0,
      cornerTL: { kind: 'rounded', radius: tl }, cornerTR: { kind: 'rounded', radius: tr },
      cornerBR: { kind: 'rounded', radius: br }, cornerBL: { kind: 'rounded', radius: bl },
      fill, stroke, strokeWidth, interactive: false, pointerEvents: 'none', ...extra });
  }
  /** Absolute static text helper retained for the dev catalog and leaf overlay placement. */
  static text(key, text, x, y, w, h, opts = {}) {
    const size = ui.num(opts.size, 14);
    const leading = leadingFor(size);
    const color = opts.color ?? this.dark.onSurface;
    return ui.text({
      key, text: String(text ?? ''), color,
      ...(opts.textOffsetX ? { textOffsetX: opts.textOffsetX } : {}),
      ...(opts.reactive ? { colorReactive: opts.reactive, stateSource: 'parent' } : {}),
      verticalAlign: opts.verticalAlign ?? 'center', interactive: false, pointerEvents: 'none',
      style: ui.absolute(x, y, w, h, {
        ...textStyle({ fontFamily: this.font, size, lineHeight: leading,
          weight: opts.medium === false ? 400 : 500, strong: false,
          color, align: opts.align ?? 'center' }),
        ...(opts.style ?? {}),
      }),
    });
  }
  /** Shared flow text helper used by rewritten components. */
  static label(key, value, options = {}) {
    return this.flowText(key, value, options);
  }
  static surface(key, w, h, content, props = {}) {
    return ui.stack({ key, style: { width: w, height: h }, interactive: false,
      pointerEvents: 'none', ...props, children: content });
  }
  /** Retained ripple surface; start/origin/release are owned by CombatantInput. */
  static ripple(key, w, h, radius, tint) {
    return ui.panel({ key: `${key}:ripple`, interactive: false, pointerEvents: 'none',
      stateSource: 'parent', materialRippleSurface: true, rippleCornerRadius: radius,
      rippleColor: tint, style: ui.absolute(0, 0, w, h, { borderRadius: radius }), children: [] });
  }
  static elevation(key, w, h, radius, level = 1) {
    const blur = level >= 3 ? 16 : level >= 2 ? 12 : 8;
    return ui.panel({ key, interactive: false, pointerEvents: 'none', stateSource: 'parent',
      shadowColorReactive: { base: '#FF000000', alphaBase: level >= 3 ? .31 : .23,
        alphaTerms: { hover: .09, press: -.06 } },
      style: ui.absolute(0, 0, w, h, { borderRadius: radius, shadowColor: '#FF000000',
        shadowBlur: blur, shadowInnerAlpha: .32 }), children: [] });
  }
  static action(key, w, h, layers, content, props = {}) {
    const disabled = !!props.disabled;
    if (props.reducedMotion !== undefined && typeof props.reducedMotion !== 'boolean') {
      throw new TypeError('Material 3 reducedMotion must be boolean.');
    }
    const baseMotions = { ...STATE_MOTIONS, ...(props.stateMotions ?? {}) };
    const motions = props.reducedMotion === true ? Object.fromEntries(Object.entries(baseMotions)
      .map(([signal, motion]) => [signal, { ...motion, durationMs: 0 }])) : baseMotions;
    const children = [
      ...layers,
      ...content,
      ...(props.focusVisible && !disabled
        ? [this.shape(`${key}:focus-ring`, -3, -3, w + 6, h + 6,
            Math.min(h / 2 + 3, 28), '#00000000',
            this.colors(props.colors).primary, 2)]
        : []),
    ];
    const hasClick = !disabled && typeof props.onClick === 'string' && props.onClick.trim().length > 0;
    return ui.button({
      key,
      style: {
        width: w, height: h, display: 'flex', flexDirection: 'row',
        alignItems: 'center', justifyContent: 'center', gap: 0,
        cursor: disabled ? 'default' : 'pointer', ...(props.style ?? {}),
      },
      interactive: true, disabled,
      stateValues: { disabled, selected: !!props.selected, ...(props.stateValues ?? {}) },
      stateMotions: motions,
      ...(hasClick ? { onClick: props.onClick } : {}),
      materialRipple: !!props.materialRipple && !disabled,
      children,
    });
  }
  static stateLayer(key, w, h, radius, fg, disabled = false) {
    return this.shape(key, 0, 0, w, h, radius, '#00000000', undefined, 0, {
      fillReactive: { base: fg, alphaBase: 0, alphaTerms: disabled ? {} : { hover: .08, press: .10 } },
      stateSource: 'parent',
    });
  }
  static button(props = {}) {
    const key = ui.str(props.key, 'm3-button'), variant = ui.str(props.variant, 'filled').toLowerCase();
    const p = this.colors(props.colors), disabled = !!props.disabled;
    const label = ui.str(props.label, 'Button');
    const width = Math.max(64, N(props.width, Math.max(84, 40 + label.length * 9))), height = 40;
    const fill = variant === 'filled' ? p.primary : variant === 'tonal' ? p.secondaryContainer
      : variant === 'elevated' ? p.surfaceContainerLow : '#00000000';
    const fg = variant === 'filled' ? p.onPrimary : variant === 'tonal' ? p.onSecondaryContainer
      : p.primary;
    const bg = disabled ? (variant === 'outlined' || variant === 'text' ? '#00000000' : '#1FFFFFFF') : fill;
    const foreground = disabled ? '#61FFFFFF' : fg;
    const layers = [
      ...(variant === 'elevated' && !disabled
        ? [this.elevation(`${key}:elevation`, width, height, 20, 1)] : []),
      this.shape(`${key}:container`, 0, 0, width, height, 20, bg,
        variant === 'outlined' ? (disabled ? '#61FFFFFF' : p.outline) : undefined,
        variant === 'outlined' ? 1 : 0),
      this.stateLayer(`${key}:state`, width, height, 20, foreground, disabled),
      this.ripple(key, width, height, 20, foreground),
    ];
    const content = [contentRow(`${key}:content`, [
      this.flowText(`${key}:text`, label, { size: 14, medium: true, color: foreground, align: 'center',
        style: { flexGrow: 1, flexShrink: 1, minWidth: 0, textAlign: 'center' } }),
    ], { paddingLeft: 12, paddingRight: 12, justifyContent: 'center' })];
    return this.action(key, width, height, layers, content,
      { ...props, materialRipple: true });
  }
  static iconButton(props = {}) {
    const key = ui.str(props.key, 'm3-icon-button'), p = this.colors(props.colors);
    const variant = ui.str(props.variant, 'standard'), selected = !!props.selected;
    const filled = variant === 'filled' || variant === 'filledTonal';
    const bg = variant === 'filled' ? p.primary : variant === 'filledTonal' ? p.secondaryContainer
      : selected ? p.primary : '#00000000';
    const fg = variant === 'filled' ? p.onPrimary : variant === 'filledTonal' ? p.onSecondaryContainer
      : selected ? p.onPrimary : p.onSurfaceVariant;
    const layers = [
      this.shape(`${key}:bg`, 0, 0, 40, 40, 20, bg,
        variant === 'outlined' ? p.outline : undefined, variant === 'outlined' ? 1 : 0),
      this.stateLayer(`${key}:state`, 40, 40, 20, fg, !!props.disabled),
      this.ripple(key, 40, 40, 20, fg),
    ];
    const content = [glyph(`${key}:icon`, ui.str(props.icon, 'check'), { tint: fg, width: 20, height: 20 })];
    return this.action(key, 40, 40, layers, content, { ...props, materialRipple: true });
  }
  static fab(props = {}) {
    const key = ui.str(props.key, 'm3-fab'), p = this.colors(props.colors);
    const extended = !!props.label, w = extended ? Math.max(104, N(props.width, 148)) : 56;
    const surface = ui.str(props.variant, 'primary') === 'surface';
    const bg = surface ? p.surfaceContainerHigh : p.primaryContainer;
    const fg = surface ? p.primary : p.onPrimaryContainer;
    const layers = [
      this.elevation(`${key}:elevation`, w, 56, 16, 3),
      this.shape(`${key}:bg`, 0, 0, w, 56, 16, bg),
      this.stateLayer(`${key}:state`, w, 56, 16, fg, !!props.disabled),
      this.ripple(key, w, 56, 16, fg),
    ];
    const content = extended
      ? [contentRow(`${key}:content`, [
          glyph(`${key}:icon`, ui.str(props.icon, 'user-plus'), { tint: fg, width: 24, height: 24 }),
          this.flowText(`${key}:label`, props.label, { size: 14, medium: true, color: fg, align: 'left',
            style: { flexGrow: 1, flexShrink: 1, minWidth: 0 } }),
        ], { paddingLeft: 16, paddingRight: 12, gap: 8, justifyContent: 'start', alignItems: 'center' })]
      : [glyph(`${key}:icon`, ui.str(props.icon, 'user-plus'), { tint: fg, width: 24, height: 24 })];
    return this.action(key, w, 56, layers, content, { ...props, materialRipple: true });
  }
  static switch(props = {}) {
    const key = ui.str(props.key, 'm3-switch'), p = this.colors(props.colors);
    const selected = !!props.selected, disabled = !!props.disabled;
    const handleSize = selected ? 24 : 16, hx = selected ? 52 - 4 - handleSize : 8;
    const layers = [
      this.shape(`${key}:track`, 0, 0, 52, 32, 16,
        p.surfaceContainerHighest, p.outline, 2, {
          fillReactive: { base: p.surfaceContainerHighest, mix: p.primary, mixTerms: { selected: 1 } },
          strokeReactive: { base: p.outline, alphaBase: 1, alphaTerms: { selected: -1 } },
          stateSource: 'parent',
        }),
      this.shape(`${key}:handle`, hx, (32 - handleSize) / 2, handleSize, handleSize,
        handleSize / 2, p.outline, undefined, 0, {
          fillReactive: { base: p.outline, mix: p.onPrimary, mixTerms: { selected: 1 } },
          stateSource: 'parent',
        }),
      ...(selected && props.icons
        ? [glyph(`${key}:check`, 'check', { tint: p.onPrimaryContainer, width: 16, height: 12,
            style: ui.absolute(hx + 4, 10, 16, 12) })]
        : []),
      this.stateLayer(`${key}:hover`, 52, 32, 16, p.primary, disabled),
    ];
    return this.action(key, 52, 32, layers, [], props);
  }
  static checkbox(props = {}) {
    const key = ui.str(props.key, 'm3-checkbox'), p = this.colors(props.colors);
    const selected = !!props.selected, indeterminate = !!props.indeterminate;
    const active = selected || indeterminate;
    const layers = [
      this.shape(`${key}:halo`, 0, 0, 40, 40, 20, '#00000000', undefined, 0, {
        fillReactive: { base: p.onSurface, alphaBase: 0, alphaTerms: { hover: .08, press: .1 } },
        stateSource: 'parent',
      }),
      this.shape(`${key}:box`, 11, 11, 18, 18, 2, p.primary, p.onSurfaceVariant, 2, {
        fillReactive: { base: p.primary, alphaBase: 0, alphaTerms: { selected: 1 } },
        strokeReactive: { base: p.onSurfaceVariant, mix: p.primary, mixTerms: { selected: 1 } },
        stateSource: 'parent',
      }),
      ...(active ? [glyph(`${key}:mark`, indeterminate ? 'minus' : 'check',
        { tint: p.onPrimary, style: ui.absolute(13, 13, 14, 14) })] : []),
    ];
    return this.action(key, 40, 40, layers, [], { ...props, stateValues: { indeterminate } });
  }
  static radio(props = {}) {
    const key = ui.str(props.key, 'm3-radio'), p = this.colors(props.colors);
    const selected = !!props.selected, c = selected ? p.primary : p.onSurfaceVariant;
    const layers = [
      this.shape(`${key}:hover`, 0, 0, 40, 40, 20, '#00000000', undefined, 0, {
        fillReactive: { base: c, alphaBase: 0, alphaTerms: { hover: .08, press: .1 } },
        stateSource: 'parent',
      }),
      this.shape(`${key}:ring`, 10, 10, 20, 20, 10, '#00000000', p.onSurfaceVariant, 2, {
        strokeReactive: { base: p.onSurfaceVariant, mix: p.primary, mixTerms: { selected: 1 } },
        stateSource: 'parent',
      }),
      this.shape(`${key}:dot`, 15, 15, 10, 10, 5, p.primary, undefined, 0, {
        fillReactive: { base: p.primary, alphaBase: 0, alphaTerms: { selected: 1 } },
        stateSource: 'parent',
      }),
    ];
    return this.action(key, 40, 40, layers, [], props);
  }
  static chip(props = {}) {
    const key = ui.str(props.key, 'm3-chip'), p = this.colors(props.colors);
    const label = ui.str(props.label, 'Filter'), variant = ui.str(props.variant, 'filter');
    const selected = !!props.selected;
    const icon = props.icon || (variant === 'filter' && selected ? 'check' : null);
    const width = Math.max(70, N(props.width, 44 + label.length * 8));
    const fg = p.onSurface;
    const layers = [
      this.shape(`${key}:bg`, 0, 0, width, 32, 8, p.secondaryContainer, p.outline, 1, {
        fillReactive: { base: p.secondaryContainer, alphaBase: 0, alphaTerms: { selected: 1 } },
        strokeReactive: { base: p.outline, alphaBase: 1, alphaTerms: { selected: -1 } },
        stateSource: 'parent',
      }),
      this.stateLayer(`${key}:state`, width, 32, 8, fg, !!props.disabled),
    ];
    const content = [contentRow(`${key}:content`, [
      ...(icon ? [glyph(`${key}:icon`, icon, { tint: fg, width: 18, height: 18 })] : []),
      this.flowText(`${key}:label`, label, { size: 14, medium: true, color: fg, align: 'center',
        style: { flexGrow: 1, flexShrink: 1, minWidth: 0, textAlign: 'center' } }),
    ], { paddingLeft: 8, paddingRight: 8, gap: 8, justifyContent: 'center', alignItems: 'center' })];
    return this.action(key, width, 32, layers, content, props);
  }
  static tabs(props = {}) {
    const key = ui.str(props.key, 'm3-tabs'), items = Array.isArray(props.items) ? props.items : [];
    const selected = ui.str(props.selected, ''), p = this.colors(props.colors);
    const width = Math.max(1, N(props.width, 420)), each = width / Math.max(1, items.length);
    const index = Math.max(0, items.findIndex(v => v.id === selected));
    const children = [
      this.shape(`${key}:base`, 0, 0, width, 48, 0, p.surface),
      this.shape(`${key}:divider`, 0, 47, width, 1, 0, p.outlineVariant),
      this.shape(`${key}:indicator`, index * each + 12, 45,
        Math.max(1, each - 24), 3, 1.5, items.length ? p.primary : '#00000000'),
    ];
    const tabs = [];
    for (let i = 0; i < items.length; i++) {
      const v = items[i], active = v.id === selected, tabKey = `${key}:tab:${ui.str(v.id, String(i))}`;
      const layers = [
        this.stateLayer(`${tabKey}:state`, each, 48, 0, p.primary, false),
      ];
      const content = [this.flowText(`${tabKey}:label`, ui.str(v.label, ''), {
        size: 14, medium: true, color: active ? p.primary : p.onSurfaceVariant, align: 'center',
        style: { textAlign: 'center', paddingLeft: 6, paddingRight: 6 },
        reactive: { base: p.onSurfaceVariant, mix: p.primary, mixTerms: { selected: 1 } },
      })];
      tabs.push(this.action(tabKey, each, 48, layers, content, {
        onClick: v.onClick, selected: active, colors: p,
      }));
    }
    const tabRow = row({ key: `${key}:row`, style: { width: 'fill', height: 48, alignItems: 'center', gap: 0 },
      interactive: false, pointerEvents: 'none', children: tabs });
    return ui.panel({ key, style: { width, height: 48 }, interactive: false, pointerEvents: 'none',
      children: [...children, tabRow] });
  }
  /** Material 3 outlined segmented control: one continuous 40dp capsule and shared outline. */
  static segmented(props = {}) {
    const key = ui.str(props.key, 'm3-segmented'), items = Array.isArray(props.items) ? props.items : [];
    const p = this.colors(props.colors), w = Math.max(1, N(props.width, 420));
    if (!items.length) return this.surface(key, w, 40, []);
    const each = w / items.length, selected = ui.str(props.selected, '');
    const children = [this.shape(`${key}:surface`, 0, 0, w, 40, 20, '#00000000')];
    const buttons = [];
    for (let i = 0; i < items.length; i++) {
      const v = items[i], k = `${key}:${ui.str(v.id, String(i))}`, active = v.id === selected;
      const corners = [i === 0 ? 20 : 0, i === items.length - 1 ? 20 : 0,
        i === items.length - 1 ? 20 : 0, i === 0 ? 20 : 0];
      const layers = [
        this.cornerBox(`${k}:selected`, 0, 0, each, 40, corners,
          p.secondaryContainer, undefined, 0, {
            fillReactive: { base: p.secondaryContainer, alphaBase: 0, alphaTerms: { selected: 1 } },
            stateSource: 'parent',
          }),
        this.cornerBox(`${k}:state`, 0, 0, each, 40, corners, '#00000000',
          undefined, 0, {
            fillReactive: { base: p.onSurface, alphaBase: 0,
              alphaTerms: v.disabled ? {} : { hover: .08, press: .10 } },
            stateSource: 'parent',
          }),
      ];
      const content = [this.flowText(`${k}:label`, ui.str(v.label, ''), {
        size: 14, medium: true, color: p.onSurface, align: 'center',
        reactive: { base: p.onSurface, mix: p.onSecondaryContainer, mixTerms: { selected: 1 } },
        style: { textAlign: 'center', paddingLeft: 8, paddingRight: 8 },
      })];
      buttons.push(this.action(k, each, 40, layers, content,
        { ...v, selected: active, colors: p }));
    }
    children.push(row({ key: `${key}:row`, style: { width: 'fill', height: 40, gap: 0, alignItems: 'center' },
      interactive: false, pointerEvents: 'none', children: buttons }));
    for (let i = 1; i < items.length; i++) {
      children.push(this.shape(`${key}:divider:${i}`, i * each - .5, 1, 1, 38, 0, p.outline));
    }
    children.push(this.shape(`${key}:outline`, 0, 0, w, 40, 20, '#00000000', p.outline, 1));
    return this.surface(key, w, 40, children);
  }
  /**
   * M3 Expressive Connected Button Group (small / 40dp).
   * Each button owns one analytic rounded surface and its clipped state layer.
   * Selection morphs the four corners from 8dp to 20dp on the outer ends.
   * Reference: MDC Android MaterialButtonGroup.Connected (2dp gap).
   */
  static connectedButtonGroup(props = {}) {
    const key = ui.str(props.key, 'm3-connected'), items = Array.isArray(props.items) ? props.items : [];
    const p = this.colors(props.colors), w = Math.max(1, N(props.width, 420));
    if (!items.length) return this.surface(key, w, 40, []);
    const gap = 2, each = (w - gap * (items.length - 1)) / items.length;
    const selected = ui.str(props.selected, ''), buttons = [];
    for (let i = 0; i < items.length; i++) {
      const v = items[i], id = ui.str(v.id, String(i)), k = `${key}:${id}`;
      const active = id === selected, disabled = !!v.disabled;
      const corners = [i === 0 ? 20 : 8, i === items.length - 1 ? 20 : 8,
        i === items.length - 1 ? 20 : 8, i === 0 ? 20 : 8];
      const layer = { stateSource: 'parent', cornerMorphTo: 20 };
      const layers = [
        this.cornerBox(`${k}:container`, 0, 0, each, 40, corners,
          p.surfaceContainerLow, p.outline, 1, {
            ...layer,
            fillReactive: { base: p.surfaceContainerLow, mix: p.secondaryContainer,
              mixTerms: { selected: 1 } },
            strokeReactive: { base: p.outline, alphaBase: 1, alphaTerms: { selected: -0.32 } },
          }),
        this.cornerBox(`${k}:state`, 0, 0, each, 40, corners, '#00000000',
          undefined, 0, {
            ...layer,
            fillReactive: { base: p.onSurface, alphaBase: 0,
              alphaTerms: disabled ? {} : { hover: .08, press: .10 } },
          }),
      ];
      const content = [this.flowText(`${k}:label`, ui.str(v.label, ''), {
        size: 14, medium: true, color: p.onSurface, align: 'center',
        reactive: { base: p.onSurface, mix: p.onSecondaryContainer, mixTerms: { selected: 1 } },
        style: { textAlign: 'center', paddingLeft: 8, paddingRight: 8 },
      })];
      buttons.push(this.action(k, each, 40, layers, content, {
        onClick: v.onClick, selected: active, disabled, colors: p,
        stateMotions: { selected: { durationMs: 240, easing: 'in-out-cubic' } },
      }));
    }
    const children = [
      ...buttons.map((button, i) => ({ ...button,
        style: { ...button.style, marginLeft: i === 0 ? 0 : gap } })),
    ];
    const grid = row({ key: `${key}:row`, style: { width: 'fill', height: 40, gap: 0, alignItems: 'center' },
      interactive: false, pointerEvents: 'none', children });
    return ui.panel({ key, style: { width: w, height: 40 }, interactive: false,
      pointerEvents: 'none', children: [grid] });
  }
  static textField(props = {}) {
    const key = ui.str(props.key, 'm3-textfield'), p = this.colors(props.colors);
    const width = Math.max(160, N(props.width, 320));
    const field = fieldTextModel(props);
    const focusAction = fieldFocusAction(props);
    const focused = field.focused, disabled = field.disabled || field.readOnly;
    const filled = props.variant !== 'outlined';
    const label = ui.str(props.label, 'Label');
    const value = field.value;
    const floating = focused || value.length > 0;
    const textWidth = Math.max(1, width - 32);
    const scroll = field.scrollOffset;
    const bg = filled ? p.surfaceContainerHighest : '#00000000';
    const focusMotions = { focusVisual: { durationMs: 180, easing: 'in-out-cubic' },
      floatingLabel: { durationMs: 190, easing: 'in-out-cubic' } };
    const frame = this.shape(`${key}:bg`, 0, 0, width, 56, 4, bg,
      filled ? undefined : p.outline, filled ? 0 : 1, filled ? {} : {
        strokeReactive: { base: p.outline, mix: p.primary, mixTerms: { focusVisual: 1 } },
        strokeWidthMorphTo: 2, strokeWidthMorphSignal: 'focusVisual', stateSource: 'parent',
      });
    const elements = [frame];
    if (filled) {
      elements.push(this.shape(`${key}:line`, 0, 55, width, 1, 0, p.onSurfaceVariant));
      elements.push(this.shape(`${key}:active-line`, 0, 54, width, 2, 0, p.primary,
        undefined, 0, { fillReactive: { base: p.primary, alphaBase: 0, alphaTerms: { focusVisual: 1 } },
          stateSource: 'parent' }));
    }
    if (!filled) {
      elements.push(this.shape(`${key}:notch`, 11, -1,
        Math.min(width - 24, Math.max(28, label.length * 8.2 + 11)), 3, 0, p.surface, undefined, 0, {
          fillReactive: { base: p.surface, alphaBase: 0, alphaTerms: { floatingLabel: 1 } },
          stateSource: 'parent',
        }));
    }
    elements.push(ui.text({
      key: `${key}:label`, text: label, color: p.onSurfaceVariant,
      colorReactive: { base: p.onSurfaceVariant, mix: p.primary, mixTerms: { focusVisual: 1 } },
      stateSource: 'parent', verticalAlign: 'center',
      fontSizeMorphTo: 14, textMorphOffsetY: filled ? -15 : -23,
      textMorphSignal: 'floatingLabel', interactive: false,
      style: ui.absolute(16, 12, width - 32, 30, textStyle({
        fontFamily: this.font, size: 18, lineHeight: 26, weight: 400, color: p.onSurfaceVariant,
        align: 'left',
      })),
    }));
    if (focused && field.hasSelection) {
      const start = Math.max(0, Math.min(textWidth, field.selectionStart - scroll));
      const end = Math.max(0, Math.min(textWidth, field.selectionEnd - scroll));
      if (end > start) elements.push(this.shape(`${key}:selection`, 16 + start, 29, end - start, 22, 2,
        withOpacity(p.primary, .32)));
    }
    if (value) {
      elements.push(this.text(`${key}:value`, value, 16, 27, textWidth, 25,
        { size: 18, medium: false, align: 'left', color: p.onSurface, textOffsetX: -scroll }));
    }
    if (focused && !field.hasSelection) {
      elements.push(this.shape(`${key}:caret`,
        16 + Math.max(0, Math.min(textWidth - 1.5, field.caretOffset - scroll)),
        32, 1.5, 20, 0, p.primary, undefined, 0, {
          fillReactive: { base: p.primary, alphaBase: 0, alphaTerms: { focusVisual: 1 } },
          stateSource: 'parent',
        }));
    }
    return this.action(key, width, 56, elements, [], {
      ...props, disabled, onClick: focusAction,
      stateValues: { floatingLabel: floating, focusVisual: focused },
      stateMotions: focusMotions,
    });
  }
  static slider(props = {}) {
    const key = ui.str(props.key, 'm3-slider'), p = this.colors(props.colors);
    const width = Math.max(72, N(props.width, 280));
    const min = ui.num(props.min, 0), max = ui.num(props.max, 100);
    const value = Math.max(min, Math.min(max, ui.num(props.value, min)));
    const t = (value - min) / Math.max(1e-9, max - min);
    const layers = [
      this.shape(`${key}:inactive`, 0, 17, width, 6, 3, p.secondaryContainer),
      this.shape(`${key}:active`, 0, 17, Math.max(1, width * t), 6, 3, p.primary),
      this.shape(`${key}:handle`, Math.max(0, Math.min(width - 4, width * t - 2)),
        7, 4, 26, 2, p.primary),
    ];
    return this.action(key, width, 40, layers, [], props);
  }
  static card(props = {}) {
    const key = ui.str(props.key, 'm3-card'), p = this.colors(props.colors);
    const width = Math.max(100, N(props.width, 300)), height = Math.max(64, N(props.height, 150));
    const variant = ui.str(props.variant, 'filled');
    const bg = variant === 'outlined' ? p.surface : variant === 'elevated'
      ? p.surfaceContainerLow : p.surfaceContainerHighest;
    const layers = [
      ...(variant === 'elevated' ? [this.elevation(`${key}:elevation`, width, height, 12, 1)] : []),
      this.shape(`${key}:container`, 0, 0, width, height, 12, bg,
        variant === 'outlined' ? p.outlineVariant : undefined, variant === 'outlined' ? 1 : 0),
    ];
    const content = [];
    if (props.title || props.body) {
      const lines = [];
      if (props.title) {
        lines.push(this.flowText(`${key}:title`, props.title, { size: 18, medium: true, color: p.onSurface,
          align: 'left', style: { flexShrink: 0 } }));
      }
      if (props.body) {
        lines.push(this.flowText(`${key}:body`, props.body, { size: 14, color: p.onSurfaceVariant,
          align: 'left', wrap: true, lines: 2, style: { flexShrink: 0 } }));
      }
      content.push(flowColumn(`${key}:content`, lines,
        { paddingLeft: 16, paddingRight: 16, paddingTop: 14, paddingBottom: 14, gap: 4 }));
    }
    return props.onClick
      ? this.action(key, width, height, layers, content, { ...props, alignItems: 'stretch',
          justifyContent: 'start', style: { alignItems: 'stretch', justifyContent: 'start' } })
      : ui.panel({ key, style: { width, height }, interactive: false, pointerEvents: 'none',
          children: [...layers, ...content] });
  }
  static listItem(props = {}) {
    const key = ui.str(props.key, 'm3-list-item'), p = this.colors(props.colors);
    const width = Math.max(100, N(props.width, 350)), h = props.supporting ? 72 : 56;
    const layers = [
      this.shape(`${key}:bg`, 0, 0, width, h, 0,
        props.selected ? p.secondaryContainer : '#00000000'),
      this.stateLayer(`${key}:state`, width, h, 0, p.onSurface, !!props.disabled),
    ];
    const texts = [
      this.flowText(`${key}:title`, ui.str(props.title, 'List item'), { size: 16, color: p.onSurface,
        align: 'left', style: { flexShrink: 0 } }),
      ...(props.supporting
        ? [this.flowText(`${key}:support`, props.supporting, { size: 14, color: p.onSurfaceVariant,
            align: 'left', style: { flexShrink: 0 } })] : []),
    ];
    const content = [contentRow(`${key}:content`, [
      ...(props.icon ? [glyph(`${key}:icon`, props.icon, { tint: p.onSurfaceVariant, width: 24, height: 24 })] : []),
      flowColumn(`${key}:labels`, texts, { width: 'auto', height: 'auto', flexGrow: 1, flexShrink: 1,
        minWidth: 0, justifyContent: 'center', gap: 0 }),
    ], { paddingLeft: 16, paddingRight: 16, gap: 16, justifyContent: 'start', alignItems: 'center' })];
    return this.action(key, width, h, layers, content,
      { ...props, style: { alignItems: 'center', justifyContent: 'start' } });
  }
  static progress(props = {}) {
    const key = ui.str(props.key, 'm3-progress'), p = this.colors(props.colors);
    const w = Math.max(24, N(props.width, 280)), t = Math.max(0, Math.min(1, ui.num(props.value, .5)));
    return ui.panel({ key, style: { width: w, height: 8 }, interactive: false, pointerEvents: 'none',
      children: [
        this.shape(`${key}:track`, 0, 2, w, 4, 2, p.secondaryContainer),
        this.shape(`${key}:active`, 0, 2, w * t, 4, 2, p.primary),
      ] });
  }

  /** Menu layout is intrinsic to the items, not a fixed N*48 heuristic.
   * Dividers and non-interactive group headings participate in measuring but
   * never receive a hit target or keyboard focus. */
  static menuMetrics(items) {
    let y = 8;
    const rows = [];
    for (const item of (Array.isArray(items) ? items : [])) {
      const kind = ui.str(item.kind, 'item');
      const height = kind === 'divider' ? 16 : kind === 'header' ? 36 : 48;
      rows.push({ item, kind, y, height, interactive: kind === 'item' && !item.disabled });
      y += height;
    }
    return { height: y + 8, rows };
  }
  static menu(props = {}) {
    const key = ui.str(props.key, 'm3-menu'), p = this.colors(props.colors);
    const items = Array.isArray(props.items) ? props.items : [];
    const w = Math.max(112, N(props.width, 264)), metrics = this.menuMetrics(items);
    const h = metrics.height, keyboard = ui.num(props.keyboardIndex, -1);
    const children = [
      this.elevation(`${key}:elevation`, w, h, 4, 2),
      this.shape(`${key}:surface`, 0, 0, w, h, 4, p.surfaceContainer),
      ui.button({ key: `${key}:hit`, onClick: props.onBackgroundClick,
        style: { position: 'absolute', left: 0, top: 0, width: w, height: h },
        interactive: true, children: [] }),
    ];
    const flow = [];
    for (let i = 0; i < metrics.rows.length; i++) {
      const { item, kind, height } = metrics.rows[i];
      const rowKey = `${key}:${ui.str(item.id, String(i))}`;
      if (kind === 'divider') {
        flow.push(ui.shape({ key: `${rowKey}:line`, shape: 'rect',
          style: { width: 'fill', height: 1, marginLeft: 8, marginRight: 8,
            marginTop: 7.5, marginBottom: 7.5 },
          fill: p.outlineVariant, interactive: false }));
        continue;
      }
      if (kind === 'header') {
        flow.push(this.flowText(`${rowKey}:heading`, ui.str(item.label, ''),
          { size: 16, medium: true, color: p.onSurfaceVariant, align: 'left',
            style: { width: 'fill', height: 36, paddingLeft: 12, paddingRight: 12, flexShrink: 0 } }));
        continue;
      }
      const disabled = !!item.disabled, checked = !!item.checked, selected = !!item.selected;
      const fg = disabled ? '#61FFFFFF' : p.onSurface;
      const hasIcon = !!item.icon, kindSelect = item.selection === 'checkbox' || item.selection === 'radio';
      const layers = [
        this.shape(`${rowKey}:state`, 0, 0, w - 8, 48, 4, '#00000000', undefined, 0, {
          fillReactive: { base: p.onSurface, alphaBase: 0,
            alphaTerms: disabled ? {} : { hover: .08, press: .10, selected: .10 } },
          stateSource: 'parent',
        }),
      ];
      const content = [contentRow(`${rowKey}:content`, [
        ...(hasIcon ? [glyph(`${rowKey}:icon`, ui.str(item.icon, ''), {
          tint: disabled ? '#61FFFFFF' : p.onSurfaceVariant, width: 20, height: 20 })] : []),
        ...(kindSelect && checked ? [glyph(`${rowKey}:check`, 'check', {
          tint: disabled ? '#61FFFFFF' : p.primary, width: 20, height: 20 })] : []),
        this.flowText(`${rowKey}:label`, ui.str(item.label, ''), { size: 20, color: fg, align: 'left',
          style: { flexGrow: 1, flexShrink: 1, minWidth: 0, textAlign: 'left' } }),
        ...(item.submenu ? [glyph(`${rowKey}:submenu`, 'chevron-right', {
          tint: disabled ? '#61FFFFFF' : p.onSurfaceVariant, width: 18, height: 18 })] : []),
        ...(!item.submenu && item.shortcut ? [this.flowText(`${rowKey}:shortcut`,
          ui.str(item.shortcut, ''), { size: 16, color: p.onSurfaceVariant, align: 'right',
            style: { flexShrink: 0, textAlign: 'right' } })] : []),
      ], { paddingLeft: 12, paddingRight: 12, gap: 16, justifyContent: 'start', alignItems: 'center' })];
      flow.push(this.action(rowKey, w - 8, 48, layers, content, {
        onClick: item.onClick, disabled, selected: selected || checked || keyboard === i, colors: p,
        stateMotions: { selected: { durationMs: 140, easing: 'out-cubic' } },
      }));
    }
    children.push(flowColumn(`${key}:rows`, flow, { flexShrink: 0, paddingTop: 8, paddingBottom: 8,
      paddingLeft: 4, paddingRight: 4, gap: 0 }));
    return ui.panel({ key, style: { width: w, height: h }, interactive: false, pointerEvents: 'none',
      children });
  }
  /** Material 3 plain tooltip: non-modal, separate from the target control. */
  static tooltip(props = {}) {
    const key = ui.str(props.key, 'm3-tooltip'), p = this.colors(props.colors);
    const label = ui.str(props.label, 'Tooltip');
    const w = Math.max(48, N(props.width, Math.min(240, 24 + label.length * 7.6)));
    return ui.panel({ key, style: { width: w, height: 28 }, interactive: false, pointerEvents: 'none',
      children: [
        this.shape(`${key}:surface`, 0, 0, w, 28, 4, p.inverseSurface),
        this.flowText(`${key}:label`, label, { size: 12, color: p.inverseOnSurface, align: 'center',
          style: { width: 'fill', height: 28, paddingLeft: 8, paddingRight: 8, textAlign: 'center' } }),
      ] });
  }
  /** Material 3 snackbar is a transient status surface, not a dialog. */
  static snackbar(props = {}) {
    const key = ui.str(props.key, 'm3-snackbar'), p = this.colors(props.colors);
    const message = ui.str(props.message, 'Changes saved');
    const actionLabel = ui.str(props.actionLabel, '');
    const w = Math.max(280, N(props.width, 400)), h = 48;
    const actionWidth = actionLabel ? Math.max(64, actionLabel.length * 10 + 20) : 0;
    const children = [
      this.elevation(`${key}:elevation`, w, h, 4, 2),
      this.shape(`${key}:surface`, 0, 0, w, h, 4, p.inverseSurface),
    ];
    const rowChildren = [
      this.flowText(`${key}:label`, message, { size: 14, color: p.inverseOnSurface, align: 'left',
        style: { flexGrow: 1, flexShrink: 1, minWidth: 0, textAlign: 'left' } }),
    ];
    if (actionWidth) {
      rowChildren.push(this.button({ key: `${key}:action`, label: actionLabel,
        variant: 'text', width: actionWidth, colors: { ...p, primary: p.inversePrimary },
        onClick: props.onAction }));
    }
    rowChildren.push(this.iconButton({ key: `${key}:close`, icon: 'x',
      onClick: props.onDismiss, colors: { ...p, onSurfaceVariant: p.inverseOnSurface } }));
    children.push(contentRow(`${key}:content`, rowChildren, {
      paddingLeft: 16, paddingRight: 4, gap: 8, justifyContent: 'start', alignItems: 'center' }));
    return ui.panel({ key, style: { width: w, height: h }, interactive: false, pointerEvents: 'none',
      children });
  }
  /** Alert dialog content, independent of the host's scrim and focus lifecycle. */
  static dialog(props = {}) {
    const key = ui.str(props.key, 'm3-dialog'), p = this.colors(props.colors);
    const w = Math.max(280, N(props.width, 440)), h = Math.max(200, N(props.height, 238));
    const actions = Array.isArray(props.actions) ? props.actions : [];
    const children = [
      this.elevation(`${key}:elevation`, w, h, 28, 3),
      this.shape(`${key}:surface`, 0, 0, w, h, 28, p.surfaceContainerHigh),
      ui.button({ key: `${key}:hit`, onClick: props.onBackgroundClick,
        style: { position: 'absolute', left: 0, top: 0, width: w, height: h },
        interactive: true, children: [] }),
    ];
    const body = [
      this.flowText(`${key}:title`, ui.str(props.title, 'Dialog'), { size: 24, color: p.onSurface,
        align: 'left', style: { flexShrink: 0 } }),
      this.flowText(`${key}:body`, ui.str(props.body, ''), { size: 14, color: p.onSurfaceVariant,
        align: 'left', wrap: true, lines: 2, style: { flexShrink: 0 } }),
      ui.spacer({ key: `${key}:spacer`, interactive: false, pointerEvents: 'none',
        style: { flexGrow: 1, minHeight: 0 } }),
    ];
    if (actions.length) {
      const actionButtons = actions.map((action, i) => this.button({
        key: `${key}:action:${i}`, width: Math.max(88, N(action.width, 96)),
        label: ui.str(action.label, 'Action'), variant: ui.str(action.variant, 'text'),
        onClick: action.onClick, focusVisible: !!action.focusVisible, colors: p,
      }));
      body.push(row({ key: `${key}:actions`, style: { width: 'fill', height: 40, gap: 8,
        justifyContent: 'end', alignItems: 'center' }, interactive: false, pointerEvents: 'none',
        children: actionButtons }));
    }
    children.push(flowColumn(`${key}:content`, body,
      { padding: 24, gap: 12, justifyContent: 'start', alignItems: 'stretch' }));
    return ui.panel({ key, style: { width: w, height: h }, interactive: false, pointerEvents: 'none',
      children });
  }
  /** M3 filled/outlined select field; popup is rendered in the kit's top layer. */
  static select(props = {}) {
    const key = ui.str(props.key, 'm3-select'), p = this.colors(props.colors);
    const w = Math.max(160, N(props.width, 300)), h = 56, outlined = props.variant === 'outlined';
    const layers = [
      this.shape(`${key}:surface`, 0, 0, w, h, 4,
        outlined ? '#00000000' : p.surfaceContainerHighest,
        outlined ? p.outline : undefined, outlined ? 1 : 0),
      this.stateLayer(`${key}:state`, w, h, 4, p.onSurface, !!props.disabled),
    ];
    const content = [contentRow(`${key}:content`, [
      flowColumn(`${key}:text`, [
        this.flowText(`${key}:label`, ui.str(props.label, 'Appearance'), { size: 12, color: p.onSurfaceVariant,
          align: 'left', style: { textAlign: 'left' } }),
        this.flowText(`${key}:value`, ui.str(props.value, 'System default'), { size: 16, color: p.onSurface,
          align: 'left', style: { textAlign: 'left' } }),
      ], { width: 'auto', height: 'auto', flexGrow: 1, flexShrink: 1, minWidth: 0, gap: 0 }),
      glyph(`${key}:arrow`, 'chevron-down', { tint: p.onSurfaceVariant, width: 20, height: 20 }),
    ], { paddingLeft: 16, paddingRight: 12, gap: 8, justifyContent: 'start', alignItems: 'center' })];
    return this.action(key, w, h, layers, content, props);
  }
  static searchBar(props = {}) {
    const key = ui.str(props.key, 'm3-search'), p = this.colors(props.colors);
    const w = Math.max(220, N(props.width, 440)), h = 56;
    const field = fieldTextModel(props);
    const focusAction = fieldFocusAction(props);
    const value = field.value, focused = field.focused, disabled = field.disabled || field.readOnly;
    const textWidth = Math.max(1, w - 72);
    const scroll = field.scrollOffset;
    const layers = [
      this.shape(`${key}:surface`, 0, 0, w, h, 28, p.surfaceContainerHigh),
      this.stateLayer(`${key}:state`, w, h, 28, p.onSurface, disabled),
    ];
    const selection = [];
    if (focused && field.hasSelection) {
      const start = Math.max(0, Math.min(textWidth, field.selectionStart - scroll));
      const end = Math.max(0, Math.min(textWidth, field.selectionEnd - scroll));
      if (end > start) selection.push(this.shape(`${key}:selection`, start, 17, end - start, 22, 2,
        withOpacity(p.primary, .32)));
    }
    const cursor = focused && !field.hasSelection ? [this.shape(`${key}:cursor`,
      Math.max(0, Math.min(textWidth - 1.5, field.caretOffset - scroll)), 17, 1.5, 22, 0, p.primary)] : [];
    const valueNode = ui.text({
      key: `${key}:value`, text: value || 'Search', color: value ? p.onSurface : p.onSurfaceVariant,
      ...(scroll > 0 ? { textOffsetX: -scroll } : {}),
      interactive: false, pointerEvents: 'none', verticalAlign: 'center',
      style: ui.absolute(0, 0, textWidth, 24, textStyle({
        fontFamily: this.font, size: 16, lineHeight: 24, weight: 400,
        color: value ? p.onSurface : p.onSurfaceVariant, align: 'left',
      })),
    });
    const content = [contentRow(`${key}:content`, [
      glyph(`${key}:leading`, 'search', { tint: p.onSurfaceVariant, width: 24, height: 24 }),
      ui.stack({
        key: `${key}:viewport`, interactive: false, pointerEvents: 'none',
        style: { position: 'relative', width: textWidth, height: 24, clip: true, overflow: 'hidden' },
        children: [...selection, valueNode, ...cursor],
      }),
    ], { paddingLeft: 16, paddingRight: 16, gap: 16, justifyContent: 'start', alignItems: 'center' })];
    return this.action(key, w, h, layers, content,
      { ...props, disabled, onClick: focusAction });
  }
  static navigationRail(props = {}) {
    const key = ui.str(props.key, 'm3-navigation-rail'), p = this.colors(props.colors);
    const items = Array.isArray(props.items) ? props.items : [], w = 96;
    const h = Math.max(80, items.length * 80 + 20);
    const children = [this.shape(`${key}:background`, 0, 0, w, h, 0, p.surface)];
    const rows = [];
    items.forEach((item, i) => {
      const id = ui.str(item.id, String(i)), chosen = id === props.selected, k = `${key}:${id}`;
      const layers = [
        this.shape(`${k}:indicator`, 16, 4, 64, 32, 16, p.secondaryContainer,
          undefined, 0, {
            fillReactive: { base: p.secondaryContainer, alphaBase: 0,
              alphaTerms: { selected: 1 } }, stateSource: 'parent',
          }),
      ];
      const content = [flowColumn(`${k}:content`, [
        glyph(`${k}:icon`, ui.str(item.icon, 'check'), {
          tint: chosen ? p.onSecondaryContainer : p.onSurfaceVariant, width: 24, height: 24 }),
        this.flowText(`${k}:label`, ui.str(item.label, ''), { size: 12,
          medium: chosen, color: chosen ? p.onSurface : p.onSurfaceVariant, align: 'center',
          style: { textAlign: 'center' } }),
      ], { width: 'fill', height: 'fill', paddingTop: 12, gap: 4, alignItems: 'center',
        justifyContent: 'start' })];
      rows.push(this.action(k, w, 72, layers, content,
        { ...item, selected: chosen, colors: p }));
    });
    children.push(flowColumn(`${key}:items`, rows,
      { paddingTop: 8, paddingBottom: 8, gap: 8, alignItems: 'center' }));
    return ui.panel({ key, style: { width: w, height: h }, interactive: false, pointerEvents: 'none',
      children });
  }
  static badge(props = {}) {
    const key = ui.str(props.key, 'm3-badge'), p = this.colors(props.colors);
    const text = ui.str(props.label, '');
    const w = text ? Math.max(16, 14 + text.length * 8) : 6, h = text ? 16 : 6;
    return ui.panel({ key, style: { width: w, height: h }, interactive: false, pointerEvents: 'none',
      children: [
        this.shape(`${key}:surface`, 0, 0, w, h, h / 2, p.error),
        ...(text ? [this.flowText(`${key}:label`, text, { size: 11, color: p.onError, align: 'center',
          style: { width: 'fill', height: h, textAlign: 'center', paddingLeft: 4, paddingRight: 4 } })] : []),
      ] });
  }
}

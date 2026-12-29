/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/*
 * Native Cult UI Halo components (independent rewrite).
 * Reference: https://github.com/nolly-studio/cult-ui (MIT, Copyright (c) 2023 Jordan-Gilliam),
 * commit d71b1428b811c2779d46ea41b7ef8c9f9c9991c2; docs https://www.cult-ui.com/docs/.
 * No React, Tailwind, shadcn, Base UI or Motion runtime is used.
 */
import {
  AbstractActionComponent, AbstractFieldComponent, AbstractKit, AbstractNavigationComponent,
  AbstractOverlayComponent, AbstractSelectionComponent, AbstractSurfaceComponent,
} from './abstract.js';
import { kitPalette, kitTheme, textStyle, withOpacity } from './base.js';
import { color as paintColor, paint } from '../../paint.js';
import { animate } from '../../animate.js';
import {
  fieldClearAction, fieldDecoration, fieldFocusAction, fieldTextModel,
} from './field.js';
import { ui } from '../../ui.js';

const FONT = 'Inter';
const PHASE_CYCLE_MS = 6000;
/* Common multiple of the shader band periods (6/5/4/5.5/1.15/5.25 s): seamless for ~29.5 h. */
const PHASE_PERIOD_CYCLES = 17710;
const PHASE_PERIOD_MS = PHASE_CYCLE_MS * PHASE_PERIOD_CYCLES;

const MOTIONS = Object.freeze({
  hover: { durationMs: 200, easing: 'ease-out-cubic' },
  press: { durationMs: 120, easing: 'ease-out-cubic' },
  focus: { durationMs: 150, easing: 'ease-out-cubic' },
  focusVisible: { durationMs: 150, easing: 'ease-out-cubic' },
});

const PADDING = Object.freeze({ none: 2, sm: 18, md: 26, lg: 34 });

function phaseFor(value) {
  if (value === undefined) return 0.32;
  if (typeof value !== 'number' || !Number.isFinite(value)) {
    throw new TypeError('Cult phase must be a finite number.');
  }
  return value;
}

function reducedMotionFor(value) {
  if (value === undefined) return false;
  if (typeof value !== 'boolean') throw new TypeError('Cult reducedMotion must be boolean.');
  return value;
}

function motionsFor(reducedMotion) {
  if (reducedMotion === undefined) return MOTIONS;
  if (typeof reducedMotion !== 'boolean') throw new TypeError('Cult reducedMotion must be boolean.');
  return reducedMotion ? Object.fromEntries(Object.entries(MOTIONS).map(([signal, motion]) =>
    [signal, { ...motion, durationMs: 0 }])) : MOTIONS;
}

function phaseAnimation(reducedMotion, enabled = true) {
  return enabled && !reducedMotion
    ? { animation: animate.plan({ loop: [animate.loop('phase', 0, PHASE_PERIOD_CYCLES, PHASE_PERIOD_MS)] }) }
    : {};
}

function hoverMotion(reducedMotion, durationMs = 200, easing = 'ease-out-cubic') {
  return {
    stateMotions: {
      ...motionsFor(reducedMotion),
      hover: { durationMs: reducedMotion ? 0 : durationMs, easing },
      focus: { durationMs: reducedMotion ? 0 : 150, easing: 'ease-out-cubic' },
    },
  };
}

function staggeredGlyphs(key, text, options = {}) {
  const size = options.size ?? 14;
  const lineHeight = options.lineHeight ?? 20;
  const weight = options.weight ?? 500;
  const color = options.color;
  const fontFamily = options.fontFamily ?? FONT;
  const reducedMotion = options.reducedMotion === true;
  const durationMs = options.charDurationMs ?? 160;
  const staggerMs = options.staggerMs ?? 18;
  const id = options.id ?? text;
  const glyphs = animate.glyphs(String(text ?? ''));
  return glyphs.map(glyph => {
    const character = glyph.char === ' ' ? '\u00A0' : glyph.char;
    const motion = reducedMotion ? {} : {
      runtimeOpacity: 0,
      animation: animate.plan({
        id: `${id}:${text}`,
        mount: [animate.tween('runtimeOpacity', 0, 1, {
          durationMs, delayMs: glyph.index * staggerMs, easing: 'ease-out',
        })],
      }),
    };
    return ui.text({
      key: `${key}:${glyph.index}`,
      text: character,
      color,
      verticalAlign: 'center',
      interactive: false,
      pointerEvents: 'none',
      ...motion,
      style: {
        ...textStyle({
          fontFamily, size, lineHeight, weight, color,
          align: 'left', wrap: false, maxLines: 1, ellipsis: false,
        }),
        flexShrink: 0,
      },
    });
  });
}

function staggeredLabel(key, text, options = {}) {
  const size = options.size ?? 14;
  const lineHeight = options.lineHeight ?? 20;
  const weight = options.weight ?? 500;
  const color = options.color;
  const fontFamily = options.fontFamily ?? FONT;
  const reducedMotion = options.reducedMotion === true;
  const align = options.align ?? 'center';
  const staggerLabel = options.staggerLabel !== false;
  if (!staggerLabel) {
    return haloText(key, text, {
      size, lineHeight, weight, color, align, wrap: false, maxLines: 1,
      style: { textAlign: align, ...(options.style ?? {}) },
    });
  }
  const children = staggeredGlyphs(`${key}:glyph`, text, {
    ...options, size, lineHeight, weight, color, fontFamily, reducedMotion,
    staggerMs: (options.staggerSec ?? 0.018) * 1000,
    charDurationMs: (options.charDurationSec ?? 0.16) * 1000,
    id: options.id ?? key,
  });
  return ui.row({
    key,
    interactive: false,
    pointerEvents: 'none',
    style: {
      display: 'flex', flexDirection: 'row', alignItems: 'center',
      justifyContent: align === 'left' ? 'start' : align === 'right' ? 'end' : 'center',
      gap: 0, minWidth: 0, flexShrink: 0,
      ...(options.style ?? {}),
    },
  }, children);
}

function mixColor(first, second, amount) {
  const [a, b] = [first, second].map(value => colorParts(value));
  const t = Math.max(0, Math.min(1, amount));
  const channel = (x, y) => Math.round(x + (y - x) * t);
  return `#${[channel(a[0], b[0]), channel(a[1], b[1]), channel(a[2], b[2]), channel(a[3], b[3])]
    .map(value => value.toString(16).padStart(2, '0')).join('').toUpperCase()}`;
}

function colorParts(value) {
  const normalized = value.length === 7 ? `#FF${value.slice(1)}` : value;
  const argb = Number.parseInt(normalized.toUpperCase().slice(1), 16);
  return [(argb >>> 24) & 255, (argb >>> 16) & 255, (argb >>> 8) & 255, argb & 255];
}

function multiplyAlpha(value, factor) {
  const [a, r, g, b] = colorParts(value);
  const alpha = Math.max(0, Math.min(255, Math.round(a * factor)));
  return `#${[alpha, r, g, b].map(channel => channel.toString(16).padStart(2, '0')).join('').toUpperCase()}`;
}

function surfaceTint(palette, translucent) {
  if (translucent) {
    return [withOpacity(palette.surface, 0.82), withOpacity(palette.surface, 0.70)];
  }
  return [palette.surface, mixColor(palette.surface, palette.raised, 0.08)];
}

function haloText(key, value, options = {}) {
  const size = options.size ?? 14;
  const lineHeight = options.lineHeight ?? 20;
  const style = textStyle({
    fontFamily: FONT, size, lineHeight, weight: options.weight ?? 400,
    color: options.color, align: options.align ?? 'left',
    wrap: options.wrap === true, maxLines: options.maxLines,
    ellipsis: options.ellipsis === true,
  });
  return ui.text({
    key, text: String(value ?? ''), color: options.color,
    ...(options.textOffsetX ? { textOffsetX: options.textOffsetX } : {}),
    ...(options.motion ?? {}),
    verticalAlign: options.wrap ? 'top' : 'center', interactive: false, pointerEvents: 'none',
    style: {
      ...style,
      ...(options.style ?? {}),
      ...(options.wrap ? {} : { flexShrink: 0 }),
    },
  });
}

const HALO_PALETTE_DEFAULT = Object.freeze({
  palette: Object.freeze([
    '#FFFF0080', '#FF7928CA', '#FF00D4FF', '#FF0070F3', '#FF0070F3',
    '#FFFF4D4D', '#FFF9CB28', '#FFFF0080', '#FFFF0080',
    '#FF0070F3', '#FF00D4FF', '#FF7928CA',
    '#FFFF0080', '#FF7928CA', '#FF00D4FF', '#FF0070F3',
  ]),
  params: Object.freeze([4, 3, 3, 0]),
});
const HALO_PALETTE_SUCCESS = Object.freeze({
  palette: Object.freeze([
    '#FF047857', '#FF059669', '#FF10B981', '#FF14B8A6', '#FF0D9488',
    '#FF34D399', '#FF6EE7B7', '#FF2DD4BF', '#FF5EEAD4',
    '#FF065F46', '#FF047857', '#FF0F766E',
    '#FFFF0080', '#FF7928CA', '#FF00D4FF', '#FF0070F3',
  ]),
  params: Object.freeze([5, 4, 3, 0]),
});
const HALO_PALETTE_DESTRUCTIVE = Object.freeze({
  palette: Object.freeze([
    '#FF991B1B', '#FFDC2626', '#FFE11D48', '#FFF43F5E', '#FFBE123C',
    '#FFFB7185', '#FFFDA4AF', '#FFF87171', '#FFFECDD3',
    '#FF7F1D1D', '#FFB91C1C', '#FFDC2626',
    '#FFFF0080', '#FF7928CA', '#FF00D4FF', '#FF0070F3',
  ]),
  params: Object.freeze([5, 4, 3, 0]),
});
const HALO_PALETTE_SWITCH = Object.freeze({
  palette: Object.freeze([
    '#FF585459', '#FF56575E', '#FF53585D', '#FF52555B', '#FF4C4C4D',
    '#FF4C4C4D', '#FF4C4C4D', '#FF4C4C4D', '#FF4C4C4D',
    '#FF4C4C4D', '#FF4C4C4D', '#FF4C4C4D',
    '#FF4C4C4D', '#FF4C4C4D', '#FF4C4C4D', '#FF4C4C4D',
  ]),
  params: Object.freeze([1, 1, 1, 0]),
});
const HALO_PALETTE_PROGRESS = Object.freeze({
  palette: Object.freeze(new Array(16).fill('#FFEDEDED')),
  params: Object.freeze([1, 1, 1, 0]),
});
const HALO_PALETTE_BLOB = Object.freeze({
  palette: Object.freeze([
    '#FFFCA4AF', '#FF0070F3', '#FFFA9238', '#FFF472B6',
    '#FF7928CA', '#FF00D4FF', '#FFFF0080', '#FF0070F3',
    '#FF0070F3', '#FF0070F3', '#FF0070F3', '#FF0070F3',
    '#FF0070F3', '#FF0070F3', '#FF0070F3', '#FF0070F3',
  ]),
  params: Object.freeze([4, 4, 0, 0]),
});

function haloEffectProps(variant, rim) {
  const name = String(variant ?? 'button').trim().toLowerCase();
  let data = HALO_PALETTE_DEFAULT;
  if (name === 'switch') data = HALO_PALETTE_SWITCH;
  else if (name === 'progress-indeterminate') data = HALO_PALETTE_PROGRESS;
  else if (name === 'blob') data = HALO_PALETTE_BLOB;
  else if (rim === 'success') data = HALO_PALETTE_SUCCESS;
  else if (rim === 'destructive') data = HALO_PALETTE_DESTRUCTIVE;
  return { effectPalette: data.palette, effectParams: data.params };
}

function layeredGlow(key, shell) {
  const {
    variant, radius, phase, translucent, emphasized, palette, innerRadius, border, tint, fillClip,
  } = shell;
  const [tintTop, tintBottom] = tint;
  const inset = (amount) => ui.inset({ left: amount, top: amount, right: amount, bottom: amount });
  return [
    ui.shape({
      key: `${key}:glow`, shape: 'halo-glow', radius: shell.outerRadius ?? radius,
      variant, phase, translucent, emphasized, reducedMotion: shell.reducedMotion === true,
      ...haloEffectProps(variant, shell.rim),
      ...(shell.stateSource !== undefined ? { stateSource: shell.stateSource } : {}),
      ...(shell.emphasizedReactive !== undefined ? { emphasizedReactive: shell.emphasizedReactive } : {}),
      ...(shell.rim !== undefined ? { rim: shell.rim } : {}),
      ...phaseAnimation(shell.reducedMotion === true),
      interactive: false, pointerEvents: 'none', style: inset(0),
    }),
    ui.panel({
      key: `${key}:frost`, interactive: false, pointerEvents: 'none',
      style: ui.inset({
        left: 1, top: 1, right: 1, bottom: 1, borderRadius: innerRadius,
        blur: true, blurAlpha: fillClip ? 0.9 : 0.75, blurBrightness: 1,
      }),
    }),
    ui.shape({
      key: `${key}:tint`, shape: 'rounded-gradient', radius: innerRadius,
      startColor: tintTop, endColor: tintBottom, angle: 90,
      interactive: false, pointerEvents: 'none', style: inset(1),
    }),
    ui.shape({
      key: `${key}:border`, shape: 'rounded', radius: innerRadius,
      fill: '#00000000', stroke: border, strokeWidth: 1,
      interactive: false, pointerEvents: 'none', style: inset(1),
    }),
    ui.shape({
      key: `${key}:focus`, shape: 'rounded', radius: innerRadius,
      fill: '#00000000', stroke: '#FFFFFFFF', strokeWidth: 2, stateSource: 'parent',
      strokeReactive: {
        base: '#FFFFFFFF', alphaBase: 0, alphaTerms: shell.focusTerms ?? { focusVisible: 0.3 },
      },
      interactive: false, pointerEvents: 'none', style: inset(2),
    }),
  ];
}

/** Shared Cult UI tokens; the dark scheme matches the Cult UI docs theme. */
export class CultFoundation extends AbstractKit {
  static kitLabel = 'Cult UI';
  static font = FONT;
  static dark = Object.freeze({
    background: '#FF0A0A0A', surface: '#FF171717', raised: '#FF1F1F1F', field: '#FF171717',
    border: '#1AFFFFFF', muted: '#FFA1A1A1', text: '#FFEDEDED',
    accent: '#FF8A8A8A', onAccent: '#FF171717', danger: '#FFFF6467',
  });
  static theme = kitTheme;
  static colors(overrides = {}) {
    return kitPalette(CultFoundation.dark, overrides, 'Cult colors');
  }
}

function svgIcon(key, asset, tint, size = 16) {
  if (typeof asset !== 'string' || !asset.trim()) throw new TypeError('Cult icon asset must be nonblank.');
  return ui.svg({
    key, asset, tint, interactive: false, pointerEvents: 'none',
    style: { width: size, height: size, flexShrink: 0 },
  });
}

/**
 * HaloButton - animated gradient rim + frosted fill + loading state.
 * Matches the Cult UI HaloButton layout and adds the source label char stagger,
 * trailing spinner reveal, hover/focus rim emphasis and press scale through the
 * shared animate API and native halo-glow shader.
 */
export class CultHaloButton extends AbstractActionComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 'cult:halo-button');
    const palette = CultFoundation.colors(props.colors);
    const translucent = props.translucent !== false;
    const loading = props.isLoading === true;
    const disabled = props.disabled === true || loading;
    const reducedMotion = reducedMotionFor(props.reducedMotion);
    const baseMotions = motionsFor(reducedMotion);
    const motions = reducedMotion ? baseMotions : {
      ...baseMotions,
      press: { durationMs: 200, easing: 'ease-out-cubic' },
    };
    const rim = ui.str(props.rim, 'default').toLowerCase();
    if (rim !== 'default' && rim !== 'success' && rim !== 'destructive') {
      throw new RangeError(`Unknown HaloButton rim: ${rim}`);
    }
    const phase = phaseFor(props.phase);
    const emphasized = props.emphasized === true || props.hovered === true || props.focused === true;
    const label = ui.str(props.label, 'Button');
    const loadingText = ui.str(props.loadingText, 'Working:');
    const staggerLabel = props.staggerLabel !== false;
    const loadingStaggerSec = props.loadingStaggerSec === undefined
      ? 0.038 : ext(props.loadingStaggerSec, 'HaloButton loadingStaggerSec', 0.038, 0);
    const loadingCharDurationSec = props.loadingCharDurationSec === undefined
      ? 0.36 : ext(props.loadingCharDurationSec, 'HaloButton loadingCharDurationSec', 0.36, 0);
    const foreground = palette.text;
    const border = palette.border;
    const tint = surfaceTint(palette, translucent);
    const hoverTint = translucent
      ? [withOpacity(palette.surface, 0.88), withOpacity(palette.surface, 0.74)]
      : [palette.surface, mixColor(palette.surface, palette.raised, 0.10)];
    const [tintTop, tintBottom] = tint;
    const [hoverTop, hoverBottom] = hoverTint;
    const hoverAllowed = !disabled;

    const labelGroup = [];
    if (props.leadingIcon) {
      labelGroup.push(svgIcon(`${key}:leading`, props.leadingIcon, withOpacity(foreground, 0.8)));
    }
    labelGroup.push(staggeredLabel(`${key}:label`, loading ? loadingText : label, {
      size: 14, lineHeight: 20, weight: 500, color: foreground, align: 'center',
      reducedMotion, staggerLabel, id: `${key}:label`,
      ...(loading
        ? { staggerSec: loadingStaggerSec, charDurationSec: loadingCharDurationSec }
        : {}),
    }));
    const contentChildren = [ui.row({
      key: `${key}:label-row`,
      interactive: false, pointerEvents: 'none',
      style: {
        display: 'flex', flexDirection: 'row', alignItems: 'center', justifyContent: 'center',
        gap: 10, flexGrow: 1, flexShrink: 1, minWidth: 0,
      },
    }, labelGroup)];
    if (loading) {
      const trailingMotion = reducedMotion ? {} : {
        runtimeOpacity: 0,
        paintScale: 0.88,
        animation: animate.plan({
          id: `${key}:trailing`,
          mount: [
            animate.tween('runtimeOpacity', 0, 1, { durationMs: 200, delayMs: 480, easing: 'ease-out' }),
            animate.tween('paintScale', 0.88, 1, { durationMs: 200, delayMs: 480, easing: 'ease-out' }),
          ],
        }),
      };
      contentChildren.push(ui.column({
        key: `${key}:trailing`,
        interactive: false, pointerEvents: 'none',
        ...trailingMotion,
        style: {
          position: 'relative',
          display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center',
          width: 28, height: 28, flexShrink: 0,
        },
      }, [
        ui.shape({
          key: `${key}:trailing-bg`, shape: 'rounded', radius: 999,
          fill: palette.raised, stroke: palette.border, strokeWidth: 1,
          interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
        }),
        ui.shape({
          key: `${key}:spinner`, shape: 'halo-glow', variant: 'spinner', radius: 7,
          phase: reducedMotion ? 0 : phase, translucent: true, emphasized: false, reducedMotion,
          ...haloEffectProps('spinner'),
          ...phaseAnimation(reducedMotion),
          color: palette.muted, fill: palette.muted,
          interactive: false, pointerEvents: 'none', style: { width: 14, height: 14 },
        }),
      ]));
    }

    const width = props.width === undefined ? undefined : Math.max(40, ui.num(props.width, 40));
    const children = [
      ui.shape({
        key: `${key}:glow`, shape: 'halo-glow', radius: 999,
        variant: 'button', phase, translucent, emphasized, reducedMotion, rim,
        ...haloEffectProps('button', rim),
        stateSource: 'parent',
        emphasizedReactive: {
          base: emphasized ? 1 : 0,
          terms: disabled ? {} : { hover: 1, focus: 1 },
        },
        ...phaseAnimation(reducedMotion),
        interactive: false, pointerEvents: 'none',
        style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }),
      ui.panel({
        key: `${key}:frost`, interactive: false, pointerEvents: 'none',
        style: ui.inset({
          left: 1, top: 1, right: 1, bottom: 1, borderRadius: 999,
          blur: true, blurAlpha: translucent ? 0.9 : 0.75, blurBrightness: 1,
        }),
      }),
      ui.shape({
        key: `${key}:tint`, shape: 'rounded-gradient', radius: 999,
        startColor: tintTop, endColor: tintBottom, angle: 90,
        interactive: false, pointerEvents: 'none',
        style: ui.inset({ left: 1, top: 1, right: 1, bottom: 1 }),
      }),
      ui.shape({
        key: `${key}:hover-fill`, shape: 'rounded-gradient', radius: 999,
        startColor: hoverTop, endColor: hoverBottom, angle: 90,
        stateSource: 'parent',
        opacityReactive: { base: 0, terms: hoverAllowed ? { hover: 1 } : {} },
        interactive: false, pointerEvents: 'none',
        style: ui.inset({ left: 1, top: 1, right: 1, bottom: 1 }),
      }),
      ui.shape({
        key: `${key}:border`, shape: 'rounded', radius: 999,
        fill: '#00000000', stroke: border, strokeWidth: 1,
        interactive: false, pointerEvents: 'none',
        style: ui.inset({ left: 1, top: 1, right: 1, bottom: 1 }),
      }),
      ui.shape({
        key: `${key}:hover`, shape: 'rounded', radius: 999,
        fill: '#00000000', stroke: '#00000000', strokeWidth: 1, stateSource: 'parent',
        fillReactive: {
          base: '#FFFFFFFF', alphaBase: 0,
          alphaTerms: disabled ? {} : { hover: 0.05, press: 0.08 },
        },
        strokeReactive: {
          base: '#FFFFFFFF', alphaBase: 0,
          alphaTerms: disabled ? {} : { hover: 0.22, press: 0.3 },
        },
        interactive: false, pointerEvents: 'none',
        style: ui.inset({ left: 1, top: 1, right: 1, bottom: 1 }),
      }),
      ui.shape({
        key: `${key}:hover-border`, shape: 'rounded', radius: 999,
        fill: '#00000000', stroke: '#FFFFFFFF', strokeWidth: 1, stateSource: 'parent',
        strokeReactive: {
          base: '#FFFFFFFF', alphaBase: 0,
          alphaTerms: disabled ? {} : { hover: 0.45, focus: 0.7 },
        },
        interactive: false, pointerEvents: 'none',
        style: ui.inset({ left: 1, top: 1, right: 1, bottom: 1 }),
      }),
      ui.shape({
        key: `${key}:focus`, shape: 'rounded', radius: 999,
        fill: '#00000000', stroke: '#FFFFFFFF', strokeWidth: 2, stateSource: 'parent',
        strokeReactive: {
          base: '#FFFFFFFF', alphaBase: 0, alphaTerms: disabled ? {} : { focusVisible: 0.3 },
        },
        interactive: false, pointerEvents: 'none',
        style: ui.inset({ left: 2, top: 2, right: 2, bottom: 2 }),
      }),
      ui.row({
        key: `${key}:content`, interactive: false, pointerEvents: 'none',
        style: {
          display: 'flex', flexDirection: 'row', alignItems: 'center', justifyContent: 'center',
          gap: 10, minHeight: 46, paddingLeft: 26, paddingRight: 26, paddingTop: 0, paddingBottom: 0,
          ...(width !== undefined ? { width: 'fill' } : {}),
        },
      }, contentChildren),
    ];

    const clickable = !disabled && typeof props.onClick === 'string' && props.onClick.trim().length > 0;
    return ui.button({
      key,
      style: {
        display: 'flex', flexDirection: 'column', alignItems: 'stretch', justifyContent: 'center',
        width: width ?? 'fit', minHeight: 46, borderRadius: 999, position: 'relative',
        ...(disabled ? { opacity: 0.5 } : {}),
        ...withShadowStyles(palette, props),
        cursor: disabled ? 'default' : 'pointer',
      },
      scaleTo: reducedMotion ? 1 : 0.96,
      scaleSignal: 'press',
      interactive: true, disabled,
      role: 'button',
      ariaLabel: loading ? loadingText : label,
      ariaBusy: loading,
      ...(disabled ? { ariaDisabled: true } : {}),
      dataSlot: 'halo-button',
      dataState: loading ? 'loading' : disabled ? 'disabled' : 'idle',
      stateValues: { disabled, selected: false },
      stateMotions: motions,
      ...(clickable ? { onClick: props.onClick } : {}),
      children,
    });
  }
}

function withShadowStyles(palette, props) {
  if (props.shadow === false) return {};
  const shadow = withOpacity('#FF000000', 0.42);
  return {
    shadowColor: shadow, shadowBlur: 12, shadowInnerAlpha: 0.12,
  };
}

/**
 * HaloCard — frosted card with header/description/action/content/footer slots, gradient rim
 * and native halo-glow underlay. `padding` maps to the source p-4/p-6/p-8 spacing.
 */
export class CultHaloCard extends AbstractSurfaceComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 'cult:halo-card');
    const palette = CultFoundation.colors(props.colors);
    const translucent = props.translucent !== false;
    const paddingKey = ui.str(props.padding, 'md');
    if (!Object.hasOwn(PADDING, paddingKey)) {
      throw new RangeError(`Unknown HaloCard padding: ${paddingKey}`);
    }
    const pad = PADDING[paddingKey];
    const phase = phaseFor(props.phase);
    const reducedMotion = reducedMotionFor(props.reducedMotion);
    const rim = ui.str(props.rim, 'default').toLowerCase();
    if (rim !== 'default' && rim !== 'success' && rim !== 'destructive') {
      throw new RangeError(`Unknown HaloCard rim: ${rim}`);
    }
    const interactive = props.interactive !== false;
    const emphasized = props.emphasized === true || props.hovered === true || props.focused === true;
    const width = props.width === undefined ? 'fill' : Math.max(120, ui.num(props.width, 280));
    const border = palette.border;
    const tint = surfaceTint(palette, translucent);
    const [tintTop, tintBottom] = tint;
    const foreground = palette.text;
    const muted = palette.muted;

    const innerTextWidth = typeof width === 'number' ? Math.max(80, width - pad * 2) : undefined;
    const headerTextWidth = typeof width === 'number'
      ? Math.max(80, innerTextWidth - (props.action !== undefined ? 62 : 0)) : undefined;
    const sections = [];
    if (props.title !== undefined || props.description !== undefined || props.action !== undefined) {
      const headerText = [];
      if (props.title !== undefined) {
        headerText.push(haloText(`${key}:title`, props.title, {
          size: 18, lineHeight: 23, weight: 600, color: withOpacity(palette.text, 1),
          wrap: false, maxLines: 1,
          ...(headerTextWidth !== undefined ? { style: { width: headerTextWidth } } : {}),
        }));
      }
      if (props.description !== undefined) {
        headerText.push(haloText(`${key}:description`, props.description, {
          size: 14, lineHeight: 23, weight: 400, color: muted, wrap: true, maxLines: 4,
          ...(headerTextWidth !== undefined
            ? { style: { width: headerTextWidth, maxTextWidth: headerTextWidth } } : {}),
        }));
      }
      const headerChildren = [ui.column({
        key: `${key}:header-text`, interactive: false, pointerEvents: 'none',
        style: { display: 'flex', flexDirection: 'column', gap: 6, alignItems: 'stretch', flexGrow: 1, flexShrink: 1, minWidth: 0 },
      }, headerText)];
      if (props.action !== undefined) headerChildren.push(props.action);
      sections.push(ui.row({
        key: `${key}:header`, interactive: false, pointerEvents: 'none',
        style: {
          display: 'flex', flexDirection: 'row', alignItems: 'start', justifyContent: 'between',
          gap: 16, width: 'fill',
        },
      }, headerChildren));
    }
    if (props.content !== undefined) {
      const content = Array.isArray(props.content) && props.content.every(item => item && typeof item === 'object')
        ? props.content
        : [typeof props.content === 'string' ? haloText(`${key}:body`, props.content, {
          size: 14, lineHeight: 23, weight: 400, color: withOpacity(palette.text, 0.9), wrap: true, maxLines: 8,
          ...(innerTextWidth !== undefined
            ? { style: { width: innerTextWidth, maxTextWidth: innerTextWidth } } : {}),
        }) : props.content];
      sections.push(ui.column({
        key: `${key}:content`, interactive: false, pointerEvents: 'none',
        style: { display: 'flex', flexDirection: 'column', gap: 12, alignItems: 'stretch', width: 'fill', minHeight: 0 },
      }, content));
    }
    if (props.footer !== undefined) {
      const footer = Array.isArray(props.footer) ? props.footer : [props.footer];
      const footerChildren = footer.map((item, index) => typeof item === 'string'
        ? haloText(`${key}:footer:${index}`, item, {
          size: 14, lineHeight: 20, weight: 400, color: muted, wrap: false, maxLines: 1,
        }) : item);
      sections.push(ui.row({
        key: `${key}:footer`, interactive: false, pointerEvents: 'none',
        style: {
          display: 'flex', flexDirection: 'row', flexWrap: 'wrap', alignItems: 'center',
          justifyContent: props.footerJustify === 'between' ? 'between' : 'end',
          gap: 8, width: 'fill',
        },
      }, footerChildren));
    }
    if (Array.isArray(props.children)) sections.push(...props.children);

    const innerRadius = 15;
    return ui.panel({
      key,
      style: {
        position: 'relative', width, borderRadius: 16,
        cursor: props.cursor ?? (props.onClick ? 'pointer' : 'default'),
        ...withShadowStyles(palette, props),
      },
      interactive,
      pointerEvents: interactive ? 'auto' : 'none',
      role: 'group',
      ariaLabel: props.ariaLabel === undefined ? 'Card' : ui.str(props.ariaLabel, 'Card'),
      dataSlot: 'halo-card',
      dataState: emphasized ? 'emphasized' : 'idle',
      stateMotions: hoverMotion(reducedMotion),
      ...(typeof props.onClick === 'string' && props.onClick.trim().length > 0
        ? { onClick: props.onClick } : {}),
      children: [
        ...layeredGlow(`${key}:shell`, {
          variant: 'card', radius: 16, outerRadius: 16, innerRadius, phase, translucent, emphasized,
          reducedMotion, rim, palette, border, tint: [tintTop, tintBottom], fillClip: true,
          stateSource: 'parent',
          emphasizedReactive: {
            base: emphasized ? 1 : 0,
            terms: interactive ? { hover: 1, focus: 1 } : {},
          },
          focusTerms: {},
        }),
        ui.column({
          key: `${key}:surface`, interactive: false, pointerEvents: 'none',
          style: {
            display: 'flex', flexDirection: 'column', gap: 24, alignItems: 'stretch',
            width: 'fill',
            paddingLeft: pad, paddingRight: pad, paddingTop: pad, paddingBottom: pad,
          },
        }, sections),
      ],
    });
  }
}

/**
 * HaloInput — single-line text field shell with frosted fill, gradient underglow,
 * invalid and disabled states, leading/trailing icon slots and host-owned text value.
 */
export class CultHaloInput extends AbstractFieldComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 'cult:halo-input');
    const palette = CultFoundation.colors(props.colors);
    const translucent = props.translucent !== false;
    const invalid = props.invalid === true;
    const field = fieldTextModel(props);
    const disabled = field.disabled;
    const focused = field.focused;
    const reducedMotion = reducedMotionFor(props.reducedMotion);
    const motions = motionsFor(reducedMotion);
    const phase = phaseFor(props.phase);
    const emphasized = props.emphasized === true || props.hovered === true || focused;
    const width = props.width === undefined ? 'fill' : Math.max(120, ui.num(props.width, 280));
    const border = invalid ? multiplyAlpha(palette.danger, 0.7) : multiplyAlpha(palette.border, 0.8);
    const tint = surfaceTint(palette, translucent);
    const [tintTop, tintBottom] = tint;
    const value = field.value;
    const placeholder = ui.str(props.placeholder, '');
    const hasText = value.length > 0;
    const foreground = hasText ? palette.text : palette.muted;
    const display = hasText ? value : placeholder;
    const fontSize = 16;
    const lineHeight = 24;

    const contentChildren = [];
    if (props.leadingIcon) {
      contentChildren.push(svgIcon(`${key}:leading`, props.leadingIcon, palette.muted));
    }
    contentChildren.push(haloText(`${key}:value`, display, {
      size: fontSize, lineHeight, weight: 400, color: disabled ? withOpacity(palette.muted, 0.6) : foreground,
      wrap: false, maxLines: 1, textOffsetX: -field.scrollOffset,
      style: { flexGrow: 1, flexShrink: 1, minWidth: 0, whiteSpace: 'nowrap' },
    }));
    if (props.trailingIcon) {
      contentChildren.push(svgIcon(`${key}:trailing`, props.trailingIcon, palette.muted));
    }

    const focusAction = fieldFocusAction(props);
    const clickable = !disabled && focusAction !== undefined;
    const textX = 14 + (props.leadingIcon ? 24 : 0);
    const trailingInset = props.trailingIcon ? 24 : 0;
    const decorations = fieldDecoration(key, field, {
      x: textX, y: 12, lineHeight,
      maxWidth: typeof width === 'number' ? Math.max(1, width - textX - 14 - trailingInset) : undefined,
      caretColor: palette.text, selectionColor: withOpacity(palette.accent, 0.35),
    });
    return ui.button({
      key,
      style: {
        position: 'relative', width, minHeight: 48, borderRadius: 12,
        display: 'flex', flexDirection: 'column', alignItems: 'stretch', justifyContent: 'center',
        ...(disabled ? { opacity: 0.5, cursor: 'default' } : { cursor: focusAction ? 'text' : 'default' }),
        ...withShadowStyles(palette, props),
      },
      interactive: !disabled, disabled,
      stateValues: { disabled, selected: false },
      stateMotions: motions,
      ...(clickable ? { onClick: focusAction } : {}),
      children: [
        ...layeredGlow(`${key}:shell`, {
          variant: 'input', radius: 12, outerRadius: 12, innerRadius: 11,
          phase, translucent, emphasized, reducedMotion, palette, border, tint: [tintTop, tintBottom],
          fillClip: true, focusTerms: { focus: 0.3 },
        }),
        ui.row({
          key: `${key}:content`, interactive: false, pointerEvents: 'none',
          style: {
            display: 'flex', flexDirection: 'row', alignItems: 'center', gap: 8,
            minHeight: 48, paddingLeft: 14, paddingRight: 14, paddingTop: 0, paddingBottom: 0,
            width: 'fill',
          },
        }, contentChildren),
        ...decorations,
      ],
    });
  }
}

function singleLineText(key, value, options) {
  return haloText(key, value, { ...options, wrap: false, maxLines: 1 });
}

function haloShadow(props, palette) {
  return withShadowStyles(palette, props);
}

/**
 * HaloSwitch - frosted pill shell with radial underglow, gradient track and spring thumb.
 * Geometry follows the source track (40x22, 3px inset, 14px thumb; sm 34x18, 12px thumb)
 * inside the 1px wrapper and border. `onClick` is the host action for both toggles.
 */
export class CultHaloSwitch extends AbstractSelectionComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 'cult:halo-switch');
    const palette = CultFoundation.colors(props.colors);
    const translucent = props.translucent !== false;
    const size = ui.str(props.size, 'default');
    if (size !== 'sm' && size !== 'default') {
      throw new RangeError(`Unknown HaloSwitch size: ${size}`);
    }
    const reducedMotion = reducedMotionFor(props.reducedMotion);
    const phase = phaseFor(props.phase);
    const checked = props.checked === true;
    const disabled = props.disabled === true;
    const motion = motionsFor(reducedMotion);
    const outerWidth = size === 'sm' ? 36 : 42;
    const outerHeight = size === 'sm' ? 20 : 24;
    const thumbSize = size === 'sm' ? 12 : 14;
    const thumbX = checked ? outerWidth - 5 - thumbSize : 5;
    const thumbY = Math.round((outerHeight - thumbSize) / 2);
    const trackWidth = outerWidth - 2;
    const trackHeight = outerHeight - 2;
    const [tintTop, tintBottom] = surfaceTint(palette, translucent);
    const border = multiplyAlpha(palette.border, 0.8);

    const layers = [];
    if (translucent) {
      layers.push(ui.shape({
        key: `${key}:glow`, shape: 'halo-glow', radius: 999, variant: 'shell',
        phase, translucent, emphasized: false, reducedMotion,
        ...haloEffectProps('shell'),
        ...phaseAnimation(reducedMotion),
        interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }));
      layers.push(ui.panel({
        key: `${key}:frost`, interactive: false, pointerEvents: 'none',
        style: ui.inset({
          left: 0, top: 0, right: 0, bottom: 0, borderRadius: 999,
          blur: true, blurAlpha: 0.9, blurBrightness: 1,
        }),
      }));
    }
    layers.push(
      ui.shape({
        key: `${key}:tint`, shape: 'rounded-gradient', radius: 999,
        startColor: tintTop, endColor: tintBottom, angle: 90,
        interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }),
      ui.shape({
        key: `${key}:border`, shape: 'rounded', radius: 999,
        fill: '#00000000', stroke: border, strokeWidth: 1,
        interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }),
      ui.shape({
        key: `${key}:track`, shape: 'halo-glow', radius: 999, variant: 'switch',
        phase, progress: checked ? 1 : 0, translucent, emphasized: checked, reducedMotion,
        ...haloEffectProps('switch'),
        ...phaseAnimation(reducedMotion),
        interactive: false, pointerEvents: 'none',
        style: ui.absolute(1, 1, trackWidth, trackHeight),
      }),
      ui.shape({
        key: `${key}:thumb`, shape: 'rounded', radius: thumbSize / 2,
        fill: checked ? '#FFFFFFFF' : '#FFF5F2FA', stroke: '#1FFFFFFF', strokeWidth: 1,
        interactive: false, pointerEvents: 'none',
        style: ui.absolute(thumbX, thumbY, thumbSize, thumbSize),
      }),
      ui.shape({
        key: `${key}:focus`, shape: 'rounded', radius: 999,
        fill: '#00000000', stroke: '#FFFFFFFF', strokeWidth: 2, stateSource: 'parent',
        strokeReactive: {
          base: '#FFFFFFFF', alphaBase: 0,
          alphaTerms: disabled ? {} : { focusVisible: 0.3 },
        },
        interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }),
    );
    const clickable = !disabled && typeof props.onClick === 'string' && props.onClick.trim().length > 0;
    return ui.button({
      key,
      style: {
        position: 'relative', width: outerWidth, height: outerHeight,
        minWidth: outerWidth, minHeight: outerHeight, borderRadius: 999,
        display: 'flex', flexDirection: 'row', alignItems: 'center', justifyContent: 'center',
        ...(disabled ? { opacity: 0.5 } : {}),
        ...haloShadow(props, palette),
        cursor: disabled ? 'default' : 'pointer',
      },
      interactive: true, disabled,
      stateValues: { disabled, selected: checked },
      stateMotions: motion,
      ...(clickable ? { onClick: props.onClick } : {}),
      children: layers,
    });
  }
}

function parseSegmentedItems(props, label) {
  const items = props.items === undefined ? [] : props.items;
  if (!Array.isArray(items)) throw new TypeError(`${label} items must be an array.`);
  const seen = new Set();
  return items.map((item, index) => {
    if (!item || typeof item !== 'object' || Array.isArray(item)) {
      throw new TypeError(`${label} item ${index} must be an object.`);
    }
    const value = typeof item.value === 'string' ? item.value.trim() : '';
    if (!value) throw new TypeError(`${label} item ${index} value must be a nonblank string.`);
    if (seen.has(value)) throw new RangeError(`${label} duplicate item value: ${value}`);
    seen.add(value);
    if (item.disabled !== undefined && typeof item.disabled !== 'boolean') {
      throw new TypeError(`${label} item ${index} disabled must be boolean.`);
    }
    const action = item.onClick !== undefined ? item.onClick : item.action;
    if (action !== undefined && typeof action !== 'string') {
      throw new TypeError(`${label} item ${index} action must be a string.`);
    }
    return {
      value,
      label: item.label === undefined ? value : item.label,
      disabled: item.disabled === true,
      onClick: typeof action === 'string' ? action : undefined,
    };
  });
}

function renderSegmented(props, kind) {
  const label = kind === 'toggle-group' ? 'HaloToggleGroup' : 'HaloSegmented';
  const key = ui.str(props.key, kind === 'toggle-group' ? 'cult:halo-toggle-group' : 'cult:halo-segmented');
  const palette = CultFoundation.colors(props.colors);
  const items = parseSegmentedItems(props, label);
  const translucent = props.translucent !== false;
  const disabled = props.disabled === true;
  const reducedMotion = reducedMotionFor(props.reducedMotion);
  const phase = phaseFor(props.phase);
  const selected = props.value === undefined
    ? (items[0]?.value ?? '')
    : typeof props.value === 'string' ? props.value : (() => {
      throw new TypeError(`${label} value must be a string.`);
    })();
  const activeIndex = items.findIndex(item => item.value === selected);
  const count = Math.max(1, items.length);
  let totalWidth;
  if (props.width !== undefined) {
    totalWidth = Math.max(120, ui.num(props.width, 320));
  } else {
    const longest = items.reduce((max, item) => Math.max(max, String(item.label ?? '').length), 0);
    const slot = Math.max(92, 32 + longest * 7.6);
    totalWidth = items.length === 0 ? 140 : 12 + slot * items.length;
  }
  const slotWidth = items.length === 0 ? 0 : (totalWidth - 12) / count;
  const [tintTop, tintBottom] = surfaceTint(palette, translucent);

  const layers = [
    ui.shape({
      key: `${key}:glow`, shape: 'halo-glow', radius: 999,
      variant: kind === 'toggle-group' ? 'toggle-group' : 'segmented',
      phase, translucent, emphasized: false, reducedMotion,
      ...haloEffectProps(kind === 'toggle-group' ? 'toggle-group' : 'segmented'),
      ...phaseAnimation(reducedMotion),
      interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
    }),
  ];
  if (translucent) {
    layers.push(ui.panel({
      key: `${key}:frost`, interactive: false, pointerEvents: 'none',
      style: ui.inset({
        left: 1, top: 1, right: 1, bottom: 1, borderRadius: 999,
        blur: true, blurAlpha: 0.9, blurBrightness: 1,
      }),
    }));
  }
  layers.push(
    ui.shape({
      key: `${key}:tint`, shape: 'rounded-gradient', radius: 999,
      startColor: tintTop, endColor: tintBottom, angle: 90,
      interactive: false, pointerEvents: 'none', style: ui.inset({ left: 1, top: 1, right: 1, bottom: 1 }),
    }),
    ui.shape({
      key: `${key}:border`, shape: 'rounded', radius: 999,
      fill: '#00000000', stroke: palette.border, strokeWidth: 1,
      interactive: false, pointerEvents: 'none', style: ui.inset({ left: 1, top: 1, right: 1, bottom: 1 }),
    }),
  );
  if (activeIndex >= 0 && items.length > 0) {
    const thumbX = 6 + activeIndex * slotWidth;
    layers.push(ui.shape({
      key: `${key}:thumb`, shape: 'rounded-gradient', radius: 999,
      startColor: withOpacity(palette.surface, 0.95), endColor: withOpacity(palette.raised, 0.25),
      angle: 90, interactive: false, pointerEvents: 'none',
      style: ui.absolute(thumbX, 6, slotWidth, 36),
    }));
    layers.push(ui.shape({
      key: `${key}:thumb-border`, shape: 'rounded', radius: 999,
      fill: '#00000000', stroke: '#1AFFFFFF', strokeWidth: 1,
      interactive: false, pointerEvents: 'none',
      style: ui.absolute(thumbX, 6, slotWidth, 36),
    }));
  }

  const motion = motionsFor(reducedMotion);
  const buttons = items.map((item, index) => {
    const itemDisabled = disabled || item.disabled;
    const active = index === activeIndex;
    const itemKey = `${key}:item:${item.value}`;
    const clickable = !itemDisabled && item.onClick !== undefined && item.onClick.trim().length > 0;
    const labelNode = singleLineText(`${itemKey}:label`, item.label, {
      size: 14, lineHeight: 20, weight: 500,
      color: active ? palette.text : palette.muted, align: 'center',
      style: { textAlign: 'center' },
    });
    return ui.button({
      key: itemKey,
      style: {
        position: 'relative', display: 'flex', flexDirection: 'row',
        alignItems: 'center', justifyContent: 'center',
        width: slotWidth, height: 36, minWidth: slotWidth, minHeight: 36,
        paddingLeft: 16, paddingRight: 16, borderRadius: 999,
        cursor: itemDisabled ? 'default' : 'pointer',
        ...(itemDisabled ? { opacity: 0.5 } : {}),
      },
      interactive: true, disabled: itemDisabled,
      stateValues: { disabled: itemDisabled, selected: active },
      stateMotions: motion,
      ...(clickable ? { onClick: item.onClick } : {}),
      children: [
        ui.shape({
          key: `${itemKey}:focus`, shape: 'rounded', radius: 999,
          fill: '#00000000', stroke: '#FFFFFFFF', strokeWidth: 2, stateSource: 'parent',
          strokeReactive: {
            base: '#FFFFFFFF', alphaBase: 0,
            alphaTerms: itemDisabled ? {} : { focusVisible: 0.35 },
          },
          interactive: false, pointerEvents: 'none',
          style: ui.inset({ left: -16, top: 0, right: -16, bottom: 0 }),
        }),
        labelNode,
      ],
    });
  });
  layers.push(ui.row({
    key: `${key}:items`, interactive: false, pointerEvents: 'none',
    style: {
      position: 'absolute', left: 6, top: 6, width: totalWidth - 12, height: 36,
      display: 'flex', flexDirection: 'row', alignItems: 'center', justifyContent: 'start', gap: 0,
    },
  }, buttons));

  return ui.panel({
    key, interactive: false, pointerEvents: 'none',
    style: { position: 'relative', width: totalWidth, height: 48 },
    children: layers,
  });
}

/** HaloSegmented - single-select pill with a sliding thumb and native gradient underglow. */
export class CultHaloSegmented extends AbstractSelectionComponent {
  static render(props = {}) {
    return renderSegmented(props, 'segmented');
  }
}

/** HaloToggleGroup - source-identical single-select toggle pill; kept as its own named export. */
export class CultHaloToggleGroup extends AbstractSelectionComponent {
  static render(props = {}) {
    return renderSegmented(props, 'toggle-group');
  }
}

const BADGE_CHROME_VARIANTS = new Set(['default', 'secondary', 'destructive', 'outline']);

/**
 * HaloBadge - frosted chromed pill with rim blobs, tabular/compact count sizing,
 * optional live dot and minimal ghost/link variants.
 */
export class CultHaloBadge extends AbstractSurfaceComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 'cult:halo-badge');
    const palette = CultFoundation.colors(props.colors);
    const variant = ui.str(props.variant, 'default').toLowerCase();
    if (!BADGE_CHROME_VARIANTS.has(variant) && variant !== 'ghost' && variant !== 'link') {
      throw new RangeError(`Unknown HaloBadge variant: ${variant}`);
    }
    const label = props.label !== undefined ? String(props.label) : (props.children !== undefined ? String(props.children) : '');
    const translucent = props.translucent !== false;
    const interactive = props.interactive !== false;
    const live = props.live === true;
    const tabularNums = props.tabularNums === true;
    const reducedMotion = reducedMotionFor(props.reducedMotion);
    const phase = phaseFor(props.phase);
    const emphasized = interactive && (props.emphasized === true || props.hovered === true);
    const clickable = interactive && typeof props.onClick === 'string' && props.onClick.trim().length > 0;
    const motion = motionsFor(reducedMotion);
    const stateValues = { disabled: false, selected: false };

    if (!BADGE_CHROME_VARIANTS.has(variant)) {
      const color = variant === 'link' ? palette.text : palette.muted;
      const fill = variant === 'ghost' && emphasized ? withOpacity(palette.raised, 0.5) : '#00000000';
      const content = ui.row({
        key: `${key}:content`, interactive: false, pointerEvents: 'none',
        style: {
          display: 'flex', flexDirection: 'row', alignItems: 'center', justifyContent: 'center',
          gap: 4, minHeight: 22, paddingLeft: 10, paddingRight: 10,
        },
      }, [
        singleLineText(`${key}:label`, label, {
          size: 12, lineHeight: 16, weight: 600, color, align: 'center',
          style: { textAlign: 'center' },
        }),
      ]);
      const children = [];
      if (fill !== '#00000000') {
        children.push(ui.shape({
          key: `${key}:fill`, shape: 'rounded', radius: 6, fill,
          interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
        }));
      }
      children.push(content);
      const style = {
        position: 'relative', display: 'flex', flexDirection: 'row', alignItems: 'center',
        justifyContent: 'center', width: 'fit', minHeight: 22, borderRadius: 6,
        cursor: clickable ? 'pointer' : 'default',
      };
      if (!interactive) {
        return ui.panel({
          key, interactive: false, pointerEvents: 'none', style,
          children: children.filter(child => child.key !== `${key}:fill`),
        });
      }
      return ui.button({
        key, style, interactive: true, disabled: false, stateValues, stateMotions: motion,
        ...(clickable ? { onClick: props.onClick } : {}), children,
      });
    }

    const singleDigitCircle = tabularNums && !live && label.length === 1;
    const multiDigitTabular = tabularNums && !live && label.length > 1;
    const color = variant === 'secondary' ? palette.muted
      : variant === 'destructive' ? palette.danger : palette.text;
    const rim = variant === 'destructive' ? 'destructive' : 'default';
    const padX = singleDigitCircle ? 0 : multiDigitTabular ? 8 : 10;
    const border = emphasized ? withOpacity(palette.accent, 0.5) : multiplyAlpha(palette.border, 0.8);
    const tintTop = translucent ? withOpacity(palette.surface, emphasized ? 0.88 : 0.82)
      : palette.surface;
    const tintBottom = translucent ? withOpacity(palette.surface, emphasized ? 0.74 : 0.70)
      : mixColor(palette.surface, palette.raised, emphasized ? 0.10 : 0.06);
    const box = ui.inset({ left: 1, top: 1, right: 1, bottom: 1 });
    const layers = [
      ui.shape({
        key: `${key}:glow`, shape: 'halo-glow', radius: 999, variant: 'badge',
        phase, translucent, emphasized, reducedMotion, rim,
        ...haloEffectProps('badge', rim),
        ...phaseAnimation(reducedMotion),
        interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }),
    ];
    if (translucent) {
      layers.push(ui.panel({
        key: `${key}:frost`, interactive: false, pointerEvents: 'none',
        style: ui.inset({
          left: 1, top: 1, right: 1, bottom: 1, borderRadius: 999,
          blur: true, blurAlpha: 0.9, blurBrightness: 1,
        }),
      }));
    }
    layers.push(
      ui.shape({
        key: `${key}:tint`, shape: 'rounded-gradient', radius: 999,
        startColor: tintTop, endColor: tintBottom, angle: 90,
        interactive: false, pointerEvents: 'none', style: box,
      }),
      ui.shape({
        key: `${key}:border`, shape: 'rounded', radius: 999,
        fill: '#00000000', stroke: border, strokeWidth: 1,
        interactive: false, pointerEvents: 'none', style: box,
      }),
    );
    const contentChildren = [];
    if (live) {
      contentChildren.push(ui.shape({
        key: `${key}:live`, shape: 'halo-glow', radius: 3, variant: 'badge-live',
        phase, translucent: true, emphasized: false, reducedMotion, color, fill: color,
        ...haloEffectProps('badge-live'),
        ...phaseAnimation(reducedMotion),
        interactive: false, pointerEvents: 'none',
        style: { width: 6, height: 6, flexShrink: 0, alignSelf: 'center' },
      }));
    }
    contentChildren.push(singleLineText(`${key}:label`, label, {
      size: 10, lineHeight: 10, weight: 500, color, align: 'center',
      style: { textAlign: 'center' },
    }));
    layers.push(ui.row({
      key: `${key}:content`, interactive: false, pointerEvents: 'none',
      style: {
        display: 'flex', flexDirection: 'row', alignItems: 'center', justifyContent: 'center',
        gap: 4, height: 18, ...(singleDigitCircle ? { width: 18 } : {}),
        ...(multiDigitTabular ? { minWidth: 18 } : {}),
        paddingLeft: padX, paddingRight: padX,
      },
    }, contentChildren));

    const style = {
      position: 'relative', display: 'flex', flexDirection: 'row', alignItems: 'center',
      justifyContent: 'center', width: singleDigitCircle ? 22 : 'fit', height: 22,
      ...(singleDigitCircle || multiDigitTabular ? { minWidth: 22 } : {}), minHeight: 22,
      borderRadius: 999, cursor: clickable ? 'pointer' : 'default',
      ...haloShadow(props, palette),
    };
    if (!interactive) {
      return ui.panel({ key, interactive: false, pointerEvents: 'none', style, children: layers });
    }
    return ui.button({
      key, style, interactive: true, disabled: false, stateValues, stateMotions: motion,
      ...(clickable ? { onClick: props.onClick } : {}), children: layers,
    });
  }
}

/**
 * HaloProgress - frosted track with native glow bands, determinate fill or
 * indeterminate 40% strip (value={null}). Width defaults to 420px with a 128px floor.
 */
export class CultHaloProgress extends AbstractSurfaceComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 'cult:halo-progress');
    const palette = CultFoundation.colors(props.colors);
    const translucent = props.translucent !== false;
    const reducedMotion = reducedMotionFor(props.reducedMotion);
    const phase = phaseFor(props.phase);
    const width = Math.max(128, props.width === undefined ? 420 : ui.num(props.width, 420));
    const value = props.value;
    if (value !== undefined && value !== null && (typeof value !== 'number' || !Number.isFinite(value))) {
      throw new TypeError('Cult progress value must be a finite number or null.');
    }
    const min = props.min === undefined ? 0 : props.min;
    const max = props.max === undefined ? 100 : props.max;
    if (typeof min !== 'number' || !Number.isFinite(min) || typeof max !== 'number' || !Number.isFinite(max)) {
      throw new TypeError('Cult progress min and max must be finite numbers.');
    }
    const indeterminate = value === undefined || value === null;
    const span = max - min;
    const pct = indeterminate || span <= 0 ? 0 : Math.max(0, Math.min(1, (value - min) / span));
    const showValue = props.showValue === true;
    const hasLabel = props.label !== undefined && props.label !== null;
    const labelText = hasLabel ? String(props.label) : '';
    const valueText = indeterminate ? '' : `${Math.round(pct * 100)}%`;

    const rootChildren = [];
    if (hasLabel || showValue) {
      const headerChildren = [];
      if (hasLabel) {
        headerChildren.push(singleLineText(`${key}:label`, labelText, {
          size: 12, lineHeight: 18, weight: 500, color: palette.text, align: 'left',
        }));
      }
      if (showValue) {
        headerChildren.push(singleLineText(`${key}:value`, valueText, {
          size: 12, lineHeight: 18, weight: 400, color: palette.muted, align: 'right',
        }));
      }
      rootChildren.push(ui.row({
        key: `${key}:header`, interactive: false, pointerEvents: 'none',
        style: {
          display: 'flex', flexDirection: 'row', alignItems: 'center',
          justifyContent: hasLabel ? 'between' : 'start', gap: 12, width,
        },
      }, headerChildren));
    }

    const trackChildren = [
      ui.shape({
        key: `${key}:glow`, shape: 'halo-glow', radius: 999, variant: 'progress',
        phase, translucent, emphasized: false, reducedMotion,
        ...haloEffectProps('progress'),
        ...phaseAnimation(reducedMotion),
        interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }),
    ];
    if (translucent) {
      trackChildren.push(ui.panel({
        key: `${key}:track:frost`, interactive: false, pointerEvents: 'none',
        style: ui.absolute(1, 1, width - 2, 8, {
          borderRadius: 999, blur: true, blurAlpha: 0.75, blurBrightness: 1,
        }),
      }));
      trackChildren.push(ui.shape({
        key: `${key}:track:fill`, shape: 'rounded-gradient', radius: 999,
        startColor: withOpacity(palette.raised, 0.55), endColor: withOpacity(palette.raised, 0.40),
        angle: 90, interactive: false, pointerEvents: 'none',
        style: ui.absolute(1, 1, width - 2, 8),
      }));
    } else {
      trackChildren.push(ui.shape({
        key: `${key}:track:fill`, shape: 'rounded', radius: 999,
        fill: palette.raised, interactive: false, pointerEvents: 'none',
        style: ui.absolute(1, 1, width - 2, 8),
      }));
    }
    trackChildren.push(ui.shape({
      key: `${key}:track:border`, shape: 'rounded', radius: 999,
      fill: '#00000000', stroke: palette.border, strokeWidth: 1,
      interactive: false, pointerEvents: 'none', style: ui.absolute(1, 1, width - 2, 8),
    }));
    if (indeterminate) {
      trackChildren.push(ui.shape({
        key: `${key}:indeterminate`, shape: 'halo-glow', radius: 3,
        variant: 'progress-indeterminate', phase, translucent, emphasized: false, reducedMotion,
        ...haloEffectProps('progress-indeterminate'),
        ...phaseAnimation(reducedMotion),
        interactive: false, pointerEvents: 'none', style: ui.absolute(2, 2, width - 4, 6),
      }));
    } else {
      const innerWidth = width - 4;
      const fillWidth = innerWidth * pct;
      const fillRadius = Math.min(fillWidth, 6) / 2;
      trackChildren.push(ui.shape({
        key: `${key}:fill`, shape: 'rounded-gradient', radius: fillRadius,
        startColor: palette.text, endColor: withOpacity(palette.text, 0.85), angle: 90,
        interactive: false, pointerEvents: 'none',
        style: ui.absolute(2, 2, fillWidth, 6),
      }));
      trackChildren.push(ui.shape({
        key: `${key}:fill:highlight`, shape: 'rounded', radius: Math.min(fillWidth, 6) / 2,
        fill: '#33FFFFFF', interactive: false, pointerEvents: 'none',
        style: ui.absolute(2, 2, fillWidth, 1),
      }));
    }
    rootChildren.push(ui.panel({
      key: `${key}:frame`, interactive: false, pointerEvents: 'none',
      style: { position: 'relative', width, height: 10 },
      children: trackChildren,
    }));

    return ui.column({
      key, interactive: false, pointerEvents: 'none',
      style: {
        display: 'flex', flexDirection: 'column', alignItems: 'stretch',
        gap: 8, width,
      },
    }, rootChildren);
  }
}

/**
 * HaloField - form layout with a 14px medium label, 8px gap and a 4px content stack
 * for control, description and validation error.
 */
export class CultHaloField extends AbstractFieldComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 'cult:halo-field');
    const palette = CultFoundation.colors(props.colors);
    const width = props.width === undefined ? 'fill' : Math.max(120, ui.num(props.width, 320));
    const hasLabel = props.label !== undefined && props.label !== null;
    const hasDescription = props.description !== undefined && props.description !== null;
    const hasError = props.error !== undefined && props.error !== null;
    const rawControl = props.control !== undefined ? props.control : props.children;
    const controls = Array.isArray(rawControl) ? rawControl.filter(item => item !== undefined && item !== null)
      : rawControl === undefined || rawControl === null ? [] : [rawControl];
    const rootChildren = [];
    if (hasLabel) {
      rootChildren.push(haloText(`${key}:label`, String(props.label), {
        size: 14, lineHeight: 19, weight: 500, color: palette.text, align: 'left',
        wrap: true, maxLines: 2, style: { width: 'fill' },
      }));
    }
    const content = [];
    content.push(...controls);
    if (hasDescription) {
      content.push(haloText(`${key}:description`, props.description, {
        size: 14, lineHeight: 21, weight: 400, color: palette.muted,
        wrap: true, maxLines: 4,
        style: { width: 'fill', ...(typeof width === 'number' ? { maxTextWidth: width } : {}) },
      }));
    }
    if (hasError) {
      content.push(haloText(`${key}:error`, props.error, {
        size: 14, lineHeight: 19, weight: 400, color: palette.danger,
        wrap: true, maxLines: 4,
        style: { width: 'fill', ...(typeof width === 'number' ? { maxTextWidth: width } : {}) },
      }));
    }
    if (content.length > 0) {
      rootChildren.push(ui.column({
        key: `${key}:content`, interactive: false, pointerEvents: 'none',
        style: {
          display: 'flex', flexDirection: 'column', alignItems: 'stretch',
          gap: 4, width: 'fill',
        },
      }, content));
    }
    return ui.column({
      key, interactive: false, pointerEvents: 'none',
      style: {
        display: 'flex', flexDirection: 'column', alignItems: 'stretch',
        gap: 8, width,
      },
    }, rootChildren);
  }
}

export const CULT_FOUNDATION = CultFoundation;

/**
 * HaloTextarea - multiline form shell sharing HaloInput's frosted rim and focus ring.
 * Default four rows (5.5rem floor) with 16/24 Inter text and 14/10px inner insets.
 */
export class CultHaloTextarea extends AbstractFieldComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 'cult:halo-textarea');
    const palette = CultFoundation.colors(props.colors);
    const translucent = props.translucent !== false;
    const invalid = props.invalid === true;
    const field = fieldTextModel(props);
    const disabled = field.disabled;
    const focused = field.focused;
    const reducedMotion = reducedMotionFor(props.reducedMotion);
    const motions = motionsFor(reducedMotion);
    const phase = phaseFor(props.phase);
    const rows = Math.max(1, Math.min(20, Math.round(ui.num(props.rows, 4))));
    const height = rows * 24 + 20;
    const width = props.width === undefined ? 'fill' : Math.max(120, ui.num(props.width, 320));
    const emphasized = props.emphasized === true || props.hovered === true || focused;
    const border = invalid ? multiplyAlpha(palette.danger, 0.7) : multiplyAlpha(palette.border, 0.8);
    const [tintTop, tintBottom] = surfaceTint(palette, translucent);
    const value = field.value;
    const placeholder = ui.str(props.placeholder, '');
    const hasText = value.length > 0;
    const display = hasText ? value : placeholder;
    const color = disabled ? withOpacity(palette.muted, 0.6) : hasText ? palette.text : palette.muted;
    const focusAction = fieldFocusAction(props);
    const clickable = !disabled && focusAction !== undefined;
    const decorations = fieldDecoration(key, field, {
      x: 14, y: 10, lineHeight: 24,
      maxWidth: typeof width === 'number' ? Math.max(1, width - 28) : undefined,
      caretColor: palette.text, selectionColor: withOpacity(palette.accent, 0.35),
    });
    return ui.button({
      key,
      style: {
        position: 'relative', width, minHeight: height, borderRadius: 12,
        display: 'flex', flexDirection: 'column', alignItems: 'stretch', justifyContent: 'start',
        ...(disabled ? { opacity: 0.5, cursor: 'default' } : { cursor: clickable ? 'text' : 'default' }),
        ...withShadowStyles(palette, props),
      },
      interactive: !disabled, disabled,
      stateValues: { disabled, selected: false },
      stateMotions: motions,
      ...(clickable ? { onClick: focusAction } : {}),
      children: [
        ...layeredGlow(`${key}:shell`, {
          variant: 'input', radius: 12, outerRadius: 12, innerRadius: 11,
          phase, translucent, emphasized, reducedMotion, palette, border, tint: [tintTop, tintBottom],
          fillClip: true, focusTerms: { focus: 0.3 },
        }),
        ui.column({
          key: `${key}:content`, interactive: false, pointerEvents: 'none',
          style: {
            display: 'flex', flexDirection: 'column', alignItems: 'stretch',
            minHeight: height, width: 'fill',
            paddingLeft: 14, paddingRight: 14, paddingTop: 10, paddingBottom: 10,
          },
        }, [
          haloText(`${key}:value`, display, {
            size: 16, lineHeight: 24, weight: 400, color, wrap: true, maxLines: rows,
            textOffsetX: -field.scrollOffset,
            style: { width: 'fill' },
          }),
        ]),
        ...decorations,
      ],
    });
  }
}

function parseTabsItems(props, label) {
  const items = props.items === undefined ? [] : props.items;
  if (!Array.isArray(items)) throw new TypeError(`${label} items must be an array.`);
  const seen = new Set();
  return items.map((item, index) => {
    if (!item || typeof item !== 'object' || Array.isArray(item)) {
      throw new TypeError(`${label} item ${index} must be an object.`);
    }
    const value = typeof item.value === 'string' ? item.value.trim() : '';
    if (!value) throw new TypeError(`${label} item ${index} value must be a nonblank string.`);
    if (seen.has(value)) throw new RangeError(`${label} duplicate item value: ${value}`);
    seen.add(value);
    if (item.disabled !== undefined && typeof item.disabled !== 'boolean') {
      throw new TypeError(`${label} item ${index} disabled must be boolean.`);
    }
    if (item.width !== undefined && (typeof item.width !== 'number' || !Number.isFinite(item.width)
        || item.width <= 0)) {
      throw new TypeError(`${label} item ${index} width must be a positive finite number.`);
    }
    if (item.onClick !== undefined && typeof item.onClick !== 'string') {
      throw new TypeError(`${label} item ${index} action must be a string.`);
    }
    return {
      value,
      label: item.label === undefined ? value : String(item.label),
      disabled: item.disabled === true,
      width: item.width,
      onClick: item.onClick,
    };
  });
}

/**
 * HaloTabs - gradient-indicator navigation tabs in underline and frosted pill variants.
 * The indicator keys (`:indicator`, `:indicator:border`) are host-animatable.
 */
export class CultHaloTabs extends AbstractNavigationComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 'cult:halo-tabs');
    const palette = CultFoundation.colors(props.colors);
    const variant = ui.str(props.variant, 'underline').toLowerCase();
    if (variant !== 'underline' && variant !== 'pill') {
      throw new RangeError(`Unknown HaloTabs variant: ${variant}`);
    }
    const items = parseTabsItems(props, 'HaloTabs');
    const reducedMotion = reducedMotionFor(props.reducedMotion);
    const selected = props.value === undefined
      ? (items[0]?.value ?? '')
      : typeof props.value === 'string' ? props.value : (() => {
        throw new TypeError('HaloTabs value must be a string.');
      })();
    const activeIndex = items.findIndex(item => item.value === selected);
    const pill = variant === 'pill';
    const padX = pill ? 16 : 12;
    const gap = pill ? 0 : 24;
    const widths = items.map(item => item.width !== undefined ? item.width
      : Math.max(36, item.label.length * 7.7 + padX * 2));
    const itemsWidth = widths.reduce((sum, value) => sum + value, 0) + gap * Math.max(0, items.length - 1);
    const minWidth = pill ? itemsWidth + 10 : itemsWidth;
    let totalWidth;
    if (props.width !== undefined) {
      totalWidth = Math.max(minWidth, Math.max(120, ui.num(props.width, 320)));
    } else {
      totalWidth = Math.max(140, minWidth);
    }
    const listHeight = pill ? 46 : 38;
    const itemTop = pill ? 5 : 0;
    const offsets = [];
    let cursor = pill ? 5 : 0;
    for (let i = 0; i < items.length; i++) {
      offsets.push(cursor);
      cursor += widths[i] + gap;
    }
    const activeOffset = activeIndex >= 0 ? offsets[activeIndex] : 0;
    const activeWidth = activeIndex >= 0 ? widths[activeIndex] : 0;
    const motion = motionsFor(reducedMotion);

    const buttons = items.map((item, index) => {
      const itemKey = `${key}:item:${item.value}`;
      const active = index === activeIndex;
      const clickable = !item.disabled && typeof item.onClick === 'string' && item.onClick.trim().length > 0;
      return ui.button({
        key: itemKey,
        style: {
          position: 'relative', display: 'flex', flexDirection: 'row',
          alignItems: 'center', justifyContent: 'center',
          width: widths[index], height: 36, minWidth: widths[index], minHeight: 36,
          paddingLeft: padX, paddingRight: padX, borderRadius: pill ? 999 : 6,
          cursor: item.disabled ? 'default' : 'pointer',
          ...(item.disabled ? { opacity: 0.5 } : {}),
        },
        interactive: true, disabled: item.disabled,
        stateValues: { disabled: item.disabled, selected: active },
        stateMotions: motion,
        ...(clickable ? { onClick: item.onClick } : {}),
        children: [
          ui.shape({
            key: `${itemKey}:focus`, shape: 'rounded', radius: pill ? 999 : 6,
            fill: '#00000000', stroke: '#FFFFFFFF', strokeWidth: 2, stateSource: 'parent',
            strokeReactive: {
              base: '#FFFFFFFF', alphaBase: 0,
              alphaTerms: item.disabled ? {} : { focusVisible: 0.35 },
            },
            interactive: false, pointerEvents: 'none',
            style: ui.inset({ left: -padX, top: 0, right: -padX, bottom: 0 }),
          }),
          singleLineText(`${itemKey}:label`, item.label, {
            size: 14, lineHeight: 20, weight: 500,
            color: active ? palette.text : palette.muted, align: 'center',
            style: { textAlign: 'center' },
          }),
        ],
      });
    });
    const itemsRow = ui.row({
      key: `${key}:items`, interactive: false, pointerEvents: 'none',
      style: {
        position: 'absolute', left: pill ? 5 : 0, top: itemTop, width: itemsWidth, height: 36,
        display: 'flex', flexDirection: 'row', alignItems: 'center', justifyContent: 'start', gap,
      },
    }, buttons);

    const listChildren = [];
    if (pill) {
      listChildren.push(ui.panel({
        key: `${key}:list:frost`, interactive: false, pointerEvents: 'none',
        style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0, borderRadius: 999, blur: true, blurAlpha: 0.75, blurBrightness: 1 }),
      }));
      listChildren.push(ui.shape({
        key: `${key}:list:fill`, shape: 'rounded', radius: 999,
        fill: withOpacity(palette.raised, 0.25), interactive: false, pointerEvents: 'none',
        style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }));
      listChildren.push(ui.shape({
        key: `${key}:list:border`, shape: 'rounded', radius: 999,
        fill: '#00000000', stroke: palette.border, strokeWidth: 1,
        interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }));
      if (activeIndex >= 0) {
        listChildren.push(ui.shape({
          key: `${key}:indicator`, shape: 'rounded-gradient', radius: 999,
          startColor: withOpacity(palette.surface, 0.88), endColor: withOpacity(palette.surface, 0.72),
          angle: 90, interactive: false, pointerEvents: 'none',
          style: ui.absolute(activeOffset, 5, activeWidth, 36),
        }));
        listChildren.push(ui.shape({
          key: `${key}:indicator:border`, shape: 'rounded', radius: 999,
          fill: '#00000000', stroke: '#14FFFFFF', strokeWidth: 1,
          interactive: false, pointerEvents: 'none',
          style: ui.absolute(activeOffset, 5, activeWidth, 36),
        }));
      }
    } else {
      listChildren.push(ui.shape({
        key: `${key}:border`, shape: 'rect',
        fill: multiplyAlpha(palette.border, 0.5), interactive: false, pointerEvents: 'none',
        style: ui.absolute(0, 37, totalWidth, 1),
      }));
      if (activeIndex >= 0) {
        listChildren.push(ui.shape({
          key: `${key}:indicator`, shape: 'rounded-gradient', radius: 1,
          startColor: withOpacity('#FFFF0080', 0.85), endColor: withOpacity('#FF00D4FF', 0.88),
          angle: 0, interactive: false, pointerEvents: 'none',
          style: ui.absolute(activeOffset, 37, activeWidth, 2),
        }));
      }
    }
    listChildren.push(itemsRow);
    const list = ui.panel({
      key: `${key}:list`, interactive: false, pointerEvents: 'none',
      style: { position: 'relative', width: totalWidth, height: listHeight },
      children: listChildren,
    });

    const children = [list];
    if (props.content !== undefined && props.content !== null) {
      if (typeof props.content === 'string') {
        children.push(haloText(`${key}:content`, props.content, {
          size: 14, lineHeight: 23, weight: 400, color: palette.text, wrap: true, maxLines: 8,
          style: { width: totalWidth, maxTextWidth: totalWidth },
        }));
      } else if (Array.isArray(props.content)) {
        children.push(ui.column({
          key: `${key}:content`, interactive: false, pointerEvents: 'none',
          style: { display: 'flex', flexDirection: 'column', alignItems: 'stretch', gap: 8, width: totalWidth },
        }, props.content));
      } else {
        children.push(props.content);
      }
    }
    return ui.column({
      key, interactive: false, pointerEvents: 'none',
      style: { display: 'flex', flexDirection: 'column', alignItems: 'stretch', gap: 12, width: totalWidth },
    }, children);
  }
}

function renderHaloNotice(props, kind) {
  const label = kind === 'toast' ? 'HaloToast' : 'HaloNotification';
  const key = ui.str(props.key, kind === 'toast' ? 'cult:halo-toast' : 'cult:halo-notification');
  const palette = CultFoundation.colors(props.colors);
  const translucent = props.translucent !== false;
  const reducedMotion = reducedMotionFor(props.reducedMotion);
  const phase = phaseFor(props.phase);
  const width = Math.max(220, props.width === undefined ? 360 : ui.num(props.width, 360));
  const rim = ui.str(props.rim, 'default').toLowerCase();
  if (rim !== 'default' && rim !== 'success' && rim !== 'destructive') {
    throw new RangeError(`Unknown ${label} rim: ${rim}`);
  }
  if (props.onDismiss !== undefined && typeof props.onDismiss !== 'string') {
    throw new TypeError(`${label} onDismiss must be a string action.`);
  }
  const title = String(props.title === undefined ? (kind === 'toast' ? 'Toast' : 'Notification') : props.title);
  const hasDescription = props.description !== undefined && props.description !== null;
  const emphasized = props.hovered === true;
  const [tintTop, tintBottom] = surfaceTint(palette, translucent);
  const dismissible = typeof props.onDismiss === 'string' && props.onDismiss.trim().length > 0;
  const innerWidth = Math.max(80, width - 36);
  const textWidth = Math.max(80, innerWidth - (dismissible ? 44 : 0));
  const textChildren = [
    haloText(`${key}:title`, title, {
      size: 14, lineHeight: 19, weight: 600, color: palette.text, wrap: true, maxLines: 3,
      style: { width: textWidth, maxTextWidth: textWidth },
    }),
  ];
  if (hasDescription) {
    textChildren.push(haloText(`${key}:description`, props.description, {
      size: 14, lineHeight: 23, weight: 400, color: palette.muted, wrap: true, maxLines: 6,
      style: { width: textWidth, maxTextWidth: textWidth },
    }));
  }
  const rowChildren = [
    ui.column({
      key: `${key}:text`, interactive: false, pointerEvents: 'none',
      style: {
        display: 'flex', flexDirection: 'column', alignItems: 'stretch', gap: 6,
        width: textWidth, minWidth: 0,
      },
    }, textChildren),
  ];
  if (dismissible) {
    rowChildren.push(ui.button({
      key: `${key}:dismiss`,
      style: {
        position: 'relative', width: 32, height: 32, minWidth: 32, minHeight: 32,
        borderRadius: 999, display: 'flex', flexDirection: 'row',
        alignItems: 'center', justifyContent: 'center', cursor: 'pointer', flexShrink: 0,
      },
      interactive: true, disabled: false,
      stateValues: { disabled: false, selected: false },
      stateMotions: motionsFor(reducedMotion),
      onClick: props.onDismiss,
      children: [
        ...(kind === 'toast' ? [ui.shape({
          key: `${key}:dismiss:base`, shape: 'rounded', radius: 999,
          fill: withOpacity(palette.surface, 0.3), stroke: palette.border, strokeWidth: 1,
          interactive: false, pointerEvents: 'none',
          style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
        })] : []),
        ui.shape({
          key: `${key}:dismiss:hover`, shape: 'rounded', radius: 999,
          fill: '#00000000', stroke: '#00000000', stateSource: 'parent', interactive: false, pointerEvents: 'none',
          fillReactive: { base: palette.raised, alphaBase: 0, alphaTerms: { hover: 0.8, press: 0.8 } },
          style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
        }),
        ui.shape({
          key: `${key}:dismiss:focus`, shape: 'rounded', radius: 999,
          fill: '#00000000', stroke: '#FFFFFFFF', strokeWidth: 2, stateSource: 'parent',
          strokeReactive: { base: '#FFFFFFFF', alphaBase: 0, alphaTerms: { focusVisible: 0.3 } },
          interactive: false, pointerEvents: 'none',
          style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
        }),
        svgIcon(`${key}:dismiss-icon`, 'x', palette.muted, 16),
      ],
    }));
  }

  const innerRadius = 15;
  return ui.panel({
    key,
    style: {
      position: 'relative', width, borderRadius: 16,
      ...withShadowStyles(palette, props),
    },
    interactive: false, pointerEvents: 'none',
    children: [
      ui.shape({
        key: `${key}:shell:base`, shape: 'rounded', radius: 16,
        fill: palette.surface, stroke: '#00000000', strokeWidth: 0,
        interactive: false, pointerEvents: 'none',
        style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }),
      ...layeredGlow(`${key}:shell`, {
        variant: 'card', radius: 16, outerRadius: 16, innerRadius, phase, translucent, emphasized,
        reducedMotion, rim, palette, border: palette.border, tint: [tintTop, tintBottom], fillClip: true,
        focusTerms: {},
      }),
      ui.column({
        key: `${key}:surface`, interactive: false, pointerEvents: 'none',
        style: {
          display: 'flex', flexDirection: 'column', alignItems: 'stretch', width: 'fill',
          paddingLeft: 18, paddingRight: 18, paddingTop: 18, paddingBottom: 18,
        },
      }, [ui.row({
        key: `${key}:row`, interactive: false, pointerEvents: 'none',
        style: {
          display: 'flex', flexDirection: 'row', alignItems: 'start', justifyContent: 'start',
          gap: 12, width: 'fill',
        },
      }, rowChildren)]),
    ],
  });
}

/** HaloNotification - card-chrome notification surface with optional dismiss control. */
export class CultHaloNotification extends AbstractOverlayComponent {
  static render(props = {}) {
    return renderHaloNotice(props, 'notification');
  }
}

/** HaloToast - the same polished surface used by the toast host, exposed as its own element. */
export class CultHaloToast extends AbstractOverlayComponent {
  static render(props = {}) {
    return renderHaloNotice(props, 'toast');
  }
}

/**
 * HaloSearch - rounded search shell with the three Halo glow bands, a procedural native
 * blob avatar, loading/clear trailing action and frosted/solid fill modes.
 */
export class CultHaloSearch extends AbstractFieldComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 'cult:halo-search');
    const palette = CultFoundation.colors(props.colors);
    const width = Math.max(260, props.width === undefined ? 560 : ui.num(props.width, 560));
    const field = fieldTextModel(props);
    const value = field.value;
    const placeholder = ui.str(props.placeholder, 'Ask anything or search');
    const loading = props.isLoading === true;
    const loadingText = ui.str(props.loadingText, 'Searching:');
    const focused = field.focused;
    const disabled = field.disabled;
    const reducedMotion = reducedMotionFor(props.reducedMotion);
    const phase = phaseFor(props.phase);
    const blobTranslucent = props.blobTranslucent === true || loading;
    const emphasized = focused || loading;
    const [tintTop, tintBottom] = surfaceTint(palette, blobTranslucent);
    const border = focused ? withOpacity(palette.accent, 0.7) : palette.border;
    const hasValue = value.length > 0;
    const display = loading ? loadingText : hasValue ? value : placeholder;
    const color = loading ? palette.muted : hasValue ? palette.text : palette.muted;
    const focusAction = fieldFocusAction(props);
    const clearAction = fieldClearAction(props);
    const clickable = !disabled && focusAction !== undefined;

    const layers = [
      ui.shape({
        key: `${key}:glow`, shape: 'halo-glow', radius: 999, variant: 'button',
        phase, translucent: blobTranslucent, emphasized, reducedMotion, rim: 'default',
        ...haloEffectProps('button', 'default'),
        ...phaseAnimation(reducedMotion),
        interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }),
    ];
    if (blobTranslucent) {
      layers.push(ui.panel({
        key: `${key}:frost`, interactive: false, pointerEvents: 'none',
        style: ui.inset({
          left: 1, top: 1, right: 1, bottom: 1, borderRadius: 999,
          blur: true, blurAlpha: 0.9, blurBrightness: 1,
        }),
      }));
    }
    layers.push(
      ui.shape({
        key: `${key}:tint`, shape: 'rounded-gradient', radius: 999,
        startColor: tintTop, endColor: tintBottom, angle: 90,
        interactive: false, pointerEvents: 'none', style: ui.inset({ left: 1, top: 1, right: 1, bottom: 1 }),
      }),
      ui.shape({
        key: `${key}:border`, shape: 'rounded', radius: 999,
        fill: '#00000000', stroke: border, strokeWidth: 1,
        interactive: false, pointerEvents: 'none', style: ui.inset({ left: 1, top: 1, right: 1, bottom: 1 }),
      }),
    );
    if (clickable) {
      layers.push(ui.button({
        key: `${key}:hit`, onClick: focusAction,
        style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0, cursor: 'text', borderRadius: 999 }),
        interactive: true, disabled: false, stateValues: { disabled: false, selected: false },
        stateMotions: motionsFor(reducedMotion), children: [],
      }));
    }
    const avatar = ui.panel({
      key: `${key}:avatar`, interactive: false, pointerEvents: 'none',
      style: {
        position: 'relative', width: 32, height: 32, minWidth: 32, minHeight: 32,
        borderRadius: 16, flexShrink: 0,
      },
      children: [
        ui.shape({
          key: `${key}:avatar:bg`, shape: 'rounded', radius: 16, fill: palette.raised,
          interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
        }),
        ui.shape({
          key: `${key}:avatar:blob`, shape: 'halo-glow', radius: 16, variant: 'blob',
          phase: reducedMotion ? 0 : phase, translucent: true, emphasized: false, reducedMotion,
          ...haloEffectProps('blob'),
          ...phaseAnimation(reducedMotion),
          color: '#FFFFFFFF', fill: '#FFFFFFFF',
          interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
        }),
        ui.shape({
          key: `${key}:avatar:ring`, shape: 'rounded', radius: 16,
          fill: '#00000000', stroke: '#1AFFFFFF', strokeWidth: 1,
          interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
        }),
      ],
    });
    const contentChildren = [
      avatar,
      haloText(`${key}:value`, display, {
        size: 16, lineHeight: 24, weight: 400, color,
        wrap: false, maxLines: 1, textOffsetX: loading ? 0 : -field.scrollOffset,
        style: { flexGrow: 1, flexShrink: 1, minWidth: 0, whiteSpace: 'nowrap', textOverflow: 'clip' },
      }),
    ];
    if (loading) {
      contentChildren.push(ui.panel({
        key: `${key}:loading`, interactive: false, pointerEvents: 'none',
        style: {
          position: 'relative', width: 24, height: 24, minWidth: 24, minHeight: 24,
          borderRadius: 999, display: 'flex', flexDirection: 'row',
          alignItems: 'center', justifyContent: 'center', flexShrink: 0,
        },
        children: [
          ui.shape({
            key: `${key}:loading:bg`, shape: 'rounded', radius: 999,
            fill: withOpacity(palette.raised, 0.9), stroke: '#1AFFFFFF', strokeWidth: 1,
            interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
          }),
          ui.shape({
            key: `${key}:loading:spinner`, shape: 'halo-glow', radius: 7, variant: 'spinner',
            phase: reducedMotion ? 0 : phase, translucent: true, emphasized: false, reducedMotion,
            ...haloEffectProps('spinner'),
            ...phaseAnimation(reducedMotion),
            color: palette.muted, fill: palette.muted,
            interactive: false, pointerEvents: 'none', style: { width: 14, height: 14 },
          }),
        ],
      }));
    } else if (hasValue) {
      contentChildren.push(ui.button({
        key: `${key}:clear`,
        style: {
          position: 'relative', width: 24, height: 24, minWidth: 24, minHeight: 24,
          borderRadius: 999, display: 'flex', flexDirection: 'row',
          alignItems: 'center', justifyContent: 'center', flexShrink: 0, cursor: 'pointer',
        },
        interactive: true, disabled: false, stateValues: { disabled: false, selected: false },
        stateMotions: motionsFor(reducedMotion),
        ...(clearAction !== undefined ? { onClick: clearAction } : {}),
        children: [
          ui.shape({
            key: `${key}:clear:bg`, shape: 'rounded', radius: 999,
            fill: palette.raised, stroke: '#1AFFFFFF', strokeWidth: 1,
            interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
          }),
          ui.shape({
            key: `${key}:clear:hover`, shape: 'rounded', radius: 999,
            fill: '#00000000', stroke: '#00000000', stateSource: 'parent',
            fillReactive: { base: palette.accent, alphaBase: 0, alphaTerms: { hover: 0.25, press: 0.35 } },
            interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
          }),
          ui.shape({
            key: `${key}:clear:focus`, shape: 'rounded', radius: 999,
            fill: '#00000000', stroke: '#FFFFFFFF', strokeWidth: 2, stateSource: 'parent',
            strokeReactive: { base: '#FFFFFFFF', alphaBase: 0, alphaTerms: { focusVisible: 0.35 } },
            interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
          }),
          svgIcon(`${key}:clear-icon`, 'x', palette.muted, 14),
        ],
      }));
    }
    layers.push(ui.row({
      key: `${key}:content`, interactive: false, pointerEvents: 'none',
      style: {
        display: 'flex', flexDirection: 'row', alignItems: 'center', gap: 12,
        width: 'fill', minHeight: 52,
        paddingLeft: 18, paddingRight: 18, paddingTop: 0, paddingBottom: 0,
      },
    }, contentChildren));
    if (focused && !loading) {
      layers.push(...fieldDecoration(key, field, {
        x: 62, y: 14, lineHeight: 24,
        maxWidth: typeof width === 'number' ? Math.max(1, width - 62 - (hasValue ? 54 : 18)) : undefined,
        caretColor: palette.text, selectionColor: withOpacity(palette.accent, 0.35),
      }));
    }
    return ui.panel({
      key,
      style: {
        position: 'relative', width, height: 52, borderRadius: 999,
        display: 'flex', flexDirection: 'column', alignItems: 'stretch', justifyContent: 'center',
        ...(disabled ? { opacity: 0.5 } : {}),
      },
      interactive: false,
      ...(disabled ? { pointerEvents: 'none' } : {}),
      children: layers,
    });
  }
}

const FILE_KIND_STYLES = Object.freeze({
  pdf: ['PDF', '#FFEF4444'], doc: ['DOC', '#FF1D4ED8'], sheet: ['XLS', '#FF059669'],
  txt: ['TXT', '#FFF97316'], json: ['JSON', '#FFEAB308'], md: ['MD', '#FF1E293B'],
  ppt: ['PPT', '#FFEA580C'], image: ['IMG', '#FF8B5CF6'], generic: ['FILE', '#FF71717A'],
});

function fileKindFor(name, kindHint) {
  if (kindHint && Object.hasOwn(FILE_KIND_STYLES, kindHint)) return kindHint;
  const text = String(name ?? '');
  const dot = text.lastIndexOf('.');
  const ext = dot >= 0 ? text.slice(dot + 1).toLowerCase() : '';
  if (ext === 'pdf') return 'pdf';
  if (ext === 'doc' || ext === 'docx') return 'doc';
  if (ext === 'xls' || ext === 'xlsx' || ext === 'csv' || ext === 'ods') return 'sheet';
  if (ext === 'txt') return 'txt';
  if (ext === 'json') return 'json';
  if (ext === 'md' || ext === 'mdx') return 'md';
  if (ext === 'ppt' || ext === 'pptx') return 'ppt';
  if (['png', 'jpg', 'jpeg', 'gif', 'webp', 'avif', 'svg', 'bmp', 'ico'].includes(ext)) return 'image';
  return 'generic';
}

function fileBadge(key, file, size = 34) {
  const [label, color] = FILE_KIND_STYLES[fileKindFor(file?.name, file?.kind)];
  return ui.column({
    key, interactive: false, pointerEvents: 'none',
    style: {
      position: 'relative', width: size, height: size, minWidth: size, minHeight: size,
      display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center',
    },
  }, [
    ui.shape({
      key: `${key}:bg`, shape: 'rounded', radius: 6, fill: color,
      interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
    }),
    haloText(`${key}:text`, label, {
      size: 8, lineHeight: 10, weight: 700, color: '#FFFFFFFF', align: 'center',
      style: { textAlign: 'center' },
    }),
  ]);
}

/**
 * HaloDropzone - frosted upload surface with card chrome, idle and success states,
 * dragging emphasis, and file-type thumbnail tiles (native badge approximation).
 */
export class CultHaloDropzone extends AbstractFieldComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 'cult:halo-dropzone');
    const palette = CultFoundation.colors(props.colors);
    const width = Math.max(260, props.width === undefined ? 560 : ui.num(props.width, 560));
    const translucent = props.translucent !== false;
    const disabled = props.disabled === true;
    const dragging = props.dragging === true;
    const success = props.success === true;
    const reducedMotion = reducedMotionFor(props.reducedMotion);
    const phase = phaseFor(props.phase);
    const emphasized = !disabled && (dragging || success || props.hovered === true);
    const border = dragging ? withOpacity(palette.accent, 0.65) : palette.border;
    const [tintTop, tintBottom] = surfaceTint(palette, translucent);
    const emptyLabel = ui.str(props.emptyLabel, 'Drop files here or browse');
    const successLabel = ui.str(props.successLabel, 'Upload complete');
    const showSuccessThumbnails = props.showSuccessThumbnails !== false;
    const formatHint = props.formatHint === undefined ? 'PNG, JPG, PDF up to 10MB'
      : props.formatHint === null ? null : String(props.formatHint);
    const files = Array.isArray(props.files) ? props.files.filter(file => file && typeof file === 'object') : [];
    const contentWidth = Math.max(80, width - 52);
    const emerald = '#FF10B981';

    const bodyChildren = [];
    if (success) {
      bodyChildren.push(ui.row({
        key: `${key}:success-header`, interactive: false, pointerEvents: 'none',
        style: {
          display: 'flex', flexDirection: 'row', alignItems: 'center', justifyContent: 'center',
          gap: 8,
        },
      }, [
        ui.panel({
          key: `${key}:success-icon`, interactive: false, pointerEvents: 'none',
          style: {
            position: 'relative', width: 36, height: 36, minWidth: 36, minHeight: 36,
            borderRadius: 18, display: 'flex', flexDirection: 'row',
            alignItems: 'center', justifyContent: 'center',
          },
          children: [
            ui.shape({
              key: `${key}:success-icon:bg`, shape: 'rounded', radius: 18,
              fill: withOpacity(emerald, 0.15), stroke: withOpacity(emerald, 0.25), strokeWidth: 1,
              interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
            }),
            svgIcon(`${key}:success-icon:check`, 'check', emerald, 18),
          ],
        }),
        haloText(`${key}:success-label`, successLabel, {
          size: 14, lineHeight: 20, weight: 500, color: palette.text, align: 'center',
          style: { textAlign: 'center' },
        }),
      ]));
      if (showSuccessThumbnails && files.length > 0) {
        bodyChildren.push(ui.row({
          key: `${key}:files`, interactive: false, pointerEvents: 'none',
          style: {
            display: 'flex', flexDirection: 'row', flexWrap: 'wrap', alignItems: 'start',
            justifyContent: 'center', gap: 16, lineGap: 12, width: 'fill',
          },
        }, files.map((file, index) => {
          const name = String(file.name ?? `file-${index + 1}`);
          const tileKey = `${key}:file:${index}`;
          return ui.column({
            key: tileKey, interactive: false, pointerEvents: 'none',
            style: {
              width: 76, minWidth: 76, display: 'flex', flexDirection: 'column',
              alignItems: 'center', gap: 6,
            },
          }, [
            ui.panel({
              key: `${tileKey}:tile`, interactive: false, pointerEvents: 'none',
              style: {
                position: 'relative', width: 64, height: 64, minWidth: 64, minHeight: 64,
                borderRadius: 11, display: 'flex', flexDirection: 'column',
                alignItems: 'center', justifyContent: 'center',
              },
              children: [
                ui.shape({
                  key: `${tileKey}:tile:bg`, shape: 'rounded', radius: 11,
                  fill: withOpacity(palette.raised, 0.25), stroke: '#1FFFFFFF', strokeWidth: 1,
                  interactive: false, pointerEvents: 'none',
                  style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
                }),
                fileBadge(`${tileKey}:badge`, file, 34),
              ],
            }),
            haloText(`${tileKey}:name`, name, {
              size: 10, lineHeight: 14, weight: 400, color: palette.muted,
              align: 'center', wrap: true, maxLines: 2,
              style: { textAlign: 'center', width: 76, maxTextWidth: 76 },
            }),
          ]);
        })));
      }
    } else {
      const idleChildren = [
        ui.panel({
          key: `${key}:icon`, interactive: false, pointerEvents: 'none',
          style: {
            position: 'relative', width: 48, height: 48, minWidth: 48, minHeight: 48,
            borderRadius: 24, display: 'flex', flexDirection: 'row',
            alignItems: 'center', justifyContent: 'center',
          },
          children: [
            ui.shape({
              key: `${key}:icon:bg`, shape: 'rounded', radius: 24, fill: palette.raised,
              stroke: '#1AFFFFFF', strokeWidth: 1,
              interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
            }),
            svgIcon(`${key}:icon:glyph`, 'arrow-up-from-line', palette.muted, 20),
          ],
        }),
        haloText(`${key}:label`, emptyLabel, {
          size: 14, lineHeight: 23, weight: 400, color: palette.text,
          align: 'center', wrap: true, maxLines: 2,
          style: { textAlign: 'center', width: contentWidth, maxTextWidth: contentWidth },
        }),
      ];
      if (formatHint !== null) {
        idleChildren.push(haloText(`${key}:hint`, formatHint, {
          size: 12, lineHeight: 16, weight: 400, color: palette.muted, align: 'center',
          style: { textAlign: 'center', width: contentWidth, maxTextWidth: contentWidth },
        }));
      }
      bodyChildren.push(ui.column({
        key: `${key}:idle`, interactive: false, pointerEvents: 'none',
        style: {
          display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center',
          gap: 12, width: 'fill', minHeight: 136,
        },
      }, idleChildren));
    }
    const successMinHeight = showSuccessThumbnails && files.length > 0 ? undefined : 136;
    const body = ui.column({
      key: `${key}:body`, interactive: false, pointerEvents: 'none',
      style: {
        display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center',
        gap: 12, width: 'fill',
        ...(success ? (successMinHeight !== undefined ? { minHeight: successMinHeight } : {}) : {}),
      },
    }, bodyChildren);
    const clickable = !disabled && typeof props.onClick === 'string' && props.onClick.trim().length > 0;
    return ui.button({
      key,
      style: {
        position: 'relative', width, borderRadius: 16,
        display: 'flex', flexDirection: 'column', alignItems: 'stretch', justifyContent: 'center',
        cursor: disabled ? 'default' : 'pointer',
        ...(disabled ? { opacity: 0.6 } : {}),
        ...withShadowStyles(palette, props),
      },
      interactive: true, disabled,
      stateValues: { disabled, selected: false },
      stateMotions: motionsFor(reducedMotion),
      ...(clickable ? { onClick: props.onClick } : {}),
      children: [
        ...layeredGlow(`${key}:shell`, {
          variant: 'card', radius: 16, outerRadius: 16, innerRadius: 15,
          phase, translucent, emphasized, reducedMotion, palette, border,
          tint: [tintTop, tintBottom], fillClip: true, focusTerms: { focusVisible: 0.35 },
        }),
        ui.column({
          key: `${key}:surface`, interactive: false, pointerEvents: 'none',
          style: {
            display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center',
            gap: 12, width: 'fill',
            paddingLeft: 26, paddingRight: 26, paddingTop: 34, paddingBottom: 34,
          },
        }, [
          body,
        ]),
      ],
    });
  }
}

/**
 * HaloUploadRow - queued upload row with file tile, name/size, remove action and progress bar.
 */
export class CultHaloUploadRow extends AbstractSurfaceComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 'cult:halo-upload-row');
    const palette = CultFoundation.colors(props.colors);
    const width = Math.max(220, props.width === undefined ? 520 : ui.num(props.width, 520));
    const file = props.file && typeof props.file === 'object' ? props.file : { name: props.name };
    const name = String(file.name ?? 'file');
    const sizeLabel = file.sizeLabel !== undefined ? String(file.sizeLabel)
      : Number.isFinite(file.size) ? `${Math.max(1, Math.round(file.size / 1024))} KB` : '';
    const complete = props.complete === true;
    const progress = Math.max(0, Math.min(100, ui.num(props.progress, 0)));
    const pct = complete ? 100 : progress;
    const clickable = typeof props.onRemove === 'string' && props.onRemove.trim().length > 0;
    const contentWidth = width - 26;
    const trackWidth = Math.max(40, contentWidth - 12 - 32);
    const fillWidth = trackWidth * pct / 100;
    const emerald = '#FF10B981';
    return ui.panel({
      key,
      style: { position: 'relative', width, borderRadius: 12, ...withShadowStyles(palette, props) },
      interactive: false, pointerEvents: 'none',
      children: [
        ui.shape({
          key: `${key}:bg`, shape: 'rounded', radius: 12,
          fill: withOpacity(palette.surface, 0.6), stroke: palette.border, strokeWidth: 1,
          interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
        }),
        ui.column({
          key: `${key}:content`, interactive: false, pointerEvents: 'none',
          style: {
            display: 'flex', flexDirection: 'column', alignItems: 'stretch', gap: 12,
            width: 'fill', paddingLeft: 13, paddingRight: 13, paddingTop: 13, paddingBottom: 13,
          },
        }, [
          ui.row({
            key: `${key}:top`, interactive: false, pointerEvents: 'none',
            style: {
              display: 'flex', flexDirection: 'row', alignItems: 'start', gap: 12, width: 'fill',
            },
          }, [
            ui.panel({
              key: `${key}:tile`, interactive: false, pointerEvents: 'none',
              style: {
                position: 'relative', width: 44, height: 44, minWidth: 44, minHeight: 44,
                borderRadius: 10, display: 'flex', flexDirection: 'column',
                alignItems: 'center', justifyContent: 'center', flexShrink: 0,
              },
              children: [
                ui.shape({
                  key: `${key}:tile:bg`, shape: 'rounded', radius: 10, fill: palette.background,
                  stroke: '#1AFFFFFF', strokeWidth: 1,
                  interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
                }),
                fileBadge(`${key}:tile:badge`, file, 34),
              ],
            }),
            ui.column({
              key: `${key}:meta`, interactive: false, pointerEvents: 'none',
              style: {
                display: 'flex', flexDirection: 'column', alignItems: 'stretch', gap: 2,
                flexGrow: 1, flexShrink: 1, minWidth: 0,
              },
            }, [
              haloText(`${key}:name`, name, {
                size: 14, lineHeight: 18, weight: 500, color: palette.text, wrap: false, maxLines: 1,
                style: { whiteSpace: 'nowrap', textOverflow: 'clip' },
              }),
              ...(sizeLabel ? [haloText(`${key}:size`, sizeLabel, {
                size: 12, lineHeight: 16, weight: 400, color: palette.muted, wrap: false, maxLines: 1,
              })] : []),
            ]),
            ui.button({
              key: `${key}:remove`,
              style: {
                position: 'relative', width: 24, height: 24, minWidth: 24, minHeight: 24,
                borderRadius: 6, display: 'flex', flexDirection: 'row',
                alignItems: 'center', justifyContent: 'center', flexShrink: 0,
                cursor: clickable ? 'pointer' : 'default',
              },
              interactive: true, disabled: false,
              stateValues: { disabled: false, selected: false },
              stateMotions: motionsFor(reducedMotionFor(props.reducedMotion)),
              ...(clickable ? { onClick: props.onRemove } : {}),
              children: [
                ui.shape({
                  key: `${key}:remove:hover`, shape: 'rounded', radius: 6,
                  fill: '#00000000', stroke: '#00000000', stateSource: 'parent',
                  fillReactive: { base: palette.raised, alphaBase: 0, alphaTerms: { hover: 0.6, press: 0.8 } },
                  interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
                }),
                ui.shape({
                  key: `${key}:remove:focus`, shape: 'rounded', radius: 6,
                  fill: '#00000000', stroke: '#FFFFFFFF', strokeWidth: 2, stateSource: 'parent',
                  strokeReactive: { base: '#FFFFFFFF', alphaBase: 0, alphaTerms: { focusVisible: 0.35 } },
                  interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
                }),
                svgIcon(`${key}:remove-icon`, 'x', palette.muted, 16),
              ],
            }),
          ]),
          ui.row({
            key: `${key}:progress`, interactive: false, pointerEvents: 'none',
            style: {
              display: 'flex', flexDirection: 'row', alignItems: 'center', gap: 12, width: 'fill',
            },
          }, [
            ui.panel({
              key: `${key}:track`, interactive: false, pointerEvents: 'none',
              style: {
                position: 'relative', width: trackWidth, height: 6, minHeight: 6, borderRadius: 999,
              },
              children: [
                ui.shape({
                  key: `${key}:track:bg`, shape: 'rounded', radius: 999, fill: palette.raised,
                  interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
                }),
                ui.shape({
                  key: `${key}:track:fill`,
                  shape: complete ? 'rounded' : 'rounded-gradient',
                  radius: 999,
                  ...(complete ? { fill: emerald }
                    : { startColor: '#FFFF0080', endColor: '#FF0070F3', angle: 0 }),
                  interactive: false, pointerEvents: 'none',
                  style: ui.absolute(0, 0, fillWidth, 6),
                }),
              ],
            }),
            haloText(`${key}:percent`, `${Math.round(pct)}%`, {
              size: 12, lineHeight: 16, weight: 400, color: palette.muted, align: 'right',
              style: { textAlign: 'right', width: 32 },
            }),
          ]),
        ]),
      ],
    });
  }
}

const BG_ANIMATE_ROUNDINGS = Object.freeze({
  full: 999, xl: 12, '2xl': 16, '3xl': 24, sm: 4, xs: 2, base: 4,
});
const BG_ANIMATE_SIZES = Object.freeze({
  sm: Object.freeze({ fontSize: 12, lineHeight: 16, padX: 16, padY: 4, minHeight: 24 }),
  default: Object.freeze({ fontSize: 14, lineHeight: 20, padX: 24, padY: 8, minHeight: 36 }),
  lg: Object.freeze({ fontSize: 16, lineHeight: 24, padX: 32, padY: 12, minHeight: 48 }),
});
const BG_ANIMATE_GRADIENTS = Object.freeze({
  default: Object.freeze({ colors: ['#E2CBFF', '#393BB2', '#E2CBFF'], text: '#FFFFFFFF' }),
  ocean: Object.freeze({ colors: ['#A1C4FD', '#C2E9FB', '#A1C4FD'], text: '#FF000000' }),
  candy: Object.freeze({ colors: ['#FF9A9E', '#FAD0C4', '#FF9A9E'], text: '#FF000000' }),
  forest: Object.freeze({ colors: ['#85D797', '#1A806B', '#85D797'], text: '#FF000000' }),
  sunset: Object.freeze({ colors: ['#FE5D75', '#F5AF19', '#FE5D75'], text: '#FF000000' }),
  nebula: Object.freeze({ colors: ['#A77BFE', '#8860D0', '#A77BFE'], text: '#FFFFFFFF' }),
  sunrise: Object.freeze({ colors: ['#F6D365', '#FDA085', '#F6D365'], text: '#FF000000' }),
});
const BG_ANIMATE_ANIMATIONS = Object.freeze({
  spin: Object.freeze({ rotationSeconds: 4, pulseSeconds: 0 }),
  'spin-slow': Object.freeze({ rotationSeconds: 8, pulseSeconds: 0 }),
  'spin-fast': Object.freeze({ rotationSeconds: 2, pulseSeconds: 0 }),
  pulse: Object.freeze({ rotationSeconds: 0, pulseSeconds: 2 }),
});
const BG_ANIMATE_SHADOWS = Object.freeze({
  flat: null,
  soft: Object.freeze({ blur: 4, alpha: 0.26, inner: 0.16 }),
  base: Object.freeze({ blur: 6, alpha: 0.32, inner: 0.2 }),
  deep: Object.freeze({ blur: 8, alpha: 0.4, inner: 0.24 }),
  deeper: Object.freeze({ blur: 12, alpha: 0.5, inner: 0.28 }),
});
const BEAM_BUTTON_SIZES = Object.freeze({
  sm: Object.freeze({ fontSize: 12, lineHeight: 16, padX: 12, padY: 6, minHeight: 32, radius: 8 }),
  default: Object.freeze({ fontSize: 14, lineHeight: 20, padX: 16, padY: 8, minHeight: 36, radius: 10 }),
  lg: Object.freeze({ fontSize: 16, lineHeight: 24, padX: 24, padY: 12, minHeight: 48, radius: 12 }),
});
const BEAM_SIZES = Object.freeze({ sm: 1.5, md: 2.5, line: 1 });
const BEAM_COLOR_VARIANTS = Object.freeze({
  colorful: Object.freeze(['#FFFF3264', '#FF6446FF']),
  mono: Object.freeze(['#FFB4B4B4', '#FFA5A5A5']),
  ocean: Object.freeze(['#FF6450DC', '#FF8246FF']),
  sunset: Object.freeze(['#FFFF5032', '#FFFF5A46']),
  forest: Object.freeze(['#FF2EA05A', '#FF3CC38C']),
  candy: Object.freeze(['#FFF046AA', '#FFD246E6']),
  ice: Object.freeze(['#FF5AC8F0', '#FF41B4F5']),
  gold: Object.freeze(['#FFF0BE3C', '#FFFFD764']),
});
const TEXTURE_ROUNDINGS = Object.freeze({ sm: 6, default: 12, lg: 12, icon: 999 });
const TEXTURE_INNER_ROUNDINGS = Object.freeze({ sm: 5, default: 11, lg: 11, icon: 999 });
const TEXTURE_SIZES = Object.freeze({
  sm: Object.freeze({ fontSize: 12, lineHeight: 16, padX: 16, padY: 4, minHeight: 24 }),
  default: Object.freeze({ fontSize: 14, lineHeight: 20, padX: 16, padY: 8, minHeight: 36 }),
  lg: Object.freeze({ fontSize: 16, lineHeight: 24, padX: 16, padY: 8, minHeight: 40 }),
  icon: Object.freeze({ fontSize: 14, lineHeight: 20, padX: 0, padY: 0, minHeight: 36 }),
});
const TEXTURE_VARIANTS = Object.freeze({
  primary: Object.freeze({
    outerStart: '#FFE5E5E5', outerEnd: '#FFCCCCCC', innerStart: '#FFF5F5F5', innerEnd: '#FFE0E0E0',
    text: '#FF171717', hoverTint: '#FF000000', hoverAlpha: 0.06,
  }),
  accent: Object.freeze({
    outerStart: '#FFC7D2FE', outerEnd: '#FF6366F1', innerStart: '#FF818CF8', innerEnd: '#FF4E46E5',
    text: '#FFFFFFFF', hoverTint: '#FFFFFFFF', hoverAlpha: 0.12,
  }),
  destructive: Object.freeze({
    outerStart: '#FFFCA5A5', outerEnd: '#FFEF4444', innerStart: '#FFF87171', innerEnd: '#FFEF4444',
    text: '#FFFFFFFF', hoverTint: '#FFFFFFFF', hoverAlpha: 0.12,
  }),
  secondary: Object.freeze({
    outerStart: '#FF52525B', outerEnd: '#FF18181B', innerStart: '#FF27272A', innerEnd: '#FF18181B',
    text: '#FFF4F4F4', hoverTint: '#FFFFFFFF', hoverAlpha: 0.10,
  }),
  minimal: Object.freeze({
    outerStart: '#FF52525B', outerEnd: '#FF18181B', innerStart: '#FF27272A', innerEnd: '#FF1F1F22',
    text: '#FFF4F4F4', hoverTint: '#FFFFFFFF', hoverAlpha: 0.09,
  }),
  icon: Object.freeze({
    outerStart: '#FF52525B', outerEnd: '#FF18181B', innerStart: '#FF27272A', innerEnd: '#FF1F1F22',
    text: '#FFF4F4F4', hoverTint: '#FFFFFFFF', hoverAlpha: 0.09,
  }),
});
const COPY_SIZES = Object.freeze({
  sm: Object.freeze({ size: 28, radius: 8 }),
  default: Object.freeze({ size: 32, radius: 10 }),
  lg: Object.freeze({ size: 36, radius: 12 }),
});
const GRADIENT_HEADING_SIZES = Object.freeze({
  xxs: 18, xs: 24, sm: 30, default: 36, md: 36, lg: 48, xl: 60, xll: 64, xxl: 72, xxxl: 96,
});
const GRADIENT_HEADING_WEIGHTS = Object.freeze({
  thin: 100, base: 400, semi: 600, default: 700, bold: 700, black: 900,
});

function selectKey(value, table, fallback, label) {
  if (value === undefined) return fallback;
  if (typeof value !== 'string') throw new TypeError(`${label} must be a string.`);
  const key = value.trim();
  if (!Object.hasOwn(table, key)) throw new RangeError(`Unknown ${label}: ${value}`);
  return key;
}

function ext(value, label, fallback, min = 0) {
  if (value === undefined) return fallback;
  if (typeof value !== 'number' || !Number.isFinite(value) || value < min || !Number.isFinite(Math.fround(value))) {
    throw new TypeError(`${label} must be a finite number >= ${min}.`);
  }
  return value;
}

function actionFor(value, label) {
  if (value === undefined) return undefined;
  if (typeof value !== 'string') throw new TypeError(`${label} must be a string action.`);
  return value.trim().length > 0 ? value : undefined;
}

function normalizedColor(value, fallback, label) {
  return paintColor.normalize(value === undefined ? fallback : value, label);
}

function elevationShadow(shadow) {
  if (!shadow) return {};
  return {
    shadowColor: withOpacity('#000000', shadow.alpha),
    shadowBlur: shadow.blur,
    shadowInnerAlpha: shadow.inner,
  };
}

/**
 * BgAnimateButton - native rotating conic gradient button with Cult presets.
 * The conic layer uses the native gradient table; phase advances rotation and pulse.
 */
export class CultBgAnimateButton extends AbstractActionComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 'cult:bg-animate-button');
    const palette = CultFoundation.colors(props.colors);
    const label = ui.str(props.label, 'Button');
    const sizeKey = selectKey(props.size, BG_ANIMATE_SIZES, 'default', 'BgAnimateButton size');
    const roundedKey = selectKey(props.rounded, BG_ANIMATE_ROUNDINGS, 'full', 'BgAnimateButton rounded');
    const shadowKey = selectKey(props.shadow, BG_ANIMATE_SHADOWS, 'soft', 'BgAnimateButton shadow');
    const animationKey = props.animation === undefined || props.animation === null
      ? 'spin' : selectKey(props.animation, BG_ANIMATE_ANIMATIONS, 'spin', 'BgAnimateButton animation');
    const gradientKey = props.gradient === null
      ? null : selectKey(props.gradient, BG_ANIMATE_GRADIENTS, 'default', 'BgAnimateButton gradient');
    const size = BG_ANIMATE_SIZES[sizeKey];
    const radius = BG_ANIMATE_ROUNDINGS[roundedKey];
    const gradient = gradientKey ? BG_ANIMATE_GRADIENTS[gradientKey] : null;
    const animation = BG_ANIMATE_ANIMATIONS[animationKey];
    const reducedMotion = reducedMotionFor(props.reducedMotion);
    const phase = phaseFor(props.phase);
    const disabled = props.disabled === true;
    const onClick = actionFor(props.onClick, 'BgAnimateButton onClick');
    const clickable = !disabled && onClick !== undefined;
    const width = props.width === undefined ? undefined : Math.max(40, ui.num(props.width, 40));
    const children = [];
    if (gradient) {
      children.push(ui.shape({
        key: `${key}:bg`, shape: 'rounded-conic-gradient', radius,
        startColor: normalizedColor(gradient.colors[0], gradient.colors[0], 'BgAnimateButton color'),
        midColor: normalizedColor(gradient.colors[1], gradient.colors[1], 'BgAnimateButton color'),
        endColor: normalizedColor(gradient.colors[2], gradient.colors[2], 'BgAnimateButton color'),
        angle: 90,
        phase: reducedMotion ? 0 : phase,
        rotationSeconds: reducedMotion ? 0 : animation.rotationSeconds,
        pulseSeconds: reducedMotion ? 0 : animation.pulseSeconds,
        reducedMotion,
        ...phaseAnimation(reducedMotion, animation.rotationSeconds > 0 || animation.pulseSeconds > 0),
        interactive: false, pointerEvents: 'none',
        style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }));
    } else {
      children.push(ui.shape({
        key: `${key}:bg`, shape: 'rounded', radius, fill: palette.raised,
        stroke: palette.border, strokeWidth: 1,
        interactive: false, pointerEvents: 'none',
        style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }));
    }
    children.push(
      ui.shape({
        key: `${key}:hover`, shape: 'rounded', radius, fill: '#00000000', stroke: '#00000000',
        stateSource: 'parent',
        fillReactive: { base: '#FFFFFFFF', alphaBase: 0, alphaTerms: disabled ? {} : { hover: 0.14, press: 0.20 } },
        interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }),
      ui.shape({
        key: `${key}:focus`, shape: 'rounded', radius, fill: '#00000000',
        stroke: '#FFFFFFFF', strokeWidth: 2, stateSource: 'parent',
        strokeReactive: { base: '#FFFFFFFF', alphaBase: 0, alphaTerms: disabled ? {} : { focusVisible: 0.75 } },
        interactive: false, pointerEvents: 'none', style: ui.inset({ left: 2, top: 2, right: 2, bottom: 2 }),
      }),
      ui.row({
        key: `${key}:content`, interactive: false, pointerEvents: 'none',
        style: {
          display: 'flex', flexDirection: 'row', alignItems: 'center', justifyContent: 'center',
          gap: 8, width: 'fill',
          paddingLeft: size.padX, paddingRight: size.padX,
          paddingTop: size.padY, paddingBottom: size.padY,
        },
      }, [haloText(`${key}:label`, label, {
        size: size.fontSize, lineHeight: size.lineHeight, weight: 700,
        color: gradient ? normalizedColor(gradient.text, gradient.text, 'BgAnimateButton text') : palette.text,
        align: 'center', wrap: false, maxLines: 1, style: { textAlign: 'center' },
      })]),
    );
    return ui.button({
      key,
      style: {
        position: 'relative', display: 'flex', flexDirection: 'column', alignItems: 'stretch',
        justifyContent: 'center', width: width ?? 'fit', minHeight: size.minHeight, borderRadius: radius,
        cursor: disabled ? 'default' : 'pointer',
        ...(disabled ? { opacity: 0.5 } : {}),
        ...elevationShadow(BG_ANIMATE_SHADOWS[shadowKey]),
      },
      interactive: true, disabled,
      stateValues: { disabled, selected: false },
      stateMotions: motionsFor(reducedMotion),
      ...(clickable ? { onClick } : {}),
      children,
    });
  }
}

/** Shared native surface layers for beam-outlined controls. */
function beamLayers(key, palette, radius, options) {
  const {
    active, beamSize, startColor, endColor, phase, durationSeconds, reducedMotion, strokeWidth = 0,
    colorVariant, theme, staticColors, brightness, saturation, hueRange, strength, effectColors,
  } = options;
  const effectPalette = Array.isArray(effectColors) && effectColors.length >= 2
    ? effectColors.map(value => normalizedColor(value, value, 'Border beam effectColors'))
    : [startColor, endColor];
  const layers = [
    ui.shape({
      key: `${key}:fill`, shape: 'rounded-gradient', radius,
      startColor: withOpacity(palette.surface, 0.98), endColor: withOpacity(palette.background, 0.98), angle: 90,
      stroke: active ? '#00000000' : palette.border, strokeWidth: active ? 0 : Math.max(1, strokeWidth),
      interactive: false, pointerEvents: 'none',
      style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
    }),
  ];
  if (active) {
    layers.push(ui.shape({
      key: `${key}:beam`, shape: 'rounded-stroke-angular', radius,
      thickness: BEAM_SIZES[beamSize],
      startColor, endColor, offset: 0,
      effectPalette,
      ...(colorVariant !== undefined ? { colorVariant } : {}),
      ...(theme !== undefined ? { theme } : {}),
      ...(staticColors !== undefined ? { staticColors } : {}),
      ...(brightness !== undefined ? { brightness } : {}),
      ...(saturation !== undefined ? { saturation } : {}),
      ...(hueRange !== undefined ? { hueRange } : {}),
      ...(strength !== undefined ? { strength } : {}),
      phase: reducedMotion ? 0 : phase,
      rotationSeconds: reducedMotion ? 0 : durationSeconds,
      reducedMotion,
      ...phaseAnimation(reducedMotion),
      interactive: false, pointerEvents: 'none',
      style: ui.inset({
        left: 0, top: 0, right: 0, bottom: 0,
        ...(strength !== undefined && strength < 1 ? { opacity: Math.max(0, strength) } : {}),
      }),
    }));
  }
  return layers;
}

function beamOptions(props) {
  const colorVariant = props.colorVariant === undefined ? undefined
    : selectKey(props.colorVariant, BEAM_COLOR_VARIANTS, 'colorful', 'Border beam colorVariant');
  const theme = props.theme === undefined ? undefined
    : selectKey(props.theme, { auto: 1, dark: 1, light: 1 }, 'auto', 'Border beam theme');
  if (props.staticColors !== undefined && typeof props.staticColors !== 'boolean') {
    throw new TypeError('Border beam staticColors must be boolean.');
  }
  const optional = (value, label, min) => value === undefined ? undefined
    : ext(value, `Border beam ${label}`, 0, min);
  const brightness = optional(props.brightness, 'brightness', 0);
  const saturation = optional(props.saturation, 'saturation', 0);
  const hueRange = optional(props.hueRange, 'hueRange', 0);
  const strength = optional(props.strength, 'strength', 0);
  return {
    ...(colorVariant !== undefined ? { colorVariant } : {}),
    ...(theme !== undefined ? { theme } : {}),
    ...(props.staticColors !== undefined ? { staticColors: props.staticColors } : {}),
    ...(props.effectColors !== undefined ? { effectColors: props.effectColors } : {}),
    ...(brightness !== undefined ? { brightness } : {}),
    ...(saturation !== undefined ? { saturation } : {}),
    ...(hueRange !== undefined ? { hueRange } : {}),
    ...(strength !== undefined ? { strength } : {}),
  };
}

function beamPalette(props, startFallback, endFallback) {
  const variant = props.colorVariant === undefined ? undefined
    : BEAM_COLOR_VARIANTS[selectKey(props.colorVariant, BEAM_COLOR_VARIANTS, 'colorful', 'Border beam colorVariant')];
  const startColor = normalizedColor(props.startColor,
    variant ? variant[0] : startFallback, 'Border beam startColor');
  const endColor = normalizedColor(props.endColor,
    variant ? variant[1] : endFallback, 'Border beam endColor');
  return { startColor, endColor };
}

function beamDuration(props) {
  if (props.duration !== undefined && props.durationSeconds !== undefined) {
    throw new TypeError('Border beam accepts duration or durationSeconds, not both.');
  }
  const raw = props.durationSeconds !== undefined ? props.durationSeconds : props.duration;
  return ext(raw, 'Border beam duration', 4, 0.25);
}

/**
 * BorderBeamButton - native angular stroke beam around a solid button.
 */
export class CultBorderBeamButton extends AbstractActionComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 'cult:border-beam-button');
    const palette = CultFoundation.colors(props.colors);
    const label = ui.str(props.label, 'Button');
    const sizeKey = selectKey(props.size, BEAM_BUTTON_SIZES, 'default', 'BorderBeamButton size');
    const beamSize = selectKey(props.beamSize, BEAM_SIZES, 'sm', 'BorderBeamButton beamSize');
    const size = BEAM_BUTTON_SIZES[sizeKey];
    const radius = ext(props.borderRadius, 'BorderBeamButton borderRadius', size.radius, 0);
    const active = props.active !== false;
    const disabled = props.disabled === true;
    const reducedMotion = reducedMotionFor(props.reducedMotion);
    const phase = phaseFor(props.phase);
    const durationSeconds = beamDuration(props);
    const { startColor, endColor } = beamPalette(props, '#FFA78BFA', '#FF38BDF8');
    const onClick = actionFor(props.onClick, 'BorderBeamButton onClick');
    const clickable = !disabled && onClick !== undefined;
    const width = props.width === undefined ? undefined : Math.max(48, ui.num(props.width, 48));
    const options = beamOptions(props);
    const layers = beamLayers(key, palette, radius, {
      active, beamSize, startColor, endColor, phase, durationSeconds, reducedMotion, ...options,
    });
    layers.push(
      ui.shape({
        key: `${key}:hover`, shape: 'rounded', radius, fill: '#00000000', stroke: '#00000000',
        stateSource: 'parent',
        fillReactive: { base: '#FFFFFFFF', alphaBase: 0, alphaTerms: disabled ? {} : { hover: 0.08, press: 0.14 } },
        interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }),
      ui.shape({
        key: `${key}:focus`, shape: 'rounded', radius, fill: '#00000000',
        stroke: '#FFFFFFFF', strokeWidth: 2, stateSource: 'parent',
        strokeReactive: { base: '#FFFFFFFF', alphaBase: 0, alphaTerms: disabled ? {} : { focusVisible: 0.75 } },
        interactive: false, pointerEvents: 'none', style: ui.inset({ left: 2, top: 2, right: 2, bottom: 2 }),
      }),
      ui.row({
        key: `${key}:content`, interactive: false, pointerEvents: 'none',
        style: {
          display: 'flex', flexDirection: 'row', alignItems: 'center', justifyContent: 'center',
          gap: 8, width: 'fill',
          paddingLeft: size.padX, paddingRight: size.padX,
          paddingTop: size.padY, paddingBottom: size.padY,
        },
      }, [haloText(`${key}:label`, label, {
        size: size.fontSize, lineHeight: size.lineHeight, weight: 500,
        color: palette.text, align: 'center', wrap: false, maxLines: 1, style: { textAlign: 'center' },
      })]),
    );
    return ui.button({
      key,
      style: {
        position: 'relative', display: 'flex', flexDirection: 'column', alignItems: 'stretch',
        justifyContent: 'center', width: width ?? 'fit', minHeight: size.minHeight, borderRadius: radius,
        cursor: disabled ? 'default' : 'pointer',
        ...(disabled ? { opacity: 0.5 } : {}),
      },
      interactive: true, disabled,
      stateValues: { disabled, selected: false },
      stateMotions: motionsFor(reducedMotion),
      ...(clickable ? { onClick } : {}),
      children: layers,
    });
  }
}

/**
 * BorderBeamCard - compound card shell with the same native angular border beam.
 */
export class CultBorderBeamCard extends AbstractSurfaceComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 'cult:border-beam-card');
    const palette = CultFoundation.colors(props.colors);
    const beamSize = selectKey(props.beamSize, BEAM_SIZES, 'md', 'BorderBeamCard beamSize');
    const radius = ext(props.borderRadius, 'BorderBeamCard borderRadius', 16, 0);
    const active = props.active !== false;
    const reducedMotion = reducedMotionFor(props.reducedMotion);
    const phase = phaseFor(props.phase);
    const durationSeconds = beamDuration(props);
    const { startColor, endColor } = beamPalette(props, '#FFA78BFA', '#FF38BDF8');
    const width = props.width === undefined ? 'fill'
      : typeof props.width === 'string' ? props.width : Math.max(180, ui.num(props.width, 320));
    const numericWidth = typeof width === 'number' ? width : undefined;
    const title = props.title === undefined ? undefined : String(props.title);
    const description = props.description === undefined || props.description === null
      ? undefined : String(props.description);
    const textWidth = numericWidth === undefined ? undefined : Math.max(80, numericWidth - 44);
    const children = [
      ...beamLayers(key, palette, radius, {
        active, beamSize, startColor, endColor, phase, durationSeconds, reducedMotion,
        ...beamOptions(props),
      }),
    ];
    const body = [];
    if (title !== undefined) {
      body.push(haloText(`${key}:title`, title, {
        size: 16, lineHeight: 22, weight: 600, color: palette.text, wrap: true, maxLines: 2,
        ...(textWidth !== undefined ? { style: { width: textWidth, maxTextWidth: textWidth } } : {}),
      }));
    }
    if (description !== undefined) {
      body.push(haloText(`${key}:description`, description, {
        size: 13, lineHeight: 20, weight: 400, color: palette.muted, wrap: true, maxLines: 4,
        ...(textWidth !== undefined ? { style: { width: textWidth, maxTextWidth: textWidth } } : {}),
      }));
    }
    if (props.content !== undefined && props.content !== null) {
      if (typeof props.content === 'string') {
        body.push(haloText(`${key}:content`, props.content, {
          size: 14, lineHeight: 22, weight: 400, color: withOpacity(palette.text, 0.9), wrap: true, maxLines: 6,
          ...(textWidth !== undefined ? { style: { width: textWidth, maxTextWidth: textWidth } } : {}),
        }));
      } else if (Array.isArray(props.content)) {
        body.push(ui.column({
          key: `${key}:content`, interactive: false, pointerEvents: 'none',
          style: { display: 'flex', flexDirection: 'column', alignItems: 'stretch', gap: 8, width: 'fill' },
        }, props.content));
      } else {
        body.push(props.content);
      }
    }
    if (props.footer !== undefined && props.footer !== null) {
      const footer = Array.isArray(props.footer) ? props.footer : [props.footer];
      body.push(ui.row({
        key: `${key}:footer`, interactive: false, pointerEvents: 'none',
        style: { display: 'flex', flexDirection: 'row', alignItems: 'center', gap: 8, width: 'fill' },
      }, footer.map((item, index) => typeof item === 'string'
        ? haloText(`${key}:footer:${index}`, item, {
          size: 12, lineHeight: 18, weight: 400, color: palette.muted, wrap: false, maxLines: 1,
        }) : item)));
    }
    if (body.length > 0) {
      children.push(ui.column({
        key: `${key}:body`, interactive: false, pointerEvents: 'none',
        style: {
          display: 'flex', flexDirection: 'column', alignItems: 'stretch', gap: 8, width: 'fill',
          paddingLeft: 20, paddingRight: 20, paddingTop: 20, paddingBottom: 20,
        },
      }, body));
    }
    return ui.panel({
      key,
      style: { position: 'relative', width, borderRadius: radius },
      interactive: false, pointerEvents: 'none',
      children,
    });
  }
}

/**
 * TextureButton - beveled gradient double-frame button from Cult UI.
 */
export class CultTextureButton extends AbstractActionComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 'cult:texture-button');
    const palette = CultFoundation.colors(props.colors);
    const variantKey = selectKey(props.variant, TEXTURE_VARIANTS, 'primary', 'TextureButton variant');
    const sizeKey = selectKey(props.size, TEXTURE_SIZES, 'default', 'TextureButton size');
    const variant = TEXTURE_VARIANTS[variantKey];
    const size = TEXTURE_SIZES[sizeKey];
    const disabled = props.disabled === true;
    const onClick = actionFor(props.onClick, 'TextureButton onClick');
    const clickable = !disabled && onClick !== undefined;
    const reducedMotion = reducedMotionFor(props.reducedMotion);
    const label = ui.str(props.label, 'Button');
    const icon = variantKey === 'icon' || sizeKey === 'icon'
      ? ui.str(props.icon, 'check') : props.leadingIcon;
    const iconOnly = variantKey === 'icon' || sizeKey === 'icon';
    const outerRadius = iconOnly ? 999 : (TEXTURE_ROUNDINGS[sizeKey] ?? 12);
    const innerRadius = iconOnly ? 999 : (TEXTURE_INNER_ROUNDINGS[sizeKey] ?? 11);
    const width = props.width === undefined ? (iconOnly ? 36 : undefined)
      : Math.max(iconOnly ? 36 : 48, ui.num(props.width, iconOnly ? 36 : 48));
    const height = iconOnly ? 36 : size.minHeight;
    const contentChildren = [];
    if (icon) {
      contentChildren.push(svgIcon(`${key}:leading`, icon, variant.text, sizeKey === 'sm' ? 14 : 16));
    }
    if (!iconOnly || props.label !== undefined) {
      contentChildren.push(haloText(`${key}:label`, label, {
        size: size.fontSize, lineHeight: size.lineHeight, weight: 500,
        color: variant.text, align: 'center', wrap: false, maxLines: 1,
        style: { textAlign: 'center' },
      }));
    }
    return ui.button({
      key,
      style: {
        position: 'relative', display: 'flex', flexDirection: 'column', alignItems: 'stretch',
        justifyContent: 'center', width: width ?? 'fit', minHeight: height,
        ...(iconOnly ? { height } : {}), borderRadius: outerRadius,
        cursor: disabled ? 'default' : 'pointer',
        ...(disabled ? { opacity: 0.5 } : {}),
      },
      interactive: true, disabled,
      stateValues: { disabled, selected: false },
      stateMotions: motionsFor(reducedMotion),
      ...(clickable ? { onClick } : {}),
      children: [
        ui.shape({
          key: `${key}:outer`, shape: 'rounded-gradient', radius: outerRadius,
          startColor: normalizedColor(variant.outerStart, variant.outerStart, 'TextureButton outer'),
          endColor: normalizedColor(variant.outerEnd, variant.outerEnd, 'TextureButton outer'),
          angle: 90, stroke: '#14000000', strokeWidth: 1,
          interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
        }),
        ui.shape({
          key: `${key}:inner`, shape: 'rounded-gradient', radius: innerRadius,
          startColor: normalizedColor(variant.innerStart, variant.innerStart, 'TextureButton inner'),
          endColor: normalizedColor(variant.innerEnd, variant.innerEnd, 'TextureButton inner'),
          angle: 90, interactive: false, pointerEvents: 'none',
          style: ui.inset({ left: 1, top: 1, right: 1, bottom: 1 }),
        }),
        ui.shape({
          key: `${key}:hover`, shape: 'rounded', radius: innerRadius,
          fill: '#00000000', stroke: '#00000000', stateSource: 'parent',
          fillReactive: {
            base: normalizedColor(variant.hoverTint, variant.hoverTint, 'TextureButton hover'),
            alphaBase: 0, alphaTerms: disabled ? {} : { hover: variant.hoverAlpha, press: variant.hoverAlpha * 1.5 },
          },
          interactive: false, pointerEvents: 'none',
          style: ui.inset({ left: 1, top: 1, right: 1, bottom: 1 }),
        }),
        ui.shape({
          key: `${key}:focus`, shape: 'rounded', radius: innerRadius,
          fill: '#00000000', stroke: '#FFFFFFFF', strokeWidth: 2, stateSource: 'parent',
          strokeReactive: { base: '#FFFFFFFF', alphaBase: 0, alphaTerms: disabled ? {} : { focusVisible: 0.65 } },
          interactive: false, pointerEvents: 'none',
          style: ui.inset({ left: 2, top: 2, right: 2, bottom: 2 }),
        }),
        ui.row({
          key: `${key}:content`, interactive: false, pointerEvents: 'none',
          style: {
            display: 'flex', flexDirection: 'row', alignItems: 'center', justifyContent: 'center',
            gap: 8, width: 'fill',
            paddingLeft: iconOnly ? 0 : size.padX, paddingRight: iconOnly ? 0 : size.padX,
            paddingTop: iconOnly ? 0 : size.padY, paddingBottom: iconOnly ? 0 : size.padY,
          },
        }, contentChildren),
      ],
    });
  }
}

/**
 * CopyButton - compact copy/check icon button with retained icon morph state.
 */
export class CultCopyButton extends AbstractActionComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 'cult:copy-button');
    const palette = CultFoundation.colors(props.colors);
    const sizeKey = selectKey(props.size, COPY_SIZES, 'default', 'CopyButton size');
    const variant = selectKey(props.variant, { ghost: 1, outline: 1, secondary: 1 }, 'ghost', 'CopyButton variant');
    const layout = selectKey(props.layout, { inline: 1, overlay: 1 }, 'inline', 'CopyButton layout');
    const size = COPY_SIZES[sizeKey];
    const copied = props.copied === true;
    const disabled = props.disabled === true;
    const reducedMotion = reducedMotionFor(props.reducedMotion);
    const onClick = actionFor(props.onClick, 'CopyButton onClick');
    const clickable = !disabled && onClick !== undefined;
    const radius = layout === 'overlay' ? Math.min(8, size.radius) : size.radius;
    const fill = variant === 'ghost' ? '#00000000'
      : variant === 'outline' ? palette.surface : palette.raised;
    const stroke = variant === 'ghost' ? '#00000000' : palette.border;
    const tint = props.color === undefined ? palette.text
      : normalizedColor(props.color, palette.text, 'CopyButton color');
    const motion = { durationMs: reducedMotion ? 0 : 300, easing: 'ease-out-cubic' };
    const copiedState = copied ? 1 : 0;
    const iconSize = sizeKey === 'sm' ? 14 : 16;
    const iconBox = 16;
    const stateProps = {
      stateValues: { copied: copiedState },
      stateMotions: { copied: motion },
    };
    return ui.button({
      key,
      style: {
        position: 'relative', width: size.size, height: size.size, minWidth: size.size, minHeight: size.size,
        borderRadius: radius, display: 'flex', flexDirection: 'row', alignItems: 'center',
        justifyContent: 'center', cursor: disabled ? 'default' : 'pointer',
        ...(disabled ? { opacity: 0.5 } : {}),
      },
      scaleTo: reducedMotion ? 1 : 0.96,
      scaleSignal: 'press',
      interactive: true, disabled,
      role: 'button',
      ariaLabel: copied ? 'Copied to clipboard' : 'Copy to clipboard',
      ariaLive: 'polite',
      ariaAtomic: true,
      dataSlot: 'copy-button',
      dataState: copied ? 'copied' : 'idle',
      ...(props.value !== undefined ? { copyValue: String(props.value) } : {}),
      ...(props.tooltip !== undefined ? { tooltip: ui.str(props.tooltip, '') } : {}),
      ...(disabled ? { ariaDisabled: true } : {}),
      stateValues: { disabled, selected: false },
      stateMotions: motionsFor(reducedMotion),
      ...(clickable ? { onClick } : {}),
      children: [
        ui.shape({
          key: `${key}:bg`, shape: 'rounded', radius, fill, stroke,
          strokeWidth: variant === 'ghost' ? 0 : 1,
          interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
        }),
        ui.shape({
          key: `${key}:hover`, shape: 'rounded', radius, fill: '#00000000', stroke: '#00000000',
          stateSource: 'parent',
          fillReactive: { base: '#FFFFFFFF', alphaBase: 0, alphaTerms: disabled ? {} : { hover: 0.10, press: 0.16 } },
          interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
        }),
        ui.shape({
          key: `${key}:focus`, shape: 'rounded', radius, fill: '#00000000',
          stroke: '#FFFFFFFF', strokeWidth: 2, stateSource: 'parent',
          strokeReactive: { base: '#FFFFFFFF', alphaBase: 0, alphaTerms: disabled ? {} : { focusVisible: 0.45 } },
          interactive: false, pointerEvents: 'none', style: ui.inset({ left: 2, top: 2, right: 2, bottom: 2 }),
        }),
        ui.panel({
          key: `${key}:icon`, interactive: false, pointerEvents: 'none',
          style: {
            position: 'relative', width: iconBox, height: iconBox, minWidth: iconBox, minHeight: iconBox,
          },
          children: [
            ui.panel({
              key: `${key}:icon:copy`, interactive: false, pointerEvents: 'none',
              opacityReactive: { base: 1, terms: { copied: -1 } },
              scaleTo: 0.25, scaleSignal: 'copied',
              style: {
                position: 'absolute', left: 0, top: 0, width: iconBox, height: iconBox,
                scale: 1,
                display: 'flex', flexDirection: 'row', alignItems: 'center', justifyContent: 'center',
              },
              ...stateProps,
              children: [
                ui.shape({
                  key: `${key}:icon:copy:back`, shape: 'rounded', radius: 2,
                  fill: '#00000000', stroke: tint, strokeWidth: 1.5,
                  interactive: false, pointerEvents: 'none',
                  style: ui.absolute(2, 2, 8, 9),
                }),
                ui.shape({
                  key: `${key}:icon:copy:front`, shape: 'rounded', radius: 2,
                  fill: palette.surface, stroke: tint, strokeWidth: 1.5,
                  interactive: false, pointerEvents: 'none',
                  style: ui.absolute(5, 4, 9, 10),
                }),
              ],
            }),
            ui.panel({
              key: `${key}:icon:check`, interactive: false, pointerEvents: 'none',
              opacityReactive: { base: 0, terms: { copied: 1 } },
              scaleTo: 1, scaleSignal: 'copied',
              style: {
                position: 'absolute', left: 0, top: 0, width: iconBox, height: iconBox,
                scale: 0.25,
                display: 'flex', flexDirection: 'row', alignItems: 'center', justifyContent: 'center',
              },
              ...stateProps,
              children: [svgIcon(`${key}:icon:check:glyph`, 'check', tint, iconSize)],
            }),
          ],
        }),
        ui.text({
          key: `${key}:live`, text: copied ? 'Copied' : '',
          ariaLive: 'polite', ariaAtomic: true, ariaHidden: false,
          interactive: false, pointerEvents: 'none',
          style: {
            position: 'absolute', left: 0, top: 0, width: 1, height: 1, opacity: 0,
            overflow: 'hidden', fontFamily: FONT, fontSize: 1, lineHeight: 1, maxLines: 1,
          },
        }),
      ],
    });
  }
}

/**
 * GradientHeading - gradient-filled Inter heading with Cult variants.
 */
export class CultGradientHeading extends AbstractSurfaceComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 'cult:gradient-heading');
    const palette = CultFoundation.colors(props.colors);
    const variantKey = selectKey(props.variant, { default: 1, pink: 1, light: 1, secondary: 1 },
      'default', 'GradientHeading variant');
    const sizeKey = selectKey(props.size, GRADIENT_HEADING_SIZES, 'default', 'GradientHeading size');
    const weightKey = selectKey(props.weight, GRADIENT_HEADING_WEIGHTS, 'default', 'GradientHeading weight');
    const text = String(props.text ?? props.label ?? 'Gradient heading');
    const size = GRADIENT_HEADING_SIZES[sizeKey];
    const weight = GRADIENT_HEADING_WEIGHTS[weightKey];
    const lineHeight = Math.round(size * 1.12);
    const gradient = variantKey === 'pink'
      ? ['#FFFF6FAE', '#FFFFC4D8']
      : variantKey === 'light'
        ? ['#FFE5E5E5', '#FFFFFFFF']
        : variantKey === 'secondary'
          ? [palette.muted, withOpacity(palette.muted, 0.6)]
          : [palette.muted, palette.text];
    const start = normalizedColor(gradient[0], gradient[0], 'GradientHeading start');
    const end = normalizedColor(gradient[1], gradient[1], 'GradientHeading end');
    const align = selectKey(props.align, { left: 1, center: 1, right: 1 }, 'left', 'GradientHeading align');
    return ui.text({
      key,
      text,
      ...paint.text(paint.linear(start, end, 90)),
      interactive: false, pointerEvents: 'none',
      verticalAlign: 'center',
      style: {
        ...textStyle({
          fontFamily: 'Inter', size, lineHeight, weight, color: start, align, wrap: false, maxLines: 1,
        }),
        ...(props.width === undefined ? {} : { width: typeof props.width === 'number' ? Math.max(1, props.width) : props.width }),
      },
    });
  }
}

function cardNodes(key, value) {
  if (value === undefined || value === null) return [];
  if (Array.isArray(value)) return value.filter(item => item !== undefined && item !== null);
  return [value];
}

/** Native card body helper shared by the simple Cult cards. */
function cardTextBody(key, palette, props, width, options) {
  const { titleSize = 18, titleLine = 23, gap = 8 } = options;
  const textWidth = typeof width === 'number' ? Math.max(80, width - 40) : undefined;
  const children = [];
  if (props.title !== undefined && props.title !== null) {
    children.push(haloText(`${key}:title`, String(props.title), {
      size: titleSize, lineHeight: titleLine, weight: 600, color: palette.text, wrap: true, maxLines: 2,
      ...(textWidth !== undefined ? { style: { width: textWidth, maxTextWidth: textWidth } } : {}),
    }));
  }
  if (props.description !== undefined && props.description !== null) {
    children.push(haloText(`${key}:description`, String(props.description), {
      size: 14, lineHeight: 21, weight: 400, color: palette.muted, wrap: true, maxLines: 4,
      ...(textWidth !== undefined ? { style: { width: textWidth, maxTextWidth: textWidth } } : {}),
    }));
  }
  if (props.content !== undefined && props.content !== null) {
    if (typeof props.content === 'string') {
      children.push(haloText(`${key}:content`, props.content, {
        size: 14, lineHeight: 22, weight: 400, color: withOpacity(palette.text, 0.9), wrap: true, maxLines: 8,
        ...(textWidth !== undefined ? { style: { width: textWidth, maxTextWidth: textWidth } } : {}),
      }));
    } else {
      const content = cardNodes(`${key}:content`, props.content);
      if (content.length > 0) {
        children.push(ui.column({
          key: `${key}:content`, interactive: false, pointerEvents: 'none',
          style: { display: 'flex', flexDirection: 'column', alignItems: 'stretch', gap: 8, width: 'fill' },
        }, content));
      }
    }
  }
  if (props.footer !== undefined && props.footer !== null) {
    const footer = cardNodes(`${key}:footer`, props.footer);
    if (footer.length > 0) {
      children.push(ui.row({
        key: `${key}:footer`, interactive: false, pointerEvents: 'none',
        style: { display: 'flex', flexDirection: 'row', alignItems: 'center', gap: 8, width: 'fill' },
      }, footer.map((item, index) => typeof item === 'string'
        ? haloText(`${key}:footer:${index}`, item, {
          size: 12, lineHeight: 18, weight: 400, color: palette.muted, wrap: false, maxLines: 1,
        }) : item)));
    }
  }
  return { children, gap };
}

/**
 * MinimalCard - neutral rounded card with optional media/title/description/content/footer slots.
 */
export class CultMinimalCard extends AbstractSurfaceComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 'cult:minimal-card');
    const palette = CultFoundation.colors(props.colors);
    const width = props.width === undefined ? 320
      : typeof props.width === 'string' ? props.width : Math.max(180, ui.num(props.width, 320));
    const body = cardTextBody(key, palette, props, width, { titleSize: 18, titleLine: 23, gap: 10 });
    const children = [
      ui.shape({
        key: `${key}:bg`, shape: 'rounded', radius: 24, fill: palette.raised,
        stroke: '#0DFFFFFF', strokeWidth: 1,
        interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }),
      ui.column({
        key: `${key}:surface`, interactive: false, pointerEvents: 'none',
        style: {
          display: 'flex', flexDirection: 'column', alignItems: 'stretch',
          gap: 10, width: 'fill', paddingLeft: 16, paddingRight: 16, paddingTop: 16, paddingBottom: 16,
        },
      }, [
        ...(props.media ? [props.media] : []),
        ...(body.children.length > 0 ? [ui.column({
          key: `${key}:body`, interactive: false, pointerEvents: 'none',
          style: { display: 'flex', flexDirection: 'column', alignItems: 'stretch', gap: body.gap, width: 'fill' },
        }, body.children)] : []),
      ]),
    ];
    return ui.panel({
      key,
      style: {
        position: 'relative', width, borderRadius: 24,
        shadowColor: withOpacity('#000000', 0.24), shadowBlur: 12, shadowInnerAlpha: 0.08,
      },
      interactive: false, pointerEvents: 'none',
      children,
    });
  }
}

/**
 * TextureCard - concentric nested-border card with a subtle vertical gradient shell.
 */
export class CultTextureCard extends AbstractSurfaceComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 'cult:texture-card');
    const palette = CultFoundation.colors(props.colors);
    const width = props.width === undefined ? 340
      : typeof props.width === 'string' ? props.width : Math.max(180, ui.num(props.width, 340));
    const radius = props.radius === undefined ? 24 : Math.max(8, ui.num(props.radius, 24));
    const body = cardTextBody(key, palette, props, width, { titleSize: 18, titleLine: 23, gap: 8 });
    const borders = [
      { inset: 0, stroke: '#990C0A09' },
      { inset: 1, stroke: '#CC171717' },
      { inset: 2, stroke: '#FF0A0A0A' },
      { inset: 3, stroke: '#B3171717' },
    ];
    return ui.panel({
      key,
      style: { position: 'relative', width, borderRadius: radius },
      interactive: false, pointerEvents: 'none',
      children: [
        ui.shape({
          key: `${key}:bg`, shape: 'rounded-gradient', radius,
          startColor: '#FF262626', endColor: '#FF171717', angle: 90,
          interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
        }),
        ...borders.map((border, index) => ui.shape({
          key: `${key}:border:${index}`, shape: 'rounded',
          radius: Math.max(2, radius - border.inset),
          fill: '#00000000', stroke: border.stroke, strokeWidth: 1,
          interactive: false, pointerEvents: 'none',
          style: ui.inset({ left: border.inset, top: border.inset, right: border.inset, bottom: border.inset }),
        })),
        ui.column({
          key: `${key}:surface`, interactive: false, pointerEvents: 'none',
          style: {
            display: 'flex', flexDirection: 'column', alignItems: 'stretch', gap: 8, width: 'fill',
            paddingLeft: 20, paddingRight: 20, paddingTop: 20, paddingBottom: 20,
          },
        }, [
          ...(props.media ? [props.media] : []),
          ...(body.children.length > 0 ? [ui.column({
            key: `${key}:body`, interactive: false, pointerEvents: 'none',
            style: { display: 'flex', flexDirection: 'column', alignItems: 'stretch', gap: body.gap, width: 'fill' },
          }, body.children)] : []),
        ]),
      ],
    });
  }
}


const METAL_SIZES = Object.freeze({
  sm: Object.freeze({ icon: false, fontSize: 12, lineHeight: 16, padX: 12, padY: 6, minHeight: 32 }),
  default: Object.freeze({ icon: false, fontSize: 14, lineHeight: 20, padX: 16, padY: 8, minHeight: 36 }),
  lg: Object.freeze({ icon: false, fontSize: 16, lineHeight: 24, padX: 24, padY: 10, minHeight: 40 }),
  icon: Object.freeze({ icon: true, size: 36 }),
  'icon-sm': Object.freeze({ icon: true, size: 32 }),
  'icon-lg': Object.freeze({ icon: true, size: 40 }),
});
const METAL_VARIANTS = Object.freeze(['default', 'outline', 'secondary', 'ghost', 'destructive', 'link']);
const METAL_PRESETS = Object.freeze({ chromatic: 1, silver: 1, gold: 1 });

function boolProp(value, label, fallback = false) {
  if (value === undefined) return fallback;
  if (typeof value !== 'boolean') throw new TypeError(`${label} must be boolean.`);
  return value;
}

function metalVariantColors(palette, variant) {
  switch (variant) {
    case 'outline': return {
      fill: withOpacity(palette.surface, 0.55), hover: withOpacity(palette.muted, 0.14), text: palette.text,
    };
    case 'secondary': return {
      fill: palette.raised, hover: withOpacity(palette.muted, 0.18), text: palette.text,
    };
    case 'ghost': return {
      fill: '#00000000', hover: withOpacity(palette.muted, 0.14), text: palette.text,
    };
    case 'destructive': return {
      fill: withOpacity(palette.danger, 0.18), hover: withOpacity(palette.danger, 0.28), text: palette.danger,
    };
    case 'link': return { fill: '#00000000', hover: '#00000000', text: palette.text };
    default: return { fill: '#FFF2F2F2', hover: '#FFD9D9D9', text: '#FF171717' };
  }
}

const METAL_PALETTES = Object.freeze({
  chromatic: Object.freeze({
    dark: Object.freeze({ colors: Object.freeze(['#FF000000', '#FFAAE8FF', '#FFC5FE9E', '#FFF7888D', '#FF0D0D0D']),
      params: Object.freeze([1.6, 0.26, 0.6, 1.2]), opacity: 1 }),
    light: Object.freeze({ colors: Object.freeze(['#FFFFFFFF', '#FFFFFFFF', '#FFFFFFFF', '#FFFFB3B3', '#FFADADAD']),
      params: Object.freeze([2.5, 0.24, 0.16, 1.2]), opacity: 1 }),
  }),
  silver: Object.freeze({
    dark: Object.freeze({ colors: Object.freeze(['#FF000000', '#FFDEDEDE', '#FF747270', '#FFE5E5E5', '#FF0D0D0D']),
      params: Object.freeze([2.5, 0.26, 0.6, 1.2]), opacity: 0.88 }),
    light: Object.freeze({ colors: Object.freeze(['#FFF6F6F6', '#FFFFFFFF', '#FFFFFFFF', '#FFF7F7F7', '#FFC9C9C9']),
      params: Object.freeze([2.5, 0.2, 0.26, 1.2]), opacity: 1 }),
  }),
  gold: Object.freeze({
    dark: Object.freeze({ colors: Object.freeze(['#FF000000', '#FFFFFFFF', '#FFFFFFFF', '#FFF7D488', '#FF0D0D0D']),
      params: Object.freeze([2.5, 0.26, 0.6, 1.0]), opacity: 0.92 }),
    light: Object.freeze({ colors: Object.freeze(['#FFFFF8E1', '#FFFFFBE0', '#FFFFFFFF', '#FFFFF6D6', '#FFD2C7A7']),
      params: Object.freeze([2.5, 0.22, 0.24, 1.2]), opacity: 1 }),
  }),
});

function metalEffectProfile(preset, theme) {
  const group = METAL_PALETTES[preset] ?? METAL_PALETTES.chromatic;
  return group[theme === 'light' ? 'light' : 'dark'];
}

/**
 * MetalButton - native liquid-metal ring button. The metal-fx Plasma shader is
 * adapted from MIT metal-fx with a rounded ring mask; external reflection targets and the
 * wandering outer glow overlay have no native counterpart and are not faked.
 */
export class CultMetalButton extends AbstractActionComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 'cult:metal-button');
    const palette = CultFoundation.colors(props.colors);
    const variantKey = props.variant === undefined ? 'default' : ui.str(props.variant, 'default').trim();
    if (!METAL_VARIANTS.includes(variantKey)) {
      throw new RangeError(`Unknown MetalButton variant: ${props.variant}`);
    }
    const sizeKey = selectKey(props.size, METAL_SIZES, 'default', 'MetalButton size');
    const size = METAL_SIZES[sizeKey];
    const iconOnly = size.icon;
    const metalVariant = selectKey(props.metalVariant, { button: 1, circle: 1 },
      iconOnly ? 'circle' : 'button', 'MetalButton metalVariant');
    const preset = selectKey(props.preset, METAL_PRESETS, 'chromatic', 'MetalButton preset');
    const themeKey = selectKey(props.theme, { auto: 1, dark: 1, light: 1 }, 'auto', 'MetalButton theme');
    const theme = themeKey === 'light' ? 'light' : 'dark';
    const strength = props.strength === undefined ? 0.9
      : Math.min(1, ext(props.strength, 'MetalButton strength', 0.9, 0));
    const paused = boolProp(props.paused, 'MetalButton paused');
    const disableGlow = boolProp(props.disableGlow, 'MetalButton disableGlow');
    const reducedMotion = reducedMotionFor(props.reducedMotion);
    const disabled = props.disabled === true;
    const phase = phaseFor(props.phase);
    const ringCssPx = props.ringCssPx === undefined ? undefined
      : ext(props.ringCssPx, 'MetalButton ringCssPx', 1, 0.5);
    const shaderScale = props.shaderScale === undefined ? undefined
      : ext(props.shaderScale, 'MetalButton shaderScale', 1, 0.1);
    const scale = props.scale === undefined ? undefined : ext(props.scale, 'MetalButton scale', 1, 0.1);
    const radiusOverride = props.borderRadius === undefined ? undefined
      : ext(props.borderRadius, 'MetalButton borderRadius', 999, 0);
    const radius = radiusOverride ?? 999;
    const label = ui.str(props.label, 'Button');
    const onClick = actionFor(props.onClick, 'MetalButton onClick');
    const clickable = !disabled && onClick !== undefined;
    const colors = metalVariantColors(palette, variantKey);
    const effectProfile = metalEffectProfile(preset, theme);
    const effectiveStrength = Math.max(0, Math.min(1, strength)) * effectProfile.opacity;
    const width = props.width === undefined ? (iconOnly ? size.size : undefined)
      : Math.max(iconOnly ? size.size : 40, ui.num(props.width, iconOnly ? size.size : 40));
    const icon = iconOnly ? (props.icon ?? props.leadingIcon ?? 'palette') : props.leadingIcon;
    const trailingIcon = iconOnly ? undefined : props.trailingIcon;
    const iconSize = sizeKey === 'sm' || sizeKey === 'icon-sm' ? 14 : 16;
    const phaseActive = !paused && !reducedMotion;
    const content = [];
    if (icon) content.push(svgIcon(`${key}:leading`, icon, colors.text, iconSize));
    if (!iconOnly || props.label !== undefined) {
      content.push(haloText(`${key}:label`, label, {
        size: iconOnly ? 14 : size.fontSize, lineHeight: iconOnly ? 20 : size.lineHeight,
        weight: 500, color: colors.text, align: 'center', wrap: false, maxLines: 1,
        style: { textAlign: 'center' },
      }));
    }
    if (trailingIcon) content.push(svgIcon(`${key}:trailing`, trailingIcon, colors.text, iconSize));
    const motions = {
      ...motionsFor(reducedMotion),
      press: { durationMs: reducedMotion ? 0 : 150, easing: 'ease-out-cubic' },
    };
    const children = [
      ui.shape({
        key: `${key}:fill`, shape: 'rounded', radius, fill: colors.fill,
        interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }),
      ui.shape({
        key: `${key}:hover`, shape: 'rounded', radius, fill: colors.hover,
        stateSource: 'parent',
        opacityReactive: { base: 0, terms: disabled ? {} : { hover: 1 } },
        interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }),
      ui.shape({
        key: `${key}:ring`, shape: 'metal-fx', radius,
        metalVariant, preset, theme, strength: effectiveStrength, paused,
        effectPalette: effectProfile.colors, effectParams: effectProfile.params,
        ...(ringCssPx !== undefined ? { ringCssPx } : {}),
        ...(shaderScale !== undefined ? { shaderScale } : {}),
        ...(scale !== undefined ? { metalScale: scale } : {}),
        disableGlow, reducedMotion,
        phase: phaseActive ? phase : 0,
        ...phaseAnimation(reducedMotion, phaseActive),
        fill: '#FFFFFFFF',
        interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }),
      ui.shape({
        key: `${key}:edge`, shape: 'rounded', radius, fill: '#00000000',
        stroke: multiplyAlpha(palette.border, 0.7), strokeWidth: 1,
        interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }),
      ui.shape({
        key: `${key}:focus`, shape: 'rounded', radius, fill: '#00000000',
        stroke: '#FFFFFFFF', strokeWidth: 2, stateSource: 'parent',
        strokeReactive: { base: '#FFFFFFFF', alphaBase: 0, alphaTerms: disabled ? {} : { focusVisible: 0.65 } },
        interactive: false, pointerEvents: 'none', style: ui.inset({ left: 2, top: 2, right: 2, bottom: 2 }),
      }),
      ui.row({
        key: `${key}:content`, interactive: false, pointerEvents: 'none',
        style: {
          display: 'flex', flexDirection: 'row', alignItems: 'center', justifyContent: 'center',
          gap: 8, width: iconOnly ? size.size : 'fill',
          paddingLeft: iconOnly ? 0 : size.padX, paddingRight: iconOnly ? 0 : size.padX,
          paddingTop: iconOnly ? 0 : size.padY, paddingBottom: iconOnly ? 0 : size.padY,
        },
      }, content),
    ];
    return ui.button({
      key,
      style: {
        position: 'relative', display: 'flex', flexDirection: 'row', alignItems: 'center',
        justifyContent: 'center', width: width ?? 'fit', minHeight: iconOnly ? size.size : size.minHeight,
        ...(iconOnly ? { height: size.size } : {}),
        borderRadius: radius, cursor: disabled ? 'default' : 'pointer',
        ...(disabled ? { opacity: 0.5 } : {}),
      },
      scaleTo: reducedMotion ? 1 : 0.97,
      scaleSignal: 'press',
      interactive: true, disabled,
      role: 'button',
      ariaLabel: label,
      ...(disabled ? { ariaDisabled: true } : {}),
      dataSlot: 'metal-button',
      dataState: paused ? 'paused' : disabled ? 'disabled' : 'idle',
      ...(clickable ? { onClick } : {}),
      stateValues: { disabled, selected: false },
      stateMotions: motions,
      children,
    });
  }
}

/** MetalIconButton - compact circular metal ring icon control. */
export class CultMetalIconButton extends CultMetalButton {
  static render(props = {}) {
    return super.render({
      ...props,
      key: ui.str(props.key, 'cult:metal-icon-button'),
      size: props.size === undefined ? 'icon-sm' : props.size,
      metalVariant: props.metalVariant === undefined ? 'circle' : props.metalVariant,
    });
  }
}


function cutoutStaggerMotion(id, delayMs, reducedMotion) {
  if (reducedMotion) return {};
  return {
    runtimeOpacity: 0,
    paintTranslateY: 12,
    animation: animate.plan({
      id,
      mount: [
        animate.tween('runtimeOpacity', 0, 1, {
          durationMs: 200, delayMs, easing: [0.23, 1, 0.32, 1],
        }),
        animate.spring('paintTranslateY', 12, 0, { durationMs: 480, bounce: 0.14, delayMs }),
      ],
    }),
  };
}

function cutoutPlate(key, fill, stroke, corners, style) {
  return ui.box({
    key, corners, fill, stroke, strokeWidth: stroke ? 1 : 0,
    interactive: false, pointerEvents: 'none', style,
  });
}

function cutoutCornerBox(key, fill, radius, corner, style) {
  const square = ui.corner.square();
  const concave = ui.corner.concave(radius);
  const corners = corner === 'tr'
    ? ui.corner.mixed(square, concave, square, square)
    : corner === 'bl'
      ? ui.corner.mixed(square, square, square, concave)
      : ui.corner.mixed(concave, square, square, square);
  return ui.box({
    key, corners, fill, interactive: false, pointerEvents: 'none', style,
  });
}

function cutoutLabelNode(key, value, palette) {
  if (value !== undefined && value !== null && typeof value === 'object') return value;
  const label = String(value ?? 'Featured');
  return haloText(key, label.toUpperCase(), {
    size: 11, lineHeight: 16, weight: 600, color: palette.muted, align: 'left', wrap: false, maxLines: 1,
  });
}

function cutoutPinNode(key, value, palette) {
  if (value !== undefined && value !== null && typeof value === 'object') return value;
  const label = String(value ?? 'New');
  return haloText(key, label, {
    size: 14, lineHeight: 20, weight: 600, color: palette.background, align: 'left', wrap: false, maxLines: 1,
  });
}

function cutoutMountainArt(key, palette, radius) {
  const fill = (keyPart, color) => ui.inset({ left: 0, top: 0, right: 0, bottom: 0, ...keyPart });
  return ui.stack({
    key: `${key}:media:art`, interactive: false, pointerEvents: 'none',
    style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
  }, [
    ui.box({
      key: `${key}:media:sky`, shape: 'box',
      corners: ui.corner.mixed(
        ui.corner.rounded(radius), ui.corner.rounded(radius),
        ui.corner.square(), ui.corner.square()),
      fill: '#FF1D3B4F', startColor: '#FF2F6072', endColor: '#FF14283C', angle: 90,
      interactive: false, pointerEvents: 'none',
      style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
    }),
    ui.shape({
      key: `${key}:media:sun:halo`, shape: 'circle', radius: 54, fill: '#24FFE2A8',
      interactive: false, pointerEvents: 'none',
      style: { position: 'absolute', right: 38, top: 30, width: 104, height: 104 },
    }),
    ui.shape({
      key: `${key}:media:sun`, shape: 'circle', radius: 26, fill: '#D9FFE7B0',
      interactive: false, pointerEvents: 'none',
      style: { position: 'absolute', right: 70, top: 56, width: 52, height: 52 },
    }),
    ui.path({
      key: `${key}:media:ridge:far`, curve: 'linear', area: true, normalized: true,
      points: [0, 0.66, 0.08, 0.53, 0.17, 0.60, 0.28, 0.44, 0.37, 0.55, 0.45, 0.40,
        0.54, 0.53, 0.64, 0.35, 0.72, 0.49, 0.82, 0.41, 0.90, 0.52, 1, 0.46],
      fill: '#FF3E6575', interactive: false, pointerEvents: 'none',
      style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
    }),
    ui.path({
      key: `${key}:media:ridge:mid`, curve: 'linear', area: true, normalized: true,
      points: [0, 0.79, 0.11, 0.65, 0.22, 0.72, 0.34, 0.54, 0.43, 0.64, 0.52, 0.50,
        0.62, 0.66, 0.72, 0.55, 0.82, 0.68, 0.92, 0.60, 1, 0.69],
      fill: '#FF24495A', interactive: false, pointerEvents: 'none',
      style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
    }),
    ui.path({
      key: `${key}:media:ridge:near`, curve: 'linear', area: true, normalized: true,
      points: [0, 0.91, 0.14, 0.78, 0.26, 0.86, 0.39, 0.70, 0.50, 0.80, 0.61, 0.68,
        0.72, 0.79, 0.84, 0.72, 0.94, 0.80, 1, 0.75],
      fill: '#FF122C39', interactive: false, pointerEvents: 'none',
      style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
    }),
  ]);
}

/**
 * CutoutCard - media card with label and pin cutouts, a pointer-reactive image,
 * staggered content entrance and a hover-revealed action. Corner fillets are
 * separate native concave boxes matching the source CutoutCorner placement;
 * rounded media corners come from the card layer clip and media overflow.
 */
export class CultCutoutCard extends AbstractSurfaceComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 'cult:cutout-card');
    const palette = CultFoundation.colors(props.colors);
    const radius = props.radius === undefined ? 28 : ext(props.radius, 'CutoutCard radius', 28, 0);
    const mediaHeight = props.mediaHeight === undefined ? 288 : Math.max(1, ui.num(props.mediaHeight, 288));
    const width = props.width === undefined ? 448
      : typeof props.width === 'string' ? props.width : Math.max(160, ui.num(props.width, 448));
    const reducedMotion = reducedMotionFor(props.reducedMotion);
    const hovered = props.hovered === true;
    const interactive = props.interactive !== false;
    const revealOnHover = props.revealOnHover !== false;
    const disabled = props.disabled === true;
    const hoverDuration = reducedMotion ? 0 : 240;
    const hoverEase = 'ease-out-cubic';

    let actionDescriptor;
    if (props.action !== undefined && props.action !== null) {
      actionDescriptor = typeof props.action === 'string'
        ? { label: props.action, onClick: props.onClick }
        : { node: props.action };
    } else if (props.actionLabel !== undefined || props.onClick !== undefined) {
      actionDescriptor = { label: props.actionLabel ?? 'Read More', onClick: props.onClick };
    }
    const hasAction = actionDescriptor !== undefined;

    const mediaContent = [];
    if (props.media !== undefined && props.media !== null) {
      const media = Array.isArray(props.media) ? props.media : [props.media];
      mediaContent.push(...media);
    } else {
      mediaContent.push(cutoutMountainArt(key, palette, radius));
    }
    const mediaChildren = [
      ui.stack({
        key: `${key}:media:content`, interactive: false, pointerEvents: 'none',
        stateSource: 'parent',
        scale: hovered && interactive ? 1.05 : 1,
        scaleTo: 1.05, scaleSignal: 'hover',
        style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }, mediaContent),
    ];
    if (props.overlay !== false) {
      mediaChildren.push(ui.box({
        key: `${key}:overlay`, shape: 'box',
        fill: '#00000000', startColor: '#00000000',
        endColor: withOpacity(palette.background, 0.5), angle: 90,
        interactive: false, pointerEvents: 'none',
        style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }));
    }
    if (props.insetLabel !== undefined && props.insetLabel !== null) {
      mediaChildren.push(ui.row({
        key: `${key}:inset`,
        interactive: false, pointerEvents: 'none',
        style: {
          position: 'absolute', left: 0, bottom: 0,
          display: 'flex', flexDirection: 'row', alignItems: 'stretch',
        },
        children: [
          cutoutCornerBox(`${key}:inset:corner:tl`, palette.surface, 32, 'tr', {
            position: 'absolute', left: -1, top: -31, width: 32, height: 32,
          }),
          cutoutCornerBox(`${key}:inset:corner:br`, palette.surface, 32, 'tr', {
            position: 'absolute', right: -31, bottom: -1, width: 32, height: 32,
          }),
          cutoutPlate(`${key}:inset:bg`, palette.surface, undefined,
            ui.corner.mixed(
              ui.corner.square(), ui.corner.rounded(20),
              ui.corner.square(), ui.corner.square()),
            { position: 'absolute', left: 0, top: 0, right: 0, bottom: 0 }),
          ui.row({
            key: `${key}:inset:body`, interactive: false, pointerEvents: 'none',
            style: {
              display: 'flex', flexDirection: 'row', alignItems: 'center',
              justifyContent: 'center', gap: 0,
              paddingLeft: 20, paddingRight: 20, paddingTop: 12, paddingBottom: 12,
            },
          }, [cutoutLabelNode(`${key}:inset:label`, props.insetLabel, palette)]),
        ],
      }));
    }
    if (props.pin !== undefined && props.pin !== null) {
      const pinFill = palette.text;
      mediaChildren.push(ui.row({
        key: `${key}:pin`,
        interactive: false, pointerEvents: 'none',
        style: {
          position: 'absolute', right: 0, top: 0,
          display: 'flex', flexDirection: 'row', alignItems: 'stretch',
        },
        children: [
          cutoutCornerBox(`${key}:pin:corner:l`, pinFill, 24, 'bl', {
            position: 'absolute', left: -23, top: 0, width: 24, height: 24,
          }),
          cutoutCornerBox(`${key}:pin:corner:r`, pinFill, 24, 'bl', {
            position: 'absolute', right: 0, bottom: -23, width: 24, height: 24,
          }),
          cutoutPlate(`${key}:pin:bg`, pinFill, withOpacity(palette.border, 0.5),
            ui.corner.mixed(
              ui.corner.square(), ui.corner.square(),
              ui.corner.square(), ui.corner.rounded(16)),
            { position: 'absolute', left: 0, top: 0, right: 0, bottom: 0 }),
          ui.row({
            key: `${key}:pin:body`, interactive: false, pointerEvents: 'none',
            style: {
              display: 'flex', flexDirection: 'row', alignItems: 'center',
              justifyContent: 'center', gap: 0,
              paddingLeft: 16, paddingRight: 16, paddingTop: 8, paddingBottom: 8,
            },
          }, [cutoutPinNode(`${key}:pin:label`, props.pin, palette)]),
        ],
      }));
    }
    const media = ui.stack({
      key: `${key}:media`, interactive: false, pointerEvents: 'none',
      style: { position: 'relative', width: 'fill', height: mediaHeight, overflow: 'hidden' },
    }, mediaChildren);

    const contentChildren = [];
    let itemIndex = 0;
    const nextDelay = () => 60 + itemIndex++ * 55;
    if (props.title !== undefined && props.title !== null) {
      contentChildren.push(haloText(`${key}:title`, String(props.title), {
        size: 20, lineHeight: 28, weight: 600, color: palette.text, wrap: true, maxLines: 2,
        style: { width: 'fill', marginBottom: 8 },
        motion: cutoutStaggerMotion(`${key}:title`, nextDelay(), reducedMotion),
      }));
    }
    if (props.description !== undefined && props.description !== null) {
      contentChildren.push(haloText(`${key}:description`, String(props.description), {
        size: 14, lineHeight: 23, weight: 400, color: palette.muted, wrap: true, maxLines: 5,
        style: { width: 'fill', marginBottom: 16 },
        motion: cutoutStaggerMotion(`${key}:description`, nextDelay(), reducedMotion),
      }));
    }
    if (props.children !== undefined && props.children !== null) {
      const extra = Array.isArray(props.children) ? props.children : [props.children];
      contentChildren.push(...extra);
    }
    const hasFooter = (props.footer !== undefined && props.footer !== null) || props.footerMeta !== undefined;
    if (hasFooter) {
      const footerChildren = [];
      if (props.footer !== undefined && props.footer !== null) {
        const footerItems = Array.isArray(props.footer) ? props.footer : [props.footer];
        footerChildren.push(...footerItems.map((item, index) => typeof item === 'string'
          ? haloText(`${key}:footer:${index}`, item, {
            size: 14, lineHeight: 20, weight: 500, color: palette.text, wrap: false, maxLines: 1,
          }) : item));
      }
      if (props.footerMeta !== undefined && props.footerMeta !== null) {
        footerChildren.push(haloText(`${key}:footer:meta`, String(props.footerMeta), {
          size: 12, lineHeight: 18, weight: 400, color: palette.muted, align: 'right', wrap: false, maxLines: 1,
          style: { textAlign: 'right' },
        }));
      }
      const footerMotion = cutoutStaggerMotion(`${key}:footer-wrap`, nextDelay(), reducedMotion);
      const footerWrap = ui.column({
        key: `${key}:footer-wrap`, interactive: false, pointerEvents: 'none',
        ...footerMotion,
        style: { display: 'flex', flexDirection: 'column', width: 'fill' },
      }, [
        ui.shape({
          key: `${key}:footer-rule`, shape: 'rect', fill: palette.border,
          interactive: false, pointerEvents: 'none', style: { width: 'fill', height: 1 },
        }),
        ui.row({
          key: `${key}:footer`, interactive: false, pointerEvents: 'none',
          style: {
            display: 'flex', flexDirection: 'row', flexWrap: 'wrap', alignItems: 'center',
            justifyContent: 'between', width: 'fill', gap: 8, lineGap: 4, paddingTop: 16,
            ...(hasAction ? { paddingRight: 132 } : {}),
          },
        }, footerChildren),
      ]);
      contentChildren.push(footerWrap);
    }
    const content = ui.column({
      key: `${key}:content`, interactive: false, pointerEvents: 'none',
      style: {
        position: 'relative', display: 'flex', flexDirection: 'column', alignItems: 'stretch',
        width: 'fill', paddingLeft: 24, paddingRight: 24, paddingTop: 24,
        paddingBottom: hasAction && !hasFooter ? 68 : 24,
      },
    }, contentChildren);

    const children = [
      ui.shape({
        key: `${key}:bg`, shape: 'rounded', radius, fill: palette.surface,
        stroke: palette.border, strokeWidth: 1,
        interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }),
      media,
      content,
    ];
    if (actionDescriptor) {
      const actionEnabled = !disabled;
      const clickable = actionEnabled && typeof actionDescriptor.onClick === 'string'
        && actionDescriptor.onClick.trim().length > 0;
      const actionButton = actionDescriptor.node ?? ui.button({
        key: `${key}:action:button`,
        style: {
          position: 'relative', display: 'flex', flexDirection: 'column', alignItems: 'stretch',
          justifyContent: 'center', width: 'fit', minHeight: 36, borderRadius: 999,
          cursor: clickable ? 'pointer' : 'default',
          shadowColor: withOpacity('#FF000000', 0.35), shadowBlur: 8, shadowInnerAlpha: 0.16,
          ...(actionEnabled ? {} : { opacity: 0.5 }),
        },
        scaleTo: reducedMotion ? 1 : 0.97, scaleSignal: 'press',
        interactive: actionEnabled, disabled: !actionEnabled,
        stateValues: { disabled: !actionEnabled, selected: false },
        stateMotions: {
          ...motionsFor(reducedMotion),
          press: { durationMs: reducedMotion ? 0 : 150, easing: 'ease-out-cubic' },
        },
        ...(clickable ? { onClick: actionDescriptor.onClick } : {}),
        children: [
          ui.shape({
            key: `${key}:action:bg`, shape: 'rounded', radius: 999, fill: palette.text,
            interactive: false, pointerEvents: 'none',
            style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
          }),
          ui.row({
            key: `${key}:action:body`, interactive: false, pointerEvents: 'none',
            style: {
              display: 'flex', flexDirection: 'row', alignItems: 'center', justifyContent: 'center',
              gap: 0, paddingLeft: 16, paddingRight: 16, paddingTop: 8, paddingBottom: 8,
            },
          }, [haloText(`${key}:action:label`, actionDescriptor.label, {
            size: 14, lineHeight: 20, weight: 500, color: palette.background, align: 'center',
            wrap: false, maxLines: 1, style: { textAlign: 'center' },
          })]),
        ],
      });
      const reveal = revealOnHover && interactive;
      const offset = reveal && !hovered ? 8 : 0;
      children.push(ui.panel({
        key: `${key}:action`, interactive: false, pointerEvents: 'auto',
        stateSource: 'parent',
        opacityReactive: {
          base: reveal ? (hovered ? 1 : 0) : 1,
          terms: reveal ? { hover: 1 } : {},
        },
        translateYSignal: 'hover',
        ...(reveal ? { translateYTo: offset ? -offset : 0 } : {}),
        style: {
          position: 'absolute', right: 20, bottom: 20,
          translateY: offset,
        },
        children: [actionButton],
      }));
    }

    return ui.panel({
      key,
      style: {
        position: 'relative', width, borderRadius: radius, overflow: 'hidden',
        layer: true, layerClip: 'rounded',
        cursor: interactive && !disabled ? 'pointer' : 'default',
        ...(disabled ? { opacity: 0.5 } : {}),
        ...(props.shadow === false ? {} : {
          shadowColor: withOpacity('#FF000000', 0.35), shadowBlur: 16, shadowInnerAlpha: 0.12,
        }),
      },
      interactive: interactive && !disabled,
      ...(interactive && !disabled ? { pointerEvents: 'auto' } : { pointerEvents: 'none' }),
      role: 'group',
      ariaLabel: props.ariaLabel === undefined
        ? (props.title === undefined ? 'Cutout card' : String(props.title))
        : ui.str(props.ariaLabel, 'Cutout card'),
      dataSlot: 'cutout-card',
      dataState: hovered ? 'hovered' : 'idle',
      stateValues: { hovered, selected: false },
      stateMotions: {
        ...motionsFor(reducedMotion),
        hover: { durationMs: hoverDuration, easing: hoverEase },
        focus: { durationMs: reducedMotion ? 0 : 150, easing: 'ease-out-cubic' },
      },
      ...(reducedMotion ? {} : {
        runtimeOpacity: 0,
        animation: animate.plan({
          id: `${key}:card`,
          mount: [animate.tween('runtimeOpacity', 0, 1, {
            durationMs: 360, delayMs: 0, easing: [0.23, 1, 0.32, 1],
          })],
        }),
      }),
      children,
    });
  }
}


function compactMountainArt(key) {
  return ui.stack({
    key: `${key}:media:art`, interactive: false, pointerEvents: 'none',
    style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
  }, [
    ui.shape({
      key: `${key}:media:sky`, shape: 'box', fill: '#FF1D3B4F',
      startColor: '#FF2F6072', endColor: '#FF14283C', angle: 90,
      interactive: false, pointerEvents: 'none',
      style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
    }),
    ui.shape({
      key: `${key}:media:sun:halo`, shape: 'circle', radius: 20, fill: '#26FFE2A8',
      interactive: false, pointerEvents: 'none',
      style: { position: 'absolute', right: 14, top: 8, width: 40, height: 40 },
    }),
    ui.shape({
      key: `${key}:media:sun`, shape: 'circle', radius: 10, fill: '#D9FFE7B0',
      interactive: false, pointerEvents: 'none',
      style: { position: 'absolute', right: 24, top: 18, width: 20, height: 20 },
    }),
    ui.path({
      key: `${key}:media:ridge:far`, curve: 'linear', area: true, normalized: true,
      points: [0, 0.66, 0.08, 0.53, 0.17, 0.60, 0.28, 0.44, 0.37, 0.55, 0.45, 0.40,
        0.54, 0.53, 0.64, 0.35, 0.72, 0.49, 0.82, 0.41, 0.90, 0.52, 1, 0.46],
      fill: '#FF3E6575', interactive: false, pointerEvents: 'none',
      style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
    }),
    ui.path({
      key: `${key}:media:ridge:mid`, curve: 'linear', area: true, normalized: true,
      points: [0, 0.79, 0.11, 0.65, 0.22, 0.72, 0.34, 0.54, 0.43, 0.64, 0.52, 0.50,
        0.62, 0.66, 0.72, 0.55, 0.82, 0.68, 0.92, 0.60, 1, 0.69],
      fill: '#FF24495A', interactive: false, pointerEvents: 'none',
      style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
    }),
    ui.path({
      key: `${key}:media:ridge:near`, curve: 'linear', area: true, normalized: true,
      points: [0, 0.91, 0.14, 0.78, 0.26, 0.86, 0.39, 0.70, 0.50, 0.80, 0.61, 0.68,
        0.72, 0.79, 0.84, 0.72, 0.94, 0.80, 1, 0.75],
      fill: '#FF122C39', interactive: false, pointerEvents: 'none',
      style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
    }),
  ]);
}

function compactTag(key, value, palette) {
  return ui.row({
    key: `${key}:tag`, interactive: false, pointerEvents: 'none',
    style: {
      position: 'absolute', left: 0, bottom: 0,
      display: 'flex', flexDirection: 'row', alignItems: 'stretch',
    },
  }, [
    cutoutCornerBox(`${key}:tag:corner:tl`, palette.surface, 14, 'tr', {
      position: 'absolute', left: -1, top: -13, width: 14, height: 14,
    }),
    cutoutCornerBox(`${key}:tag:corner:br`, palette.surface, 14, 'tr', {
      position: 'absolute', right: -13, bottom: -1, width: 14, height: 14,
    }),
    cutoutPlate(`${key}:tag:bg`, palette.surface, undefined,
      ui.corner.mixed(
        ui.corner.square(), ui.corner.rounded(10),
        ui.corner.square(), ui.corner.square()),
      { position: 'absolute', left: 0, top: 0, right: 0, bottom: 0 }),
    ui.row({
      key: `${key}:tag:body`, interactive: false, pointerEvents: 'none',
      style: {
        display: 'flex', flexDirection: 'row', alignItems: 'center', justifyContent: 'center',
        gap: 0, paddingLeft: 10, paddingRight: 10, paddingTop: 5, paddingBottom: 5,
      },
    }, [haloText(`${key}:tag:label`, String(value), {
      size: 10, lineHeight: 14, weight: 600, color: palette.text, align: 'left',
      wrap: false, maxLines: 1,
    })]),
  ]);
}

/**
 * CompactCard - dense tile variant of CutoutCard for pickers and grids.
 * Media, title, meta and an optional cutout tag fit a small footprint; selected
 * shows a native ring/check badge and the media slot accepts any custom content.
 */
export class CultCompactCard extends AbstractSurfaceComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 'cult:compact-card');
    const palette = CultFoundation.colors(props.colors);
    const radius = props.radius === undefined ? 16 : ext(props.radius, 'CompactCard radius', 16, 0);
    const width = props.width === undefined ? 164
      : typeof props.width === 'string' ? props.width : Math.max(112, ui.num(props.width, 164));
    const mediaHeight = props.mediaHeight === undefined ? 92 : Math.max(36, ui.num(props.mediaHeight, 92));
    const selected = boolProp(props.selected, 'CompactCard selected', false);
    const disabled = boolProp(props.disabled, 'CompactCard disabled', false);
    const hovered = boolProp(props.hovered, 'CompactCard hovered', false);
    const reducedMotion = reducedMotionFor(props.reducedMotion);
    const onClick = actionFor(props.onClick, 'CompactCard onClick');
    const clickable = !disabled && onClick !== undefined;
    const hoverDuration = reducedMotion ? 0 : 160;

    const mediaContent = [];
    if (props.media !== undefined && props.media !== null) {
      const media = Array.isArray(props.media) ? props.media : [props.media];
      mediaContent.push(...media);
    } else {
      mediaContent.push(compactMountainArt(key));
    }
    const mediaChildren = [
      ui.stack({
        key: `${key}:media:content`, interactive: false, pointerEvents: 'none',
        stateSource: 'parent',
        scale: hovered && !disabled ? 1.04 : 1,
        scaleTo: 1.04, scaleSignal: 'hover',
        style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }, mediaContent),
    ];
    if (props.tag !== undefined && props.tag !== null && String(props.tag).trim() !== '') {
      mediaChildren.push(compactTag(key, props.tag, palette));
    }
    if (selected) {
      mediaChildren.push(ui.row({
        key: `${key}:check`, interactive: false, pointerEvents: 'none',
        style: {
          position: 'absolute', right: 8, top: 8,
          display: 'flex', flexDirection: 'row', alignItems: 'center', justifyContent: 'center',
          width: 22, height: 22,
        },
      }, [
        ui.shape({
          key: `${key}:check:bg`, shape: 'rounded', radius: 999, fill: palette.text,
          interactive: false, pointerEvents: 'none',
          style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
        }),
        svgIcon(`${key}:check:icon`, 'check', palette.background, 12),
      ]));
    }
    const media = ui.stack({
      key: `${key}:media`, interactive: false, pointerEvents: 'none',
      style: { position: 'relative', width: 'fill', height: mediaHeight, overflow: 'hidden' },
    }, mediaChildren);

    const contentChildren = [];
    if (props.title !== undefined && props.title !== null) {
      contentChildren.push(haloText(`${key}:title`, String(props.title), {
        size: 14, lineHeight: 18, weight: 600, color: palette.text, wrap: false, maxLines: 1,
        ellipsis: true, style: { width: 'fill' },
      }));
    }
    if (props.meta !== undefined && props.meta !== null) {
      contentChildren.push(haloText(`${key}:meta`, String(props.meta), {
        size: 11, lineHeight: 15, weight: 400, color: palette.muted, wrap: false, maxLines: 1,
        ellipsis: true, style: { width: 'fill' },
      }));
    }
    if (props.children !== undefined && props.children !== null) {
      const extra = Array.isArray(props.children) ? props.children : [props.children];
      contentChildren.push(...extra);
    }
    const content = ui.column({
      key: `${key}:content`, interactive: false, pointerEvents: 'none',
      style: {
        display: 'flex', flexDirection: 'column', alignItems: 'stretch',
        gap: 3, width: 'fill',
        paddingLeft: 12, paddingRight: 12, paddingTop: 10, paddingBottom: 12,
      },
    }, contentChildren);

    const children = [
      ui.shape({
        key: `${key}:bg`, shape: 'rounded', radius,
        fill: selected ? palette.raised : palette.surface,
        stroke: selected ? withOpacity(palette.text, 0.38) : palette.border, strokeWidth: 1,
        interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }),
      media,
      content,
      ui.shape({
        key: `${key}:selected-ring`, shape: 'rounded', radius,
        fill: '#00000000', stroke: palette.text, strokeWidth: 2,
        stateSource: 'self',
        opacityReactive: { base: 0, terms: { selected: 1 } },
        interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }),
      ui.shape({
        key: `${key}:hover`, shape: 'rounded', radius, fill: '#00000000', stroke: '#00000000',
        stateSource: 'self',
        fillReactive: { base: '#FFFFFFFF', alphaBase: 0, alphaTerms: disabled ? {} : { hover: 0.07, press: 0.12 } },
        interactive: false, pointerEvents: 'none', style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }),
      ui.shape({
        key: `${key}:focus`, shape: 'rounded', radius: Math.max(0, radius - 2), fill: '#00000000',
        stroke: '#FFFFFFFF', strokeWidth: 2, stateSource: 'self',
        strokeReactive: { base: '#FFFFFFFF', alphaBase: 0, alphaTerms: disabled ? {} : { focusVisible: 0.75 } },
        interactive: false, pointerEvents: 'none', style: ui.inset({ left: 2, top: 2, right: 2, bottom: 2 }),
      }),
    ];

    // No root press scale: fractional scaling opens seams between the overlapping cutout
    // tag layers; press feedback uses the overlay fill instead.
    return ui.button({
      key,
      style: {
        position: 'relative', display: 'flex', flexDirection: 'column', alignItems: 'stretch',
        width, borderRadius: radius, overflow: 'hidden', layer: true, layerClip: 'rounded',
        cursor: clickable ? 'pointer' : 'default',
        ...(disabled ? { opacity: 0.45 } : {}),
        ...(props.shadow === false ? {} : {
          shadowColor: withOpacity('#FF000000', 0.28), shadowBlur: 10, shadowInnerAlpha: 0.10,
        }),
      },
      interactive: true, disabled,
      role: 'button',
      ariaLabel: props.ariaLabel === undefined
        ? (props.title === undefined ? 'Compact card' : String(props.title))
        : ui.str(props.ariaLabel, 'Compact card'),
      ...(disabled ? { ariaDisabled: true } : {}),
      dataSlot: 'compact-card',
      dataState: disabled ? 'disabled' : selected ? 'selected' : hovered ? 'hovered' : 'idle',
      stateValues: { disabled, selected },
      stateMotions: {
        ...motionsFor(reducedMotion),
        hover: { durationMs: hoverDuration, easing: 'ease-out-cubic' },
      },
      ...(clickable ? { onClick } : {}),
      children,
    });
  }
}

const GRID_BEAM_PALETTES = Object.freeze({
  colorful: Object.freeze({
    dark: Object.freeze(['#FFFF3264', '#FF28B4DC', '#FF32C850', '#FFB428F0', '#FFFFA01E', '#FF6446FF',
      '#FF288CFF', '#FFF032B4', '#FF1EB9AA', '#FFFF7828', '#FF6446FF', '#FF32C850']),
    light: Object.freeze(['#FFC81E46', '#FF148CB4', '#FF1EA032', '#FF8C14C8', '#FFD2780A', '#FF4628D2',
      '#FF1464D2', '#FFC81E8C', '#FF0F9182', '#FFD25A14', '#FF4628D2', '#FF1EA032']),
  }),
  mono: Object.freeze({
    dark: Object.freeze(['#FFC8C8C8', '#FFB4B4B4', '#FFBEBEBE', '#FFAFAFAF', '#FFC3C3C3', '#FFB9B9B9',
      '#FFB9B9B9', '#FFAAAAAA', '#FFC3C3C3', '#FFB4B4B4', '#FFBEBEBE', '#FFAFAFAF']),
    light: Object.freeze(['#FF5A5A5A', '#FF6E6E6E', '#FF505050', '#FF646464', '#FF555555', '#FF5F5F5F',
      '#FF646464', '#FF505050', '#FF5A5A5A', '#FF6E6E6E', '#FF555555', '#FF5F5F5F']),
  }),
  ocean: Object.freeze({
    dark: Object.freeze(['#FF6450FF', '#FF3C8CFF', '#FF5064DC', '#FF8246FF', '#FF3278E6', '#FF6E5AF0',
      '#FF4682FF', '#FF7850F0', '#FF5A6EE6', '#FF3C64FF', '#FF8C64FF', '#FF5078DC']),
    light: Object.freeze(['#FF3C32B4', '#FF2864D2', '#FF3246BE', '#FF5A32C8', '#FF1E50C8', '#FF463CD2',
      '#FF325ADC', '#FF503CC8', '#FF3C50D2', '#FF2846C8', '#FF6450E6', '#FF3755C3']),
  }),
  sunset: Object.freeze({
    dark: Object.freeze(['#FFFF643C', '#FFFFB432', '#FFFF5050', '#FFFF8C28', '#FFFFC83C', '#FFFF7832',
      '#FFFFA046', '#FFFF5A3C', '#FFFFC832', '#FFFF4646', '#FFFF9628', '#FFFF6450']),
    light: Object.freeze(['#FFC8461E', '#FFD28C14', '#FFBE3232', '#FFC86414', '#FFDCA01E', '#FFC35019',
      '#FFD27828', '#FFBE3C28', '#FFDCA019', '#FFB92D2D', '#FFC86E14', '#FFC34B32']),
  }),
});
const GRID_BEAM_OPACITY = Object.freeze({
  colorful: Object.freeze({ dark: Object.freeze([0.38, 0.35]), light: Object.freeze([0.28, 0.24]) }),
  mono: Object.freeze({ dark: Object.freeze([0.16, 0.13]), light: Object.freeze([0.13, 0.10]) }),
  ocean: Object.freeze({ dark: Object.freeze([0.38, 0.35]), light: Object.freeze([0.28, 0.24]) }),
  sunset: Object.freeze({ dark: Object.freeze([0.38, 0.35]), light: Object.freeze([0.28, 0.24]) }),
});

/**
 * GridBeam - native grid surface with glowing beams travelling along the
 * divider tracks and a content slot above the glow. The static divider strokes
 * were removed so the effect never implies a fixed uniform table grid; content
 * controls its own layout and height unless an explicit height is provided.
 * The Canvas2D particle/bloom reference is reproduced in a single native shader;
 * highlight edges fade in/out instead of popping at wrap boundaries.
 */
export class CultGridBeam extends AbstractSurfaceComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 'cult:grid-beam');
    const palette = CultFoundation.colors(props.colors);
    const rows = Math.max(2, Math.min(16, Math.round(ui.num(props.rows, 3))));
    const cols = Math.max(2, Math.min(16, Math.round(ui.num(props.cols, 4))));
    const colorVariant = selectKey(props.colorVariant,
      { colorful: 1, mono: 1, ocean: 1, sunset: 1 }, 'colorful', 'GridBeam colorVariant');
    const themeKey = selectKey(props.theme, { dark: 1, light: 1, auto: 1 }, 'dark', 'GridBeam theme');
    const theme = themeKey === 'light' ? 'light' : 'dark';
    const active = boolProp(props.active, 'GridBeam active', true);
    const breathe = boolProp(props.breathe, 'GridBeam breathe', true);
    const reducedMotion = reducedMotionFor(props.reducedMotion);
    const duration = props.duration === undefined ? 3 : ext(props.duration, 'GridBeam duration', 3, 0.05);
    const strength = props.strength === undefined ? 1
      : Math.min(1, ext(props.strength, 'GridBeam strength', 1, 0));
    const radius = props.borderRadius === undefined ? 12
      : ext(props.borderRadius, 'GridBeam borderRadius', 12, 0);
    const width = props.width === undefined ? 'fill'
      : typeof props.width === 'string' ? props.width : Math.max(120, ui.num(props.width, 320));
    const height = props.height === undefined ? undefined
      : typeof props.height === 'string' ? props.height : Math.max(1, ui.num(props.height, 1));
    const minHeight = props.minHeight === undefined ? undefined
      : Math.max(0, ui.num(props.minHeight, 0));
    const phase = phaseFor(props.phase);
    const padding = props.padding === undefined ? 0 : Math.max(0, ui.num(props.padding, 0));
    const contentValue = props.children !== undefined ? props.children
      : props.content !== undefined ? props.content : undefined;
    let contentChildren = [];
    if (contentValue !== undefined && contentValue !== null) {
      if (typeof contentValue === 'string') {
        contentChildren = [haloText(`${key}:content:text`, contentValue, {
          size: 14, lineHeight: 22, weight: 400, color: palette.text, wrap: true, maxLines: 4,
        })];
      } else {
        contentChildren = Array.isArray(contentValue) ? contentValue : [contentValue];
      }
    }
    const children = [
      ui.shape({
        key: `${key}:surface`, shape: 'rounded', radius,
        fill: withOpacity(palette.surface, 0.4), stroke: palette.border, strokeWidth: 1,
        interactive: false, pointerEvents: 'none',
        style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }),
      ui.shape({
        key: `${key}:beam`, shape: 'grid-beam', radius,
        rows, cols, colorVariant, theme, active, duration, strength, breathe, reducedMotion,
        effectPalette: GRID_BEAM_PALETTES[colorVariant][theme],
        effectParams: GRID_BEAM_OPACITY[colorVariant][theme],
        phase: active && !reducedMotion ? phase : 0,
        ...phaseAnimation(reducedMotion, active),
        fill: '#FFFFFFFF',
        interactive: false, pointerEvents: 'none',
        style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }),
      ui.panel({
        key: `${key}:content`, interactive: false, pointerEvents: 'none',
        style: {
          position: 'relative', display: 'flex', flexDirection: 'column', alignItems: 'stretch',
          width: 'fill', ...(height !== undefined ? { height: 'fill' } : {}),
          paddingLeft: padding, paddingRight: padding, paddingTop: padding, paddingBottom: padding,
        },
        children: contentChildren,
      }),
    ];
    return ui.panel({
      key,
      style: {
        position: 'relative', width,
        ...(height !== undefined ? { height } : {}),
        ...(minHeight !== undefined ? { minHeight } : {}),
        borderRadius: radius, overflow: 'hidden', layer: true, layerClip: 'rounded',
      },
      interactive: false, pointerEvents: 'none',
      role: 'presentation', dataSlot: 'grid-beam',
      dataState: active ? 'active' : 'paused',
      ariaLabel: props.ariaLabel === undefined ? 'Grid beam' : ui.str(props.ariaLabel, 'Grid beam'),
      children,
    });
  }
}

const TEXT_ANIMATE_TYPES = Object.freeze({
  fadeIn: 1, fadeInUp: 1, popIn: 1, shiftInUp: 1,
  rollIn: 1, whipIn: 1, whipInUp: 1, calmInUp: 1,
});
const TEXT_ANIMATE_WORD_TYPES = new Set(['rollIn', 'whipIn']);

function textAnimateChildProps(type, delayMs, size, lineHeight, reducedMotion, id) {
  if (reducedMotion) return {};
  const common = (tracks, initial = {}) => ({
    ...initial,
    animation: animate.plan({ id, mount: tracks }),
  });
  switch (type) {
    case 'fadeIn':
      return common([
        animate.spring('runtimeOpacity', 0, 1, { stiffness: 100, damping: 12, delayMs }),
        animate.spring('paintTranslateY', 10, 0, { stiffness: 100, damping: 12, delayMs }),
      ], { runtimeOpacity: 0, paintTranslateY: 10 });
    case 'fadeInUp':
      return common([
        animate.tween('runtimeOpacity', 0, 1, { durationMs: 500, delayMs, easing: 'ease-out' }),
        animate.tween('paintTranslateY', 20, 0, { durationMs: 500, delayMs, easing: 'ease-out' }),
      ], { runtimeOpacity: 0, paintTranslateY: 20 });
    case 'popIn':
      return common([
        animate.tween('runtimeOpacity', 0, 1, { durationMs: 150, delayMs, easing: 'ease-out' }),
        animate.spring('paintScale', 0, 1.1, { stiffness: 400, damping: 15, delayMs }),
      ], { runtimeOpacity: 0, paintScale: 0 });
    case 'shiftInUp':
      return common([
        animate.tween('paintTranslateY', lineHeight, 0, {
          durationMs: 800, delayMs, easing: [0.22, 1, 0.36, 1],
        }),
      ], { paintTranslateY: lineHeight });
    case 'whipInUp':
      return common([
        animate.tween('paintTranslateY', lineHeight * 2, 0, {
          durationMs: 750, delayMs, easing: [0.5, -0.15, 0.25, 1.05],
        }),
      ], { paintTranslateY: lineHeight * 2 });
    case 'calmInUp':
      return common([
        animate.tween('paintTranslateY', lineHeight * 2, 0, {
          durationMs: 750, delayMs, easing: [0.125, 0.92, 0.69, 0.975],
        }),
      ], { paintTranslateY: lineHeight * 2 });
    case 'rollIn': {
      const offset = size * 0.25;
      return common([
        animate.tween('runtimeOpacity', 0, 1, {
          durationMs: 650, delayMs, easing: [0.65, 0, 0.75, 1],
        }),
        animate.tween('paintTranslateY', offset, 0, {
          durationMs: 650, delayMs, easing: [0.65, 0, 0.75, 1],
        }),
      ], { runtimeOpacity: 0, paintTranslateY: offset });
    }
    case 'whipIn': {
      const offset = size * 0.35;
      return common([
        animate.tween('runtimeOpacity', 0, 1, {
          durationMs: 450, delayMs, easing: [0.85, 0.1, 0.9, 1.2],
        }),
        animate.tween('paintTranslateY', offset, 0, {
          durationMs: 450, delayMs, easing: [0.85, 0.1, 0.9, 1.2],
        }),
      ], { runtimeOpacity: 0, paintTranslateY: offset });
    }
    default:
      return {};
  }
}

/**
 * TextAnimate - source's eight per-glyph entrance types on native text nodes.
 * Non-word types use a single clipped row; rollIn/whipIn animate words separately
 * exactly as the reference does. All timing and easing run through animate.*.
 */
export class CultTextAnimate extends AbstractSurfaceComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 'cult:text-animate');
    const palette = CultFoundation.colors(props.colors);
    const text = props.text === undefined || props.text === null ? 'Text animate' : String(props.text);
    const type = selectKey(props.type, TEXT_ANIMATE_TYPES, 'whipInUp', 'TextAnimate type');
    const size = props.size === undefined ? 48 : ext(props.size, 'TextAnimate size', 48, 1);
    const lineHeight = props.lineHeight === undefined ? size : ext(props.lineHeight, 'TextAnimate lineHeight', size, 1);
    const weight = props.weight === undefined ? 900 : ui.num(props.weight, 900);
    const color = props.color === undefined ? palette.text : normalizedColor(props.color, palette.text, 'TextAnimate color');
    const reducedMotion = reducedMotionFor(props.reducedMotion);
    if (props.run !== undefined && typeof props.run !== 'number' && typeof props.run !== 'string') {
      throw new TypeError('TextAnimate run must be a string or number.');
    }
    const run = props.run === undefined ? '0' : String(props.run);
    const delaySeconds = props.delay === undefined ? 0 : ext(props.delay, 'TextAnimate delay', 0, 0);
    const baseDelay = delaySeconds * 1000;
    const paddingX = props.paddingX === undefined ? 32 : Math.max(0, ui.num(props.paddingX, 32));
    const paddingY = props.paddingY === undefined ? undefined : Math.max(0, ui.num(props.paddingY, 0));
    const paddingTop = paddingY === undefined ? 20 : paddingY;
    const paddingBottom = paddingY === undefined ? 32 : paddingY;
    const marginTop = props.marginTop === undefined ? 40 : Math.max(0, ui.num(props.marginTop, 40));
    const width = props.width === undefined ? 'fill'
      : typeof props.width === 'string' ? props.width : Math.max(1, ui.num(props.width, 1));
    const wordType = TEXT_ANIMATE_WORD_TYPES.has(type);
    const charStyle = {
      ...textStyle({
        fontFamily: FONT, size, lineHeight, weight, color, align: 'left',
        wrap: false, maxLines: 1, ellipsis: false,
      }),
      flexShrink: 0,
    };

    const makeChar = (char, charKey, delayMs) => {
      const motion = reducedMotion ? {} : textAnimateChildProps(
        type, delayMs, size, lineHeight, reducedMotion, `${key}:${type}:${charKey}:${run}`,
      );
      return ui.text({
        key: `${key}:${charKey}`,
        text: char === ' ' ? '\u00A0' : char,
        color,
        verticalAlign: 'center',
        interactive: false, pointerEvents: 'none',
        ...motion,
        style: charStyle,
      });
    };

    const children = [];
    let clip = false;
    let rootMotion = {};
    if (wordType) {
      const words = text.split(' ').filter(word => word.length > 0);
      words.forEach((word, wordIndex) => {
        const chars = Array.from(word).map((character, charIndex) => {
          const delayMs = baseDelay + wordIndex * 130 + charIndex * 25;
          return makeChar(character, `w:${wordIndex}:c:${charIndex}`, delayMs);
        });
        children.push(ui.row({
          key: `${key}:w:${wordIndex}`,
          interactive: false, pointerEvents: 'none',
          style: {
            display: 'flex', flexDirection: 'row', alignItems: 'center', gap: 0,
            flexShrink: 0,
          },
        }, chars));
      });
    } else {
      clip = true;
      const chars = Array.from(text);
      chars.forEach((character, index) => {
        let delayMs = baseDelay;
        if (type === 'fadeIn') delayMs += 300 + index * 50;
        else if (type === 'fadeInUp') delayMs += 200 + index * 100;
        else if (type === 'popIn') delayMs += 200 + index * 50;
        else delayMs += 200 + index * 10;
        children.push(makeChar(character, `c:${index}`, delayMs));
      });
      if (!reducedMotion) {
        if (type === 'fadeIn' || type === 'fadeInUp') {
          rootMotion = {
            runtimeOpacity: 0,
            animation: animate.plan({
              id: `${key}:root:${run}`,
              mount: [animate.tween('runtimeOpacity', 0, 1, {
                durationMs: 300, delayMs: baseDelay, easing: 'ease-out',
              })],
            }),
          };
        } else if (type === 'popIn') {
          rootMotion = {
            paintScale: 0,
            animation: animate.plan({
              id: `${key}:root:${run}`,
              mount: [animate.tween('paintScale', 0, 1, {
                durationMs: 300, delayMs: baseDelay, easing: 'ease-out',
              })],
            }),
          };
        }
      }
    }

    return ui.row({
      key,
      interactive: false, pointerEvents: 'none',
      role: 'heading',
      ariaLabel: text,
      dataSlot: 'text-animate',
      dataType: type,
      ...rootMotion,
      style: {
        display: 'flex', flexDirection: 'row',
        alignItems: 'center', justifyContent: 'start',
        ...(wordType ? { flexWrap: 'wrap', gap: Math.round(size * 0.25), lineGap: Math.round(size * 0.25) } : {}),
        ...(clip ? { overflow: 'hidden', clip: true } : {}),
        width,
        marginTop,
        paddingLeft: paddingX, paddingRight: paddingX,
        paddingTop, paddingBottom,
      },
      children,
    });
  }
}

/** Preset colors from Cult UI Color Picker (`registry/default/ui/color-picker.tsx`). */
export const CULT_COLOR_PRESETS = Object.freeze([
  '#FF3B30', '#FF9500', '#FFCC00', '#4CD964', '#5AC8FA', '#007AFF',
  '#5856D6', '#FF2D55', '#8E8E93', '#EFEFF4', '#E5E5EA', '#D1D1D6',
]);

function cultHslToHex(hue, saturation, lightness) {
  const h = ((hue % 360) + 360) % 360;
  const s = Math.max(0, Math.min(100, saturation));
  const l = Math.max(0, Math.min(100, lightness)) / 100;
  const a = (s * Math.min(l, 1 - l)) / 100;
  const f = n => {
    const k = (n + h / 30) % 12;
    const channel = l - a * Math.max(Math.min(k - 3, 9 - k, 1), -1);
    return Math.round(255 * channel).toString(16).padStart(2, '0');
  };
  return `#${f(0)}${f(8)}${f(4)}`.toUpperCase();
}

function cultHexToHsv(hex) {
  const match = /^#?([a-f\d]{2})([a-f\d]{2})([a-f\d]{2})$/i.exec(hex);
  if (!match) return [0, 0, 0];
  const r = Number.parseInt(match[1], 16) / 255;
  const g = Number.parseInt(match[2], 16) / 255;
  const b = Number.parseInt(match[3], 16) / 255;
  const max = Math.max(r, g, b), min = Math.min(r, g, b);
  const delta = max - min;
  let hue = 0;
  if (delta !== 0) {
    if (max === r) hue = (g - b) / delta + (g < b ? 6 : 0);
    else if (max === g) hue = (b - r) / delta + 2;
    else hue = (r - g) / delta + 4;
    hue /= 6;
  }
  const saturation = max === 0 ? 0 : delta / max;
  return [Math.round((((hue * 360) % 360) + 360) % 360) % 360,
    Math.round(saturation * 100), Math.round(max * 100)];
}

function cultHsvToHex(hue, saturation, value) {
  const h = ((hue % 360) + 360) % 360;
  const s = Math.max(0, Math.min(100, saturation)) / 100;
  const v = Math.max(0, Math.min(100, value)) / 100;
  const c = v * s, x = c * (1 - Math.abs((h / 60) % 2 - 1)), m = v - c;
  let r = 0, g = 0, b = 0;
  if (h < 60) { r = c; g = x; } else if (h < 120) { r = x; g = c; }
  else if (h < 180) { g = c; b = x; } else if (h < 240) { g = x; b = c; }
  else if (h < 300) { r = x; b = c; } else { r = c; b = x; }
  const hex = channel => Math.round((channel + m) * 255).toString(16).padStart(2, '0');
  return `#${hex(r)}${hex(g)}${hex(b)}`.toUpperCase();
}

function parseCultColor(value) {
  if (typeof value !== 'string') return null;
  const text = value.trim();
  const hexMatch = /^#([a-f\d]{6}|[a-f\d]{8})$/i.exec(text);
  if (hexMatch) {
    const digits = hexMatch[1].toUpperCase();
    const rgb = digits.length === 8 ? digits.slice(2) : digits;
    const argb = digits.length === 8 ? `#${digits}` : `#FF${digits}`;
    const [h, s, v] = cultHexToHsv(rgb);
    return { kind: 'hex', input: `#${digits}`, argb, h, s, v };
  }
  const hslMatch = /^hsl\(\s*(\d+(?:\.\d+)?)\s*,\s*(\d+(?:\.\d+)?)%\s*,\s*(\d+(?:\.\d+)?)%\s*\)$/i.exec(text);
  if (hslMatch) {
    const h = Math.round(((Number(hslMatch[1]) % 360) + 360) % 360);
    const s = Math.round(Math.max(0, Math.min(100, Number(hslMatch[2]))));
    const l = Math.round(Math.max(0, Math.min(100, Number(hslMatch[3]))));
    const hex = cultHslToHex(h, s, l);
    const [hv, sv, vv] = cultHexToHsv(hex.slice(1));
    return {
      kind: 'hsl', input: `hsl(${h}, ${s}%, ${l}%)`, argb: `#FF${hex.slice(1)}`,
      h: hv, s: sv, v: vv,
    };
  }
  return null;
}

function pickerColor(value) {
  return parseCultColor(value) ?? parseCultColor('#FF3B30');
}

function pickerAction(value, label) {
  if (value === undefined || value === null) return undefined;
  if (typeof value !== 'string') throw new TypeError(`${label} must be a string.`);
  return value.trim().length > 0 ? value : undefined;
}

function trimColorString(value, maxLength = 20) {
  if (value.length <= maxLength) return value;
  return `${value.slice(0, maxLength - 3)}...`;
}

/**
 * ColorPicker - native adaptation of Cult UI Color Picker: trigger with swatch and
 * trimmed value, 240px panel with saturation/lightness area, hue track, hex/HSL
 * input, preview swatch and the source's twelve preset swatches. Open state,
 * input focus/draft and chosen color values are host-controlled through actions;
 * pointer coordinates for area/hue edits remain host-owned.
 */
export class CultColorPicker extends AbstractFieldComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 'cult:color-picker');
    const palette = CultFoundation.colors(props.colors);
    const disabled = props.disabled === true;
    const readOnly = props.readOnly === true;
    const blocked = disabled || readOnly;
    const reducedMotion = reducedMotionFor(props.reducedMotion);
    const motions = motionsFor(reducedMotion);
    const width = props.width === undefined ? 200 : Math.max(120, ui.num(props.width, 200));
    const panelWidth = props.panelWidth === undefined ? 240 : Math.max(216, ui.num(props.panelWidth, 240));
    const open = props.open === true && !disabled;
    const current = pickerColor(props.color);
    const inputValue = typeof props.inputValue === 'string' ? props.inputValue : current.input;
    const parsedInput = parseCultColor(inputValue);
    const swatch = parsedInput ? parsedInput.argb : current.argb;
    const h = current.h, s = current.s, v = current.v;
    const toggleAction = pickerAction(props.onToggle, 'ColorPicker onToggle');
    const changeAction = pickerAction(props.onChange, 'ColorPicker onChange');
    const hueAction = pickerAction(props.onHueChange, 'ColorPicker onHueChange');
    const inputFocusAction = pickerAction(props.onInputFocus ?? props.onFocus, 'ColorPicker input action');
    const presetPrefix = props.presetActionPrefix === undefined ? ''
      : props.presetActionPrefix;
    if (typeof presetPrefix !== 'string') throw new TypeError('ColorPicker presetActionPrefix must be a string.');
    const presetSource = props.presets === undefined ? CULT_COLOR_PRESETS : props.presets;
    if (!Array.isArray(presetSource)) throw new TypeError('ColorPicker presets must be an array.');
    const presets = presetSource.map((preset, index) => {
      const parsed = parseCultColor(preset);
      if (!parsed || parsed.kind !== 'hex' || parsed.input.length !== 7) {
        throw new TypeError(`ColorPicker preset ${index} must be a #RRGGBB color.`);
      }
      return parsed;
    });
    const placeholder = ui.str(props.placeholder, '#RRGGBB or hsl(h, s%, l%)');
    const inputField = fieldTextModel({
      value: inputValue,
      focused: props.inputFocused === true,
      caretOffset: props.inputCaretOffset,
      selectionStart: props.inputSelectionStart,
      selectionEnd: props.inputSelectionEnd,
      scrollOffset: props.inputScrollOffset,
      compositionStart: props.inputCompositionStart,
      compositionWidth: props.inputCompositionWidth,
      compositionText: props.inputCompositionText,
      disabled,
      readOnly,
    });
    const triggerLabel = trimColorString(inputValue, 20);
    const trigger = ui.button({
      key: `${key}:trigger`,
      style: {
        position: 'relative', width, minHeight: 40, display: 'flex', flexDirection: 'row',
        alignItems: 'center', paddingLeft: 0, paddingRight: 0, gap: 0,
        borderRadius: 8, borderWidth: 1,
        borderColor: open ? withOpacity(palette.accent, 0.7) : palette.border,
        backgroundColor: palette.surface,
        cursor: disabled ? 'default' : 'pointer',
        ...(disabled ? { opacity: 0.5 } : {}),
      },
      interactive: !disabled, disabled,
      role: 'button',
      ariaLabel: props.ariaLabel === undefined ? 'Color picker' : ui.str(props.ariaLabel, 'Color picker'),
      ...(disabled ? { ariaDisabled: true } : {}),
      dataSlot: 'color-picker-trigger',
      dataState: open ? 'open' : 'closed',
      stateValues: { disabled, selected: open },
      stateMotions: motions,
      ...(!blocked && toggleAction !== undefined ? { onClick: toggleAction } : {}),
      children: [
        ui.shape({
          key: `${key}:trigger:hover`, shape: 'rounded', radius: 7,
          fill: '#00000000', stateSource: 'parent',
          fillReactive: { base: palette.text, alphaBase: 0, alphaTerms: disabled ? {} : { hover: 0.08, press: 0.12 } },
          interactive: false, pointerEvents: 'none', style: ui.inset({ left: 1, top: 1, right: 1, bottom: 1 }),
        }),
        ui.row({
          key: `${key}:trigger:content`, interactive: false, pointerEvents: 'none',
          gap: 8, align: 'center',
          style: { width: 'fill', minHeight: 40, paddingLeft: 14, paddingRight: 12, flexShrink: 0 },
        }, [
          ui.shape({
            key: `${key}:trigger:swatch`, shape: 'circle', fill: swatch,
            stroke: '#26000000', strokeWidth: 1, interactive: false, pointerEvents: 'none',
            style: { width: 16, height: 16, flexShrink: 0 },
          }),
          haloText(`${key}:trigger:value`, triggerLabel, {
            size: 14, lineHeight: 20, weight: 400, color: palette.text, wrap: false, maxLines: 1,
            ellipsis: false, style: { flexGrow: 1, flexShrink: 1, minWidth: 0, whiteSpace: 'nowrap', textOverflow: 'clip' },
          }),
          ui.svg({
            key: `${key}:trigger:chevron`, asset: 'chevron-down', tint: palette.muted,
            interactive: false, pointerEvents: 'none',
            style: { width: 16, height: 16, flexShrink: 0, opacity: 0.5 },
          }),
        ]),
      ],
    });
    const rootChildren = [trigger];
    if (open) {
      const contentWidth = panelWidth - 24;
      const areaWidth = contentWidth;
      const areaHeight = 160;
      const handleX = (s / 100) * areaWidth - 8;
      const handleY = ((100 - v) / 100) * areaHeight - 8;
      const area = ui.button({
        key: `${key}:panel:area`,
        style: {
          position: 'relative', width: areaWidth, height: areaHeight, borderRadius: 8,
          cursor: blocked ? 'default' : 'crosshair',
        },
        interactive: !blocked, disabled: blocked,
        dataSlot: 'color-picker-area',
        stateValues: { disabled: blocked, selected: false },
        stateMotions: motions,
        ...(!blocked && changeAction !== undefined ? { onClick: changeAction } : {}),
        children: [
          ui.stack({
            key: `${key}:panel:area:surface`, interactive: false, pointerEvents: 'none',
            style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0, borderRadius: 8, overflow: 'hidden' }),
          }, [
            ui.shape({
              key: `${key}:panel:area:base`, shape: 'rounded', radius: 8,
              fill: `#FF${cultHsvToHex(h, 100, 100).slice(1)}`, interactive: false, pointerEvents: 'none',
              style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
            }),
            ui.shape({
              key: `${key}:panel:area:white`, shape: 'rounded-gradient', radius: 8,
              startColor: '#FFFFFFFF', endColor: '#00FFFFFF', angle: 0,
              interactive: false, pointerEvents: 'none',
              style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
            }),
            ui.shape({
              key: `${key}:panel:area:black`, shape: 'rounded-gradient', radius: 8,
              startColor: '#00000000', endColor: '#FF000000', angle: 90,
              interactive: false, pointerEvents: 'none',
              style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
            }),
          ]),
          ui.stack({
            key: `${key}:panel:area:handle`, interactive: false, pointerEvents: 'none',
            stateSource: 'parent', scaleTo: reducedMotion ? 1 : 1.2, scaleSignal: 'hover',
            style: ui.absolute(handleX, handleY, 16, 16),
          }, [
            ui.shape({
              key: `${key}:panel:area:handle:dot`, shape: 'circle',
              fill: current.argb, stroke: '#FFFFFFFF', strokeWidth: 2,
              interactive: false, pointerEvents: 'none',
              style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
            }),
          ]),
        ],
      });
      const trackWidth = contentWidth;
      const stopColors = [0, 60, 120, 180, 240, 300, 360]
        .map(degrees => `#FF${cultHsvToHex(degrees, 100, 100).slice(1)}`);
      const segmentWidth = trackWidth / 6;
      const hueThumbX = (h / 360) * trackWidth - 8;
      const hue = ui.button({
        key: `${key}:panel:hue`,
        style: { position: 'relative', width: trackWidth, height: 22, borderRadius: 999,
          cursor: blocked ? 'default' : 'pointer' },
        interactive: !blocked, disabled: blocked,
        dataSlot: 'color-picker-hue',
        stateValues: { disabled: blocked, selected: false },
        stateMotions: motions,
        ...(!blocked && hueAction !== undefined ? { onClick: hueAction } : {}),
        children: [
          ui.stack({
            key: `${key}:panel:hue:track`, interactive: false, pointerEvents: 'none',
            style: { position: 'absolute', left: 0, top: 5, width: trackWidth, height: 12,
              borderRadius: 6, overflow: 'hidden' },
          }, Array.from({ length: 6 }, (_, index) => ui.shape({
            key: `${key}:panel:hue:track:seg:${index}`, shape: 'gradient',
            startColor: stopColors[index], endColor: stopColors[index + 1], angle: 0,
            interactive: false, pointerEvents: 'none',
            style: ui.absolute(index * segmentWidth, 0, segmentWidth + 0.5, 12),
          }))),
          ui.shape({
            key: `${key}:panel:hue:border`, shape: 'rounded', radius: 6,
            fill: '#00000000', stroke: palette.border, strokeWidth: 1,
            interactive: false, pointerEvents: 'none',
            style: ui.absolute(0, 5, trackWidth, 12),
          }),
          ui.stack({
            key: `${key}:panel:hue:thumb`, interactive: false, pointerEvents: 'none',
            stateSource: 'parent', scaleTo: reducedMotion ? 1 : 1.05, scaleSignal: 'hover',
            style: ui.absolute(hueThumbX, 3, 16, 16),
          }, [
            ui.shape({
              key: `${key}:panel:hue:thumb:dot`, shape: 'circle',
              fill: `#FF${cultHsvToHex(h, 100, 100).slice(1)}`, stroke: '#FFFFFFFF', strokeWidth: 2,
              interactive: false, pointerEvents: 'none',
              style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
            }),
          ]),
        ],
      });
      const inputWidth = contentWidth - 32 - 8;
      const invalid = props.invalid === true || (inputValue.length > 0 && parsedInput === null);
      const inputFieldNode = ui.button({
        key: `${key}:panel:input`,
        style: {
          position: 'relative', width: inputWidth, height: 32, display: 'flex', flexDirection: 'row',
          alignItems: 'center', paddingLeft: 8, paddingRight: 8, borderRadius: 6, borderWidth: 1,
          borderColor: invalid ? withOpacity(palette.danger, 0.8)
            : inputField.focused ? withOpacity(palette.accent, 0.8) : palette.border,
          backgroundColor: palette.field, cursor: blocked ? 'default' : 'text',
          ...(blocked ? { opacity: 0.5 } : {}),
        },
        interactive: !blocked, disabled: blocked,
        dataSlot: 'color-picker-input',
        stateValues: { disabled: blocked, selected: false },
        stateMotions: motions,
        ...(!blocked && inputFocusAction !== undefined ? { onClick: inputFocusAction } : {}),
        children: [
          haloText(`${key}:panel:input:value`, inputValue.length > 0 ? inputValue : placeholder, {
            size: 14, lineHeight: 20, weight: 400, color: inputValue.length > 0 ? palette.text : palette.muted,
            wrap: false, maxLines: 1, ellipsis: false, textOffsetX: -inputField.scrollOffset,
            style: { flexGrow: 1, flexShrink: 1, minWidth: 0, whiteSpace: 'nowrap', textOverflow: 'clip' },
          }),
          ...fieldDecoration(`${key}:panel:input`, inputField, {
            x: 0, y: 6, lineHeight: 20, maxWidth: Math.max(1, inputWidth - 16),
            caretColor: palette.text, selectionColor: withOpacity(palette.accent, 0.35),
          }),
        ],
      });
      const preview = ui.stack({
        key: `${key}:panel:preview`, interactive: false, pointerEvents: 'none',
        style: { position: 'relative', width: 32, height: 32, flexShrink: 0 },
      }, [
        ui.shape({
          key: `${key}:panel:preview:swatch`, shape: 'rounded', radius: 6, fill: swatch,
          stroke: palette.border, strokeWidth: 1, interactive: false, pointerEvents: 'none',
          style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
        }),
      ]);
      const inputRow = ui.row({
        key: `${key}:panel:input-row`, gap: 8, align: 'center',
        style: { width: contentWidth, flexShrink: 0 },
      }, [inputFieldNode, preview]);
      const swatchSize = 28;
      const presetButtons = presets.map((preset, index) => {
        const selected = inputValue.trim().toUpperCase() === preset.input;
        const action = presetPrefix.length > 0 ? `${presetPrefix}${index}` : undefined;
        return ui.button({
          key: `${key}:panel:preset:${index}`,
          style: {
            position: 'relative', width: swatchSize, height: swatchSize, flexShrink: 0,
            display: 'flex', flexDirection: 'row', alignItems: 'center', justifyContent: 'center',
            borderRadius: swatchSize / 2, borderWidth: 1,
            borderColor: selected ? palette.text : withOpacity(palette.border, 0.8),
            backgroundColor: preset.argb,
            cursor: blocked ? 'default' : 'pointer',
            ...(blocked ? { opacity: 0.5 } : {}),
          },
          interactive: !blocked, disabled: blocked,
          dataSlot: 'color-picker-preset',
          dataState: selected ? 'selected' : 'idle',
          stateValues: { disabled: blocked, selected },
          stateMotions: motions,
          scaleTo: reducedMotion ? 1 : 0.9, scaleSignal: 'press',
          ...(!blocked && action !== undefined ? { onClick: action } : {}),
          children: selected ? [ui.svg({
            key: `${key}:panel:preset:${index}:check`, asset: 'check', tint: '#FFFFFFFF',
            interactive: false, pointerEvents: 'none',
            ...(reducedMotion ? {} : {
              paintScale: 0,
              animation: animate.plan({
                id: `${key}:preset:${index}:check`,
                mount: [animate.tween('paintScale', 0, 1, { durationMs: 200, easing: 'ease-out' })],
              }),
            }),
            style: { width: 16, height: 16, flexShrink: 0 },
          })] : [],
        });
      });
      const presetRows = [];
      for (let start = 0; start < presetButtons.length; start += 6) {
        presetRows.push(ui.row({
          key: `${key}:panel:presets:row:${start / 6}`, gap: 8, align: 'center',
          style: { width: contentWidth, flexShrink: 0 },
        }, presetButtons.slice(start, start + 6)));
      }
      const presetsRow = ui.column({
        key: `${key}:panel:presets`, gap: 8,
        style: { width: contentWidth, flexShrink: 0, display: 'flex', flexDirection: 'column', alignItems: 'start' },
      }, presetRows);
      const panel = ui.column({
        key: `${key}:panel`, interactive: false, pointerEvents: 'none',
        role: 'group', ariaLabel: 'Color picker panel', dataSlot: 'color-picker-panel',
        ...(reducedMotion ? {} : {
          runtimeOpacity: 0,
          paintScale: 0.95,
          animation: animate.plan({
            id: `${key}:panel`,
            mount: [
              animate.tween('runtimeOpacity', 0, 1, { durationMs: 200, easing: 'ease-out' }),
              animate.tween('paintScale', 0.95, 1, { durationMs: 200, easing: 'ease-out' }),
            ],
          }),
        }),
        style: {
          display: 'flex', flexDirection: 'column', alignItems: 'stretch', gap: 12,
          width: panelWidth, paddingLeft: 12, paddingRight: 12, paddingTop: 12, paddingBottom: 12,
          borderRadius: 10, borderWidth: 1, borderColor: palette.border,
          backgroundColor: palette.surface,
          shadowColor: withOpacity('#FF000000', 0.35), shadowBlur: 16, shadowInnerAlpha: 0.12,
        },
      }, [area, hue, inputRow, presetsRow]);
      rootChildren.push(panel);
    }
    return ui.column({
      key,
      interactive: false, pointerEvents: 'none',
      dataSlot: 'color-picker',
      dataState: open ? 'open' : 'closed',
      style: {
        display: 'flex', flexDirection: 'column', alignItems: 'start', gap: 8,
        width: Math.max(width, open ? panelWidth : width),
      },
    }, rootChildren);
  }
}

export const cultKit = Object.freeze({
  Button: CultHaloButton,
  Card: CultHaloCard,
  Input: CultHaloInput,
  Textarea: CultHaloTextarea,
  Field: CultHaloField,
  Search: CultHaloSearch,
  Dropzone: CultHaloDropzone,
  UploadRow: CultHaloUploadRow,
  Switch: CultHaloSwitch,
  Segmented: CultHaloSegmented,
  ToggleGroup: CultHaloToggleGroup,
  Badge: CultHaloBadge,
  Progress: CultHaloProgress,
  Tabs: CultHaloTabs,
  Notification: CultHaloNotification,
  Toast: CultHaloToast,
  BgAnimateButton: CultBgAnimateButton,
  BorderBeamButton: CultBorderBeamButton,
  BorderBeamCard: CultBorderBeamCard,
  TextureButton: CultTextureButton,
  CopyButton: CultCopyButton,
  GradientHeading: CultGradientHeading,
  MinimalCard: CultMinimalCard,
  TextureCard: CultTextureCard,
  MetalButton: CultMetalButton,
  MetalIconButton: CultMetalIconButton,
  CutoutCard: CultCutoutCard,
  CompactCard: CultCompactCard,
  GridBeam: CultGridBeam,
  TextAnimate: CultTextAnimate,
  ColorPicker: CultColorPicker,
});

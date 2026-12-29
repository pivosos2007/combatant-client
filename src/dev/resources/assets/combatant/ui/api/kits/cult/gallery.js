/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/* Cult UI Halo reference pages, split into Actions, Forms, Selection, Display, Overlays and Navigation. */
import {
  CultBgAnimateButton, CultBorderBeamButton, CultBorderBeamCard, CultCopyButton,
  CultCompactCard, CultCutoutCard, CultGradientHeading, CultGridBeam, CultHaloBadge, CultHaloButton, CultHaloCard,
  CultHaloDropzone, CultHaloField, CultHaloInput, CultHaloNotification, CultHaloProgress,
  CultHaloSearch, CultHaloSegmented, CultHaloSwitch, CultHaloTabs, CultHaloTextarea,
  CultHaloToast, CultHaloToggleGroup, CultHaloUploadRow, CultMetalButton, CultMetalIconButton,
  CultMinimalCard, CultTextAnimate, CultTextureButton, CultTextureCard, CultColorPicker,
} from '../common/cult.js';
import { textStyle, withOpacity } from '../common/base.js';
import { galleryField, galleryFieldState } from '../common/field-gallery.js';

export const CULT_GALLERY_GROUPS = Object.freeze([
  ['Actions', [['actions', 'Buttons & Cards'], ['controls', 'Animated Controls']]],
  ['Effects', [['effects', 'Effects & Motion']]],
  ['Forms', [['forms', 'Inputs & Fields'], ['color-picker', 'Color Picker']]],
  ['Search', [['search', 'Search']]],
  ['Upload', [['dropzone', 'Dropzone']]],
  ['Selection', [['selection', 'Selection']]],
  ['Display', [['display', 'Badges & Progress']]],
  ['Overlays', [['overlays', 'Notifications & Toasts']]],
  ['Navigation', [['navigation', 'Tabs']]],
]);
export const CULT_GALLERY_PAGES = Object.freeze([
  'actions', 'controls', 'effects', 'forms', 'color-picker', 'search', 'dropzone', 'selection', 'display', 'overlays', 'navigation',
]);

const FONT = 'Inter';
const MUTED = '#FFA1A1A1';
const TEXT = '#FFEDEDED';

const PAGE_HEIGHTS = Object.freeze({
  actions: Object.freeze({ wide: 721, mid: 1008, narrow: 1089, tiny: 1355 }),
  controls: Object.freeze({ wide: 1440, mid: 1562, narrow: 1887, tiny: 2073 }),
  effects: Object.freeze({ wide: 2117, mid: 3056, narrow: 3528, tiny: 4061 }),
  forms: Object.freeze({ wide: 1063, mid: 1125, narrow: 1165, tiny: 1165 }),
  'color-picker': Object.freeze({ wide: 686, mid: 748, narrow: 808, tiny: 808 }),
  search: Object.freeze({ wide: 450, mid: 532, narrow: 590, tiny: 648 }),
  dropzone: Object.freeze({ wide: 898, mid: 1000, narrow: 1058, tiny: 1140 }),
  selection: Object.freeze({ wide: 460, mid: 608, narrow: 712, tiny: 784 }),
  display: Object.freeze({ wide: 646, mid: 708, narrow: 728, tiny: 762 }),
  overlays: Object.freeze({ wide: 702, mid: 842, narrow: 1016, tiny: 1132 }),
  navigation: Object.freeze({ wide: 588, mid: 670, narrow: 670, tiny: 716 }),
});

function pageHeightFor(page, contentWidth) {
  const heights = PAGE_HEIGHTS[page] ?? PAGE_HEIGHTS.actions;
  if (contentWidth >= 896) return heights.wide;
  if (contentWidth >= 640) return heights.mid;
  if (contentWidth >= 424) return heights.narrow;
  return heights.tiny;
}

function label(key, value, width, options = {}) {
  const size = options.size ?? 14;
  const lineHeight = options.lineHeight ?? 22;
  return ui.text({
    key, text: String(value), color: options.color ?? TEXT,
    interactive: false, pointerEvents: 'none',
    verticalAlign: options.wrap ? 'top' : 'center',
    style: {
      ...textStyle({
        fontFamily: FONT, size, lineHeight, weight: options.weight ?? 400,
        color: options.color ?? TEXT, align: 'left', wrap: options.wrap === true,
        maxLines: options.maxLines ?? 3,
      }),
      ...(options.wrap ? { width, maxTextWidth: width } : {}),
      ...(options.style ?? {}),
    },
  });
}

function section(key, title, caption, width, children) {
  return ui.column({
    key, interactive: false, pointerEvents: 'none',
    style: {
      display: 'flex', flexDirection: 'column', alignItems: 'stretch',
      gap: 16, width: 'fill',
    },
  }, [
    ui.column({
      key: `${key}:heading`, interactive: false, pointerEvents: 'none',
      style: { display: 'flex', flexDirection: 'column', gap: 4, alignItems: 'stretch', width: 'fill' },
    }, [
      label(`${key}:title`, title, width, { size: 16, lineHeight: 24, weight: 600 }),
      label(`${key}:caption`, caption, width, { size: 13, lineHeight: 20, color: MUTED, wrap: true, maxLines: 2 }),
    ]),
    ...children,
  ]);
}

function row(key, width, children, options = {}) {
  return ui.row({
    key, interactive: false, pointerEvents: 'none',
    style: {
      display: 'flex', flexDirection: 'row', flexWrap: 'wrap', alignItems: options.align ?? 'center',
      justifyContent: 'start', gap: options.gap ?? 14, lineGap: options.lineGap ?? 12, width: 'fill',
    },
  }, children);
}

function labelledControl(key, control, text) {
  return ui.row({
    key, interactive: false, pointerEvents: 'none',
    style: { display: 'flex', flexDirection: 'row', alignItems: 'center', gap: 10, width: 'fit' },
  }, [
    control,
    label(`${key}:label`, text, 220, { size: 13, lineHeight: 20, color: MUTED }),
  ]);
}

function pageShell(page, title, intro, contentWidth, pageWidth, pageHeight, sections, footerText) {
  return ui.column({
    key: `cultg:${page}:page`,
    interactive: false, pointerEvents: 'none',
    style: {
      position: 'absolute', left: 0, top: 0, width: 'fill', height: pageHeight,
      display: 'flex', flexDirection: 'column', alignItems: 'stretch', gap: 24,
      paddingLeft: 28, paddingRight: 28, paddingTop: 22, paddingBottom: 28,
    },
  }, [
    ui.column({
      key: `cultg:${page}:header`, interactive: false, pointerEvents: 'none',
      style: { display: 'flex', flexDirection: 'column', gap: 10, alignItems: 'stretch', width: 'fill' },
    }, [
      label(`cultg:${page}:heading`, title, contentWidth, { size: 28, lineHeight: 36, weight: 600 }),
      label(`cultg:${page}:intro`, intro, contentWidth, { size: 14, lineHeight: 22, color: MUTED, wrap: true, maxLines: 2 }),
    ]),
    ui.shape({
      key: `cultg:${page}:header-rule`, shape: 'rect',
      style: { width: 'fill', height: 1 }, fill: '#1AFFFFFF',
      interactive: false, pointerEvents: 'none',
    }),
    ...sections,
    ui.shape({
      key: `cultg:${page}:footer-rule`, shape: 'rect',
      style: { width: 'fill', height: 1 }, fill: '#1AFFFFFF',
      interactive: false, pointerEvents: 'none',
    }),
    label(`cultg:${page}:footer`, footerText, contentWidth, { size: 13, lineHeight: 20, color: MUTED, wrap: true, maxLines: 2 }),
  ]);
}

const FOOTER = 'Halo surfaces are native UI nodes. Glow motion, spinner, thumbs, progress and indicator movement are advanced by the host phase or retained bounds; reduced motion holds the glow still.';

function renderActions(data, contentWidth, pageWidth, pageHeight) {
  const cardWidth = Math.min(512, contentWidth);
  const smallCardWidth = Math.min(360, contentWidth);
  const buttons = [
    { key: 'cultg:btn:default', label: 'Continue', width: 132, phase: 0.22, onClick: 'lab:cult:button:continue' },
    { key: 'cultg:btn:solid', label: 'Solid surface', width: 164, translucent: false, phase: 0.48,
      onClick: 'lab:cult:button:solid' },
    { key: 'cultg:btn:loading', label: 'Continue', isLoading: true, loadingText: 'Working on it:', width: 248,
      phase: 0.34 },
    { key: 'cultg:btn:disabled', label: 'Continue', width: 132, disabled: true, phase: 0.2 },
    { key: 'cultg:btn:icon', label: 'Saved', leadingIcon: 'check', width: 148, phase: 0.36,
      onClick: 'lab:cult:button:saved' },
    { key: 'cultg:btn:hover', label: 'Emphasized', width: 160, hovered: true, phase: 0.58,
      onClick: 'lab:cult:button:hover' },
  ];
  return pageShell('actions', 'Cult UI — Buttons & Cards',
    'HaloButton and HaloCard share frosted fills, gradient rims and a native halo-glow underlay. The spinner is a native phase-driven arc.',
    contentWidth, pageWidth, pageHeight, [
      section('cultg:buttons', 'HaloButton',
        'Animated gradient rim, frosted fill and loading state. 46px outer height, 24px horizontal padding; the loading ring rotates natively.',
        contentWidth, [
          row('cultg:buttons:row', contentWidth, buttons.map(button => CultHaloButton.render(button))),
        ]),
      section('cultg:cards', 'HaloCard',
        'Header, description, content and footer slots share the same gradient rim and frosted surface, including success and destructive rim variants.',
        contentWidth, [
          row('cultg:cards:row', contentWidth, [
            CultHaloCard.render({
              key: 'cultg:card:full', width: cardWidth,
              title: 'Composable card',
              description: 'Header, content and footer slots share the same frosted surface and gradient rim. The rim is a native shader layer, and wrapped text keeps its measured height.',
              content: 'Use HaloCard for featured plans, AI results or announcements. Slot content uses the same Inter typography as the rest of the kit.',
              footer: 'Updated just now', footerJustify: 'between', phase: 0.28,
            }),
            CultHaloCard.render({
              key: 'cultg:card:minimal', width: smallCardWidth, rim: 'success',
              title: 'Minimal layout',
              description: 'Title and description only with the success rim variant.',
              phase: 0.62,
            }),
          ], { align: 'start', gap: 24, lineGap: 20 }),
        ]),
    ], FOOTER);
}

function renderControls(data, contentWidth, pageWidth, pageHeight) {
  const copyWidth = Math.min(330, contentWidth);
  const beamCardWidth = Math.min(340, contentWidth);
  const cardWidth = Math.min(300, contentWidth);
  const copied = data.cultCopied === true;
  return pageShell('controls', 'Cult UI - Animated Controls',
    'Animated conic buttons, angular border beams, beveled texture buttons, copy morphing, gradient headings and layered cards run on native gradient, layer and motion primitives.', contentWidth, pageWidth, pageHeight, [
      section('cultg:bg-animate', 'BgAnimateButton',
        'Rotating conic-gradient background with Cult gradient and animation presets. The host phase advances spin and pulse; reduced motion freezes animation.',
        contentWidth, [
          row('cultg:bg-animate:row', contentWidth, [
            CultBgAnimateButton.render({
              key: 'cultg:bg:default', label: 'Launch', gradient: 'default', animation: 'spin',
              phase: 0.2, onClick: 'lab:cult:button:continue',
            }),
            CultBgAnimateButton.render({
              key: 'cultg:bg:ocean', label: 'Ocean', gradient: 'ocean', animation: 'spin-fast',
              rounded: '2xl', phase: 0.36, onClick: 'lab:cult:button:solid',
            }),
            CultBgAnimateButton.render({
              key: 'cultg:bg:candy', label: 'Pulse', gradient: 'candy', animation: 'pulse',
              rounded: 'xl', phase: 0.48, onClick: 'lab:cult:button:saved',
            }),
            CultBgAnimateButton.render({
              key: 'cultg:bg:forest', label: 'Slow', gradient: 'forest', animation: 'spin-slow',
              size: 'sm', phase: 0.6,
            }),
            CultBgAnimateButton.render({
              key: 'cultg:bg:nebula', label: 'Nebula', gradient: 'nebula', size: 'lg',
              rounded: '3xl', shadow: 'deep', phase: 0.72,
            }),
            CultBgAnimateButton.render({
              key: 'cultg:bg:sunset', label: 'Disabled', gradient: 'sunset', shadow: 'flat',
              disabled: true, phase: 0.84,
            }),
          ], { gap: 14, lineGap: 12 }),
        ]),
      section('cultg:beam-buttons', 'BorderBeamButton & BorderBeamCard',
        'A native angular stroke beam rotates around buttons and cards; inactive controls keep a static hairline. Durations and beam thickness match the source presets.',
        contentWidth, [
          row('cultg:beam-buttons:row', contentWidth, [
            CultBorderBeamButton.render({
              key: 'cultg:beam:default', label: 'Continue', phase: 0.24,
              onClick: 'lab:cult:button:continue',
            }),
            CultBorderBeamButton.render({
              key: 'cultg:beam:warm', label: 'Deploy', beamSize: 'md', durationSeconds: 5,
              borderRadius: 14, startColor: '#FFFB7185', endColor: '#FFFBBF24', phase: 0.5,
            }),
            CultBorderBeamButton.render({
              key: 'cultg:beam:off', label: 'Inactive', active: false,
            }),
          ], { gap: 16, lineGap: 12 }),
          CultBorderBeamCard.render({
            key: 'cultg:beam-card:featured', width: beamCardWidth, title: 'Beamed card',
            description: 'A compound card surface with a live angular stroke and concentric corners.',
            content: 'Use beam cards for featured plans, saved configurations or release callouts.',
            footer: ['Updated just now', 'v2'], phase: 0.32,
          }),
        ]),
      section('cultg:buttons-extra', 'TextureButton & CopyButton',
        'Beveled double-frame TextureButton variants and a CopyButton control whose icon swaps through retained scale and opacity.',
        contentWidth, [
          row('cultg:texture:row', contentWidth, [
            CultTextureButton.render({ key: 'cultg:texture:primary', label: 'Primary', onClick: 'lab:cult:button:continue' }),
            CultTextureButton.render({ key: 'cultg:texture:accent', variant: 'accent', label: 'Accent', onClick: 'lab:cult:button:solid' }),
            CultTextureButton.render({ key: 'cultg:texture:destructive', variant: 'destructive', label: 'Delete' }),
            CultTextureButton.render({ key: 'cultg:texture:secondary', variant: 'secondary', label: 'Secondary' }),
            CultTextureButton.render({ key: 'cultg:texture:minimal', variant: 'minimal', size: 'sm', label: 'Minimal' }),
            CultTextureButton.render({ key: 'cultg:texture:icon', variant: 'icon' }),
          ], { gap: 12, lineGap: 12 }),
          row('cultg:copy:row', contentWidth, [
            CultCopyButton.render({ key: 'cultg:copy:inline', copied, onClick: 'lab:cult:copy:toggle' }),
            CultCopyButton.render({ key: 'cultg:copy:small', size: 'sm', copied: !copied,
              onClick: 'lab:cult:copy:toggle' }),
            CultCopyButton.render({ key: 'cultg:copy:outline', variant: 'outline', layout: 'overlay',
              copied, onClick: 'lab:cult:copy:toggle' }),
            CultCopyButton.render({ key: 'cultg:copy:secondary', variant: 'secondary', size: 'lg' }),
          ], { gap: 12, lineGap: 12 }),
        ]),
      section('cultg:gradient-headings', 'GradientHeading',
        'Per-line gradient text in four Cult variants and source size/weight scales.',
        contentWidth, [
          ui.column({
            key: 'cultg:heading:list', interactive: false, pointerEvents: 'none',
            style: { display: 'flex', flexDirection: 'column', alignItems: 'stretch', gap: 8, width: 'fill' },
          }, [
            CultGradientHeading.render({ key: 'cultg:heading:default', text: 'Gradient heading', size: 'lg' }),
            CultGradientHeading.render({ key: 'cultg:heading:pink', text: 'Pink accent', variant: 'pink', size: 'sm', weight: 'semi' }),
            CultGradientHeading.render({ key: 'cultg:heading:light', text: 'Light title', variant: 'light', size: 'default', weight: 'semi' }),
            CultGradientHeading.render({ key: 'cultg:heading:secondary', text: 'Secondary label', variant: 'secondary', size: 'xs', weight: 'base' }),
          ]),
        ]),
      section('cultg:cards-extra', 'MinimalCard & TextureCard',
        'Neutral rounded cards with media/title/description/content/footer slots and concentric texture borders.',
        contentWidth, [
          row('cultg:cards-extra:row', contentWidth, [
            CultMinimalCard.render({
              key: 'cultg:minimal-card', width: cardWidth, title: 'Minimal card',
              description: 'A quiet neutral surface for compact metadata.',
              content: 'Compose media, title, description, content and footer slots in flow.',
              footer: ['Updated now'],
            }),
            CultTextureCard.render({
              key: 'cultg:texture-card', width: cardWidth, title: 'Texture card',
              description: 'Concentric hairline borders around a dark gradient shell.',
              content: 'Use for featured configuration summaries or release notes.',
              footer: ['Texture shell'],
            }),
          ], { align: 'start', gap: 20, lineGap: 18 }),
        ]),
    ], FOOTER);
}

function effectsText(key, value, options = {}) {
  const size = options.size ?? 14;
  const lineHeight = options.lineHeight ?? 20;
  const wrap = options.wrap === true;
  return ui.text({
    key, text: String(value ?? ''), color: options.color ?? TEXT,
    verticalAlign: wrap ? 'top' : 'center',
    interactive: false, pointerEvents: 'none',
    style: {
      ...textStyle({
        fontFamily: FONT, size, lineHeight, weight: options.weight ?? 400,
        color: options.color ?? TEXT, align: options.align ?? 'left',
        wrap, maxLines: options.maxLines ?? (wrap ? 2 : 1), ellipsis: false,
      }),
      ...(wrap || options.width !== undefined ? { width: options.width ?? 'fill' } : {}),
      ...(options.width !== undefined ? { maxTextWidth: options.width } : {}),
      ...(options.style ?? {}),
    },
  });
}

function effectsGridBadge(key, value, color) {
  return ui.row({
    key, interactive: false, pointerEvents: 'none',
    style: {
      position: 'relative', display: 'flex', flexDirection: 'row',
      alignItems: 'center', justifyContent: 'center',
    },
  }, [
    ui.shape({
      key: `${key}:bg`, shape: 'rounded', radius: 999,
      fill: withOpacity(color, 0.12), stroke: withOpacity(color, 0.30), strokeWidth: 1,
      interactive: false, pointerEvents: 'none',
      style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
    }),
    ui.row({
      key: `${key}:body`, interactive: false, pointerEvents: 'none',
      style: {
        display: 'flex', flexDirection: 'row', alignItems: 'center', justifyContent: 'center',
        paddingLeft: 10, paddingRight: 10, paddingTop: 4, paddingBottom: 4,
      },
    }, [effectsText(`${key}:text`, value, { size: 12, lineHeight: 16, weight: 500, color })]),
  ]);
}

function effectsProgressCell(key, percent, color) {
  const pct = Math.max(0, Math.min(100, percent));
  return ui.row({
    key, interactive: false, pointerEvents: 'none',
    style: {
      display: 'flex', flexDirection: 'row', alignItems: 'center', justifyContent: 'start',
      gap: 10, width: 'fill',
    },
  }, [
    ui.row({
      key: `${key}:track`, interactive: false, pointerEvents: 'none',
      style: {
        display: 'flex', flexDirection: 'row', alignItems: 'center',
        flexGrow: 1, flexShrink: 1, minWidth: 18, height: 4,
      },
    }, [
      ui.shape({
        key: `${key}:fill`, shape: 'rounded', radius: 2, fill: color,
        interactive: false, pointerEvents: 'none',
        style: { height: 4, flexGrow: pct, flexShrink: 1, minWidth: 0 },
      }),
      ui.shape({
        key: `${key}:rest`, shape: 'rounded', radius: 2, fill: '#26FFFFFF',
        interactive: false, pointerEvents: 'none',
        style: { height: 4, flexGrow: Math.max(0.01, 100 - pct), flexShrink: 1, minWidth: 0 },
      }),
    ]),
    effectsText(`${key}:value`, `${Math.round(pct)}%`, {
      size: 11, lineHeight: 16, color: MUTED, align: 'right', width: 32,
      style: { width: 32, maxTextWidth: 32, textAlign: 'right', flexShrink: 0 },
    }),
  ]);
}

function effectsGridCell(key, children, options = {}) {
  return ui.row({
    key, interactive: false, pointerEvents: 'none',
    style: {
      display: 'flex', flexDirection: 'row', alignItems: 'center', justifyContent: 'start',
      width: 'fill', height: 'fill', gap: 8, minWidth: 0,
      paddingLeft: options.paddingX ?? 18, paddingRight: options.paddingX ?? 18,
      paddingTop: options.paddingY ?? 12, paddingBottom: options.paddingY ?? 12,
    },
  }, children);
}

function effectsTableGrid(data) {
  const columns = ['Project', 'Status', 'Lead', 'Progress'];
  const rows = [
    ['Quantum Core', 'Active', 'Aria Chen', 78],
    ['Nebula API', 'Review', 'Kai Tanaka', 92],
    ['Void Engine', 'Active', 'Zara Osei', 45],
    ['Pulse Sync', 'Paused', 'Lev Petrov', 61],
  ];
  const statusColors = { Active: '#FF34D399', Review: '#FF60A5FA', Paused: '#FFFBBF24' };
  const progressColor = '#FF38BDF8';
  const cells = [];
  columns.forEach((value, index) => {
    cells.push(effectsGridCell(`cultg:grid:table:head:${index}`, [
      effectsText(`cultg:grid:table:head:${index}:text`, value.toUpperCase(), {
        size: 10.5, lineHeight: 16, weight: 600, color: MUTED, wrap: false,
        style: { width: 'fill', minWidth: 0 },
      }),
    ]));
  });
  rows.forEach((row, rowIndex) => {
    const project = effectsGridCell(`cultg:grid:table:r${rowIndex}:c0`, [
      effectsText(`cultg:grid:table:r${rowIndex}:c0:text`, row[0], {
        size: 14, lineHeight: 20, weight: 500, wrap: false,
        style: { width: 'fill', minWidth: 0 },
      }),
    ]);
    const status = effectsGridCell(`cultg:grid:table:r${rowIndex}:c1`, [
      effectsGridBadge(`cultg:grid:table:r${rowIndex}:status`, row[1], statusColors[row[1]] ?? MUTED),
    ]);
    const lead = effectsGridCell(`cultg:grid:table:r${rowIndex}:c2`, [
      effectsText(`cultg:grid:table:r${rowIndex}:c2:text`, row[2], {
        size: 14, lineHeight: 20, weight: 400, color: MUTED, wrap: false,
        style: { width: 'fill', minWidth: 0 },
      }),
    ]);
    const progress = effectsGridCell(`cultg:grid:table:r${rowIndex}:c3`, [
      effectsProgressCell(`cultg:grid:table:r${rowIndex}:progress`, row[3], progressColor),
    ]);
    cells.push(project, status, lead, progress);
  });
  return ui.stack({
    key: 'cultg:grid:table', interactive: false, pointerEvents: 'none',
    style: {
      gridTemplateColumns: '1fr 1fr 1fr 1fr',
      gridTemplateRows: '1fr 1fr 1fr 1fr 1fr',
      alignItems: 'stretch', width: 'fill', height: 240,
    },
  }, cells);
}

function effectsMetricsGrid() {
  const metrics = [
    ['Latency', '12ms', '-3ms', '#FF34D399'],
    ['Throughput', '2.4k', '+180', '#FF34D399'],
    ['Uptime', '99.97%', '+0.02%', '#FF34D399'],
    ['Requests', '847k', '+12k', '#FF34D399'],
    ['Errors', '0.03%', '-0.01%', '#FF38BDF8'],
    ['Cache Hit', '94.2%', '+1.8%', '#FF34D399'],
  ];
  const cells = metrics.map((entry, index) => ui.column({
    key: `cultg:grid:metrics:${index}`, interactive: false, pointerEvents: 'none',
    style: {
      display: 'flex', flexDirection: 'column', alignItems: 'stretch', justifyContent: 'center',
      width: 'fill', gap: 4,
      paddingLeft: 18, paddingRight: 18, paddingTop: 14, paddingBottom: 14,
    },
  }, [
    effectsText(`cultg:grid:metrics:${index}:label`, entry[0].toUpperCase(), {
      size: 10.5, lineHeight: 14, weight: 500, color: MUTED, wrap: true, maxLines: 1,
    }),
    effectsText(`cultg:grid:metrics:${index}:value`, entry[1], {
      size: 22, lineHeight: 28, weight: 700, wrap: true, maxLines: 1,
    }),
    effectsText(`cultg:grid:metrics:${index}:delta`, entry[2], {
      size: 11.5, lineHeight: 16, weight: 400, color: entry[3], wrap: true, maxLines: 1,
    }),
  ]));
  return ui.stack({
    key: 'cultg:grid:metrics', interactive: false, pointerEvents: 'none',
    style: {
      gridTemplateColumns: '1fr 1fr 1fr',
      gridTemplateRows: 'auto auto',
      alignItems: 'stretch', width: 'fill',
    },
  }, cells);
}

function effectsReplayButton() {
  return ui.button({
    key: 'cultg:text-animate:replay', onClick: 'lab:cult:text:replay',
    style: {
      position: 'relative', display: 'flex', flexDirection: 'column', alignItems: 'stretch',
      justifyContent: 'center', width: 'fit', minHeight: 36, borderRadius: 999,
      cursor: 'pointer',
    },
    scaleTo: 0.96, scaleSignal: 'press',
    interactive: true, disabled: false,
    role: 'button', ariaLabel: 'Replay text animations',
    dataSlot: 'effects-replay',
    stateValues: { disabled: false, selected: false },
    stateMotions: {
      hover: { durationMs: 140, easing: 'ease-out-cubic' },
      press: { durationMs: 140, easing: 'ease-out-cubic' },
    },
    children: [
      ui.shape({
        key: 'cultg:text-animate:replay:bg', shape: 'rounded', radius: 999,
        fill: '#FF1F1F22', stroke: '#26FFFFFF', strokeWidth: 1,
        interactive: false, pointerEvents: 'none',
        style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }),
      ui.shape({
        key: 'cultg:text-animate:replay:hover', shape: 'rounded', radius: 999,
        fill: '#FFFFFFFF', stateSource: 'parent',
        opacityReactive: { base: 0, terms: { hover: 0.08, press: 0.14 } },
        interactive: false, pointerEvents: 'none',
        style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
      }),
      ui.row({
        key: 'cultg:text-animate:replay:body', interactive: false, pointerEvents: 'none',
        style: {
          display: 'flex', flexDirection: 'row', alignItems: 'center', justifyContent: 'center',
          gap: 8, paddingLeft: 16, paddingRight: 18, paddingTop: 8, paddingBottom: 8,
        },
      }, [
        ui.svg({
          key: 'cultg:text-animate:replay:icon', asset: 'repeat', tint: TEXT,
          interactive: false, pointerEvents: 'none',
          style: { width: 14, height: 14, flexShrink: 0 },
        }),
        effectsText('cultg:text-animate:replay:label', 'Replay animations', {
          size: 14, lineHeight: 20, weight: 500,
        }),
      ]),
    ],
  });
}

function compactGalleryArt(key, options) {
  return ui.stack({
    key: `${key}:art`, interactive: false, pointerEvents: 'none',
    style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
  }, [
    ui.shape({
      key: `${key}:art:sky`, shape: 'box', fill: options.sky,
      startColor: options.start, endColor: options.end, angle: 90,
      interactive: false, pointerEvents: 'none',
      style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
    }),
    ui.shape({
      key: `${key}:art:sun`, shape: 'circle', radius: options.sunRadius, fill: options.sun,
      interactive: false, pointerEvents: 'none',
      style: { position: 'absolute', right: 18, top: 14, width: options.sunSize, height: options.sunSize },
    }),
    ui.path({
      key: `${key}:art:ridge:back`, curve: 'linear', area: true, normalized: true,
      points: options.backPoints, fill: options.back,
      interactive: false, pointerEvents: 'none',
      style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
    }),
    ui.path({
      key: `${key}:art:ridge:front`, curve: 'linear', area: true, normalized: true,
      points: options.frontPoints, fill: options.front,
      interactive: false, pointerEvents: 'none',
      style: ui.inset({ left: 0, top: 0, right: 0, bottom: 0 }),
    }),
  ]);
}

function compactDuneArt(key) {
  return compactGalleryArt(key, {
    sky: '#FFC98B63', start: '#FFE6B58B', end: '#FF8B4E3C',
    sun: '#FFFFE4B8', sunRadius: 12, sunSize: 24,
    backPoints: [0, 0.56, 0.18, 0.40, 0.36, 0.52, 0.52, 0.32, 0.72, 0.50, 0.88, 0.38, 1, 0.48],
    back: '#FFB06952',
    frontPoints: [0, 0.78, 0.16, 0.62, 0.33, 0.74, 0.52, 0.58, 0.70, 0.72, 0.86, 0.60, 1, 0.70],
    front: '#FF6B3E37',
  });
}

function compactCoastArt(key) {
  return compactGalleryArt(key, {
    sky: '#FF24566A', start: '#FF4E8C9A', end: '#FF173647',
    sun: '#FFE8F6F2', sunRadius: 9, sunSize: 18,
    backPoints: [0, 0.52, 0.20, 0.44, 0.40, 0.50, 0.60, 0.38, 0.80, 0.48, 1, 0.42],
    back: '#FF2D6F7E',
    frontPoints: [0, 0.72, 0.22, 0.62, 0.45, 0.70, 0.68, 0.60, 0.86, 0.68, 1, 0.64],
    front: '#FF153F50',
  });
}

function renderEffects(data, contentWidth, pageWidth, pageHeight) {
  const cutoutWidth = Math.min(448, contentWidth);
  const beamWidth = Math.min(660, contentWidth);
  const stripWidth = Math.min(360, contentWidth);
  const textRun = Math.max(0, Math.round(ui.num(data.cultTextRun, 0)));
  const textSampleWidth = contentWidth >= 640
    ? Math.floor((contentWidth - 18) / 2) : contentWidth;
  const textTypes = [
    ['fadeIn', 'Fade In'], ['fadeInUp', 'Fade In Up'], ['popIn', 'Pop In'], ['shiftInUp', 'Shift In Up'],
    ['rollIn', 'Roll In'], ['whipIn', 'Whip In'], ['whipInUp', 'Whip In Up'], ['calmInUp', 'Calm In Up'],
  ];
  const textSamples = textTypes.map(([type, text]) => ui.column({
    key: `cultg:text-animate:${type}`, interactive: false, pointerEvents: 'none',
    style: {
      display: 'flex', flexDirection: 'column', alignItems: 'stretch', gap: 4,
      width: textSampleWidth,
    },
  }, [
    label(`cultg:text-animate:${type}:caption`, type, textSampleWidth,
      { size: 12, lineHeight: 16, color: MUTED }),
    CultTextAnimate.render({
      key: `cultg:text:${type}`, text, type, run: textRun,
      size: 36, lineHeight: 40, paddingX: 0, paddingY: 6, marginTop: 0, width: 'fill',
    }),
  ]));
  return pageShell('effects', 'Cult UI - Effects & Motion',
    'Metal rings, grid beams, cutout cards and per-glyph text animation share the native effect pipelines and declarative animate API; no kit-private timers or browser runtime are used.', contentWidth, pageWidth, pageHeight, [
      section('cultg:metal', 'MetalButton',
        'Liquid-metal ring presets, shadcn-style variants and strength/paused controls. The ring is a native Plasma shader with a rounded mask; reflection targets and the outer glow overlay are documented deviations.',
        contentWidth, [
          row('cultg:metal:variants', contentWidth, [
            CultMetalButton.render({ key: 'cultg:metal:default', label: 'Continue', onClick: 'lab:cult:button:continue' }),
            CultMetalButton.render({ key: 'cultg:metal:outline', label: 'Outline', variant: 'outline', onClick: 'lab:cult:button:solid' }),
            CultMetalButton.render({ key: 'cultg:metal:secondary', label: 'Secondary', variant: 'secondary' }),
            CultMetalButton.render({ key: 'cultg:metal:ghost', label: 'Ghost', variant: 'ghost' }),
            CultMetalButton.render({ key: 'cultg:metal:destructive', label: 'Delete', variant: 'destructive' }),
          ], { gap: 12, lineGap: 12 }),
          row('cultg:metal:presets', contentWidth, [
            CultMetalButton.render({ key: 'cultg:metal:chromatic', label: 'Chromatic', preset: 'chromatic', variant: 'outline' }),
            CultMetalButton.render({ key: 'cultg:metal:silver', label: 'Silver', preset: 'silver', theme: 'dark', variant: 'outline' }),
            CultMetalButton.render({ key: 'cultg:metal:gold', label: 'Gold', preset: 'gold', theme: 'dark', variant: 'outline' }),
            CultMetalButton.render({ key: 'cultg:metal:light', label: 'Light ring', preset: 'chromatic', theme: 'light', variant: 'outline' }),
            CultMetalButton.render({ key: 'cultg:metal:paused', label: 'Paused', paused: true, variant: 'outline' }),
          ], { gap: 12, lineGap: 12 }),
          row('cultg:metal:icons', contentWidth, [
            CultMetalIconButton.render({ key: 'cultg:metal:icon-sparkles', icon: 'palette', onClick: 'lab:cult:button:continue' }),
            CultMetalIconButton.render({ key: 'cultg:metal:icon-zap', icon: 'repeat-1', variant: 'secondary' }),
            CultMetalIconButton.render({ key: 'cultg:metal:icon-wand', icon: 'layers', disableGlow: true, variant: 'outline' }),
          ], { gap: 12, lineGap: 12 }),
        ]),
      section('cultg:cutout', 'CutoutCard',
        'Label and pin cutouts use separate native concave corner fillets around rounded strips; the media scales on hover, content items rise in a stagger and the action reveals in reserved space.',
        contentWidth, [
          row('cultg:cutout:row', contentWidth, [
            CultCutoutCard.render({
              key: 'cultg:cutout:card', width: cutoutWidth, title: 'Alpine Adventures',
              description: 'Discover breathtaking mountain landscapes and experience the serenity of nature at its finest.',
              footer: 'Sarah Chen', footerMeta: '5 min read', insetLabel: 'Featured', pin: 'New',
              actionLabel: 'Read More', onClick: 'lab:cult:button:continue',
            }),
            CultCutoutCard.render({
              key: 'cultg:cutout:hovered', width: cutoutWidth, hovered: true,
              title: 'Hovered state', description: 'Controlled hover previews the scaled media and revealed action.',
              footer: 'Sarah Chen', footerMeta: '4 min read',
              insetLabel: 'Pinned', pin: 'New', actionLabel: 'Open', onClick: 'lab:cult:button:solid',
            }),
          ], { align: 'start', gap: 24, lineGap: 20 }),
        ]),
      section('cultg:compact', 'CompactCard',
        'Dense tile variant of CutoutCard for pickers and grids: a small media well, title/meta stack, optional cutout tag and selected ring/check badge. Demo thumbnails are neutral illustrations passed through the media slot.',
        contentWidth, [
          row('cultg:compact:row', contentWidth, [
            CultCompactCard.render({
              key: 'cultg:compact:ridge', title: 'Misty Ridge', meta: 'Landscape',
              tag: 'Neutral', onClick: 'lab:cult:compact:ridge',
            }),
            CultCompactCard.render({
              key: 'cultg:compact:dune', title: 'Dune Study', meta: 'Abstract',
              tag: 'Warm', media: compactDuneArt('cultg:compact:dune'), onClick: 'lab:cult:compact:dune',
            }),
            CultCompactCard.render({
              key: 'cultg:compact:coast', title: 'Quiet Coast', meta: 'Selected',
              tag: 'Pick', selected: true, media: compactCoastArt('cultg:compact:coast'),
              onClick: 'lab:cult:compact:coast',
            }),
            CultCompactCard.render({
              key: 'cultg:compact:locked', title: 'Locked Study', meta: 'Disabled',
              tag: 'Lock', disabled: true,
            }),
          ], { align: 'start', gap: 12, lineGap: 12 }),
        ]),
      section('cultg:grid', 'GridBeam',
        'Composed 5 x 4 data table and a 2 x 3 metric strip share natural content-driven height; only moving beams and intersection glow render over content, with no static divider strokes.',
        contentWidth, [
          row('cultg:grid:row', contentWidth, [
            CultGridBeam.render({
              key: 'cultg:grid:colorful', width: beamWidth, rows: 5, cols: 4,
              colorVariant: 'colorful', theme: 'dark', duration: 3.4, strength: 1, breathe: true,
              borderRadius: 12, padding: 0, children: [effectsTableGrid(data)],
            }),
            CultGridBeam.render({
              key: 'cultg:grid:ocean', width: stripWidth, rows: 2, cols: 3,
              colorVariant: 'ocean', theme: 'dark', duration: 4.2, strength: 0.85, breathe: false,
              borderRadius: 12, padding: 0, children: [effectsMetricsGrid()],
            }),
          ], { align: 'start', gap: 20, lineGap: 18 }),
        ]),
      section('cultg:text-animate', 'TextAnimate',
        'All eight source types animate per glyph (or per word for rollIn/whipIn) through the shared animate API; use Replay to restart every sample.',
        contentWidth, [
          ui.row({
            key: 'cultg:text-animate:toolbar', interactive: false, pointerEvents: 'none',
            style: {
              display: 'flex', flexDirection: 'row', alignItems: 'center', justifyContent: 'end',
              width: 'fill',
            },
          }, [effectsReplayButton()]),
          row('cultg:text-animate:grid', contentWidth, textSamples, { align: 'start', gap: 18, lineGap: 22 }),
        ]),
    ], FOOTER);
}

function renderForms(data, contentWidth, pageWidth, pageHeight) {
  const inputWidth = Math.min(420, contentWidth);
  const inputs = [
    galleryField(data, 'cult-name', {
      key: 'cultg:input:value', placeholder: 'Display name', leadingIcon: 'user', phase: 0.24,
    }),
    galleryField(data, 'cult-filter', {
      key: 'cultg:input:empty', placeholder: 'Search components', leadingIcon: 'search', phase: 0.5,
    }),
    galleryField(data, 'cult-invalid', {
      key: 'cultg:input:invalid', placeholder: 'Email', invalid: true, leadingIcon: 'user', phase: 0.74,
    }),
    { key: 'cultg:input:disabled', value: 'Locked value', disabled: true, phase: 0.36 },
  ];
  return pageShell('forms', 'Cult UI — Inputs & Fields',
    'HaloInput, HaloTextarea and HaloField share one 1px rim, frosted fill and concentric radius language for forms.',
    contentWidth, pageWidth, pageHeight, [
      section('cultg:inputs', 'HaloInput',
        'Single-line field shell with frosted rim, leading/trailing icon slots and invalid state.',
        contentWidth, [
          ui.column({
            key: 'cultg:inputs:list', interactive: false, pointerEvents: 'none',
            style: { display: 'flex', flexDirection: 'column', alignItems: 'stretch', gap: 16, width: 'fill' },
          }, inputs.map(input => CultHaloInput.render({ ...input, width: inputWidth }))),
        ]),
      section('cultg:textareas', 'HaloTextarea',
        'Multiline control with the same shell, 5.5rem minimum height, 16/24 Inter text and wrapping rows.',
        contentWidth, [
          ui.column({
            key: 'cultg:textareas:list', interactive: false, pointerEvents: 'none',
            style: { display: 'flex', flexDirection: 'column', alignItems: 'stretch', gap: 16, width: 'fill' },
          }, [
            CultHaloTextarea.render({
              ...galleryField(data, 'cult-notes', { key: 'cultg:textarea:value' }),
              width: inputWidth, rows: 4, placeholder: 'A few lines about you:',
            }),
            CultHaloTextarea.render({
              key: 'cultg:textarea:disabled', width: inputWidth, rows: 3, disabled: true,
              value: 'Locked notes', placeholder: 'Locked',
            }),
          ]),
        ]),
      section('cultg:fields', 'HaloField',
        'Label, control, helper text and validation error share one 8px/4px form rhythm.',
        contentWidth, [
          CultHaloField.render({
            key: 'cultg:field:email', width: inputWidth, label: 'Email',
            description: "We'll only use this for account updates.",
            error: 'Enter a valid email address.',
            control: CultHaloInput.render({
              ...galleryField(data, 'cult-email', { key: 'cultg:field:input' }),
              placeholder: 'you@example.com', leadingIcon: 'user', invalid: true, phase: 0.3,
            }),
          }),
        ]),
    ], FOOTER);
}

function renderColorPicker(data, contentWidth, pageWidth, pageHeight) {
  const color = typeof data.cultColor === 'string' ? data.cultColor : '#FF3B30';
  const fieldState = galleryFieldState(data, 'cult-color-input');
  const field = galleryField(data, 'cult-color-input');
  const draft = typeof fieldState.display === 'string' ? fieldState.display
    : typeof fieldState.value === 'string' ? fieldState.value : color;
  const open = data.cultColorOpen !== false;
  const picker = CultColorPicker.render({
    key: 'cultg:color-picker:open', color, open,
    inputValue: draft, inputFocused: field.focused, inputCaretOffset: field.caretOffset,
    inputSelectionStart: field.selectionStart, inputSelectionEnd: field.selectionEnd,
    inputScrollOffset: field.scrollOffset, inputCompositionStart: field.compositionStart,
    inputCompositionWidth: field.compositionWidth,
    onToggle: 'lab:cult:color:toggle', onChange: 'lab:cult:color:area',
    onHueChange: 'lab:cult:color:hue', onInputFocus: field.onClick,
    presetActionPrefix: 'lab:cult:color:preset:',
  });
  const closed = CultColorPicker.render({
    key: 'cultg:color-picker:closed', color: '#007AFF', inputValue: '#007AFF',
    open: false, onToggle: 'lab:cult:color:toggle',
  });
  return pageShell('color-picker', 'Cult UI - Color Picker',
    'ColorPicker ports the source trigger, saturation/lightness area, hue track, hex/HSL input, preview swatch and twelve presets on native controls.',
    contentWidth, pageWidth, pageHeight, [
      section('cultg:color-picker:demo', 'ColorPicker',
        'Open panel and closed trigger; the host owns open, draft, focus and pointer geometry through action props.',
        contentWidth, [
          row('cultg:color-picker:showcase', contentWidth, [picker, closed], { align: 'start', gap: 24, lineGap: 20 }),
        ]),
    ], FOOTER);
}

function renderSearch(data, contentWidth, pageWidth, pageHeight) {
  const searchWidth = Math.min(672, contentWidth);
  const loading = data.cultSearchLoading === true;
  const translucent = data.cultSearchTranslucent === true;
  const searchField = galleryField(data, 'cult-search');
  const value = searchField.value;
  return pageShell('search', 'Cult UI - Search',
    'HaloSearch combines the three Halo glow bands, a frosted or solid pill shell, a native blob-warp avatar, live editing and loading/clear trailing actions.',
    contentWidth, pageWidth, pageHeight, [
      section('cultg:search-demo', 'HaloSearch',
        'Press the field to edit with native focus and IME, run a 4.8 s mock search to see the spinner and loading copy, or toggle the frosted fill.',
        contentWidth, [
          CultHaloSearch.render({
            ...searchField,
            key: 'cultg:search:field', width: searchWidth,
            placeholder: 'Search docs, APIs, or ask a question:',
            loadingText: 'Searching:', isLoading: loading, blobTranslucent: translucent, phase: 0.3,
          }),
          row('cultg:search:buttons', contentWidth, [
            CultHaloButton.render({
              key: 'cultg:btn:search-run', label: 'Run search', width: 150,
              phase: 0.2, onClick: 'lab:cult:search:run',
            }),
            CultHaloButton.render({
              key: 'cultg:btn:search-fill', label: translucent ? 'Solid fill' : 'Frosted fill', width: 170,
              translucent: false, phase: 0.36, onClick: 'lab:cult:search:fill',
            }),
            CultHaloButton.render({
              key: 'cultg:btn:search-clear', label: 'Clear', width: 114, translucent: false,
              phase: 0.5, disabled: value.length === 0 && !loading, onClick: searchField.onClear,
            }),
          ], { gap: 12, lineGap: 12 }),
          label('cultg:search:hint',
            'The spinner and avatar run from the host phase; loading hides the typed value and clear cancels the search.',
            contentWidth, { size: 13, lineHeight: 20, color: MUTED, wrap: true, maxLines: 2 }),
        ]),
    ], FOOTER);
}

function renderDropzone(data, contentWidth, pageWidth, pageHeight) {
  const dropWidth = Math.min(672, contentWidth);
  const rowWidth = Math.min(560, contentWidth);
  const dragging = data.cultDropDragging === true;
  const success = data.cultDropSuccess === true;
  const files = success ? [
    { name: 'brief.pdf' }, { name: 'dashboard.xlsx' }, { name: 'launch-notes.md' },
  ] : [];
  return pageShell('dropzone', 'Cult UI — Dropzone',
    'HaloDropzone shares the HaloCard rim and frosted surface, with idle, dragging and success states plus file-type tiles; HaloUploadRow shows queued progress.',
    contentWidth, pageWidth, pageHeight, [
      section('cultg:dropzone-demo', 'HaloDropzone',
        'Click the zone or use the buttons to simulate files, drag emphasis or a clear. Success resets automatically after 2.4 s.',
        contentWidth, [
          CultHaloDropzone.render({
            key: 'cultg:dropzone', width: dropWidth, dragging, success, files,
            onClick: 'lab:cult:drop:files', phase: 0.24,
          }),
          row('cultg:dropzone:buttons', contentWidth, [
            CultHaloButton.render({
              key: 'cultg:btn:drop-pick', label: 'Simulate picker', width: 178,
              phase: 0.2, onClick: 'lab:cult:drop:files',
            }),
            CultHaloButton.render({
              key: 'cultg:btn:drop-drag', label: dragging ? 'Stop dragging' : 'Toggle drag', width: 168,
              translucent: false, phase: 0.36, onClick: 'lab:cult:drop:drag',
            }),
            CultHaloButton.render({
              key: 'cultg:btn:drop-clear', label: 'Clear', width: 112, translucent: false,
              phase: 0.5, onClick: 'lab:cult:drop:clear',
            }),
          ], { gap: 12, lineGap: 12 }),
          label('cultg:dropzone:note',
            'Native labels cannot accept OS file drops; the host supplies drag/picker actions and file metadata.',
            contentWidth, { size: 13, lineHeight: 20, color: MUTED, wrap: true, maxLines: 2 }),
        ]),
      section('cultg:uploads', 'HaloUploadRow',
        'Queued file row with 44px file tile, name and size, remove control, and a 6px progress bar; complete rows switch to the emerald fill.',
        contentWidth, [
          ui.column({
            key: 'cultg:uploads:list', interactive: false, pointerEvents: 'none',
            style: { display: 'flex', flexDirection: 'column', alignItems: 'stretch', gap: 12, width: 'fill' },
          }, [
            CultHaloUploadRow.render({
              key: 'cultg:upload:active', width: rowWidth,
              file: { name: 'launch-notes.md', sizeLabel: '42 KB' }, progress: 62,
              onRemove: 'lab:cult:drop:clear',
            }),
            CultHaloUploadRow.render({
              key: 'cultg:upload:done', width: rowWidth,
              file: { name: 'brief.pdf', sizeLabel: '1.8 MB' }, progress: 100, complete: true,
            }),
          ]),
        ]),
    ], FOOTER);
}

function renderSelection(data, contentWidth, pageWidth, pageHeight) {
  const segmentedWidth = Math.min(360, contentWidth);
  const toggleWidth = Math.min(300, contentWidth);
  const switchOn = data.cultSwitchOn !== false;
  const segment = typeof data.cultSegment === 'string' ? data.cultSegment : 'week';
  const toggle = typeof data.cultToggle === 'string' ? data.cultToggle : 'list';
  const switches = [
    labelledControl('cultg:switch:default', CultHaloSwitch.render({
      key: 'cultg:switch:notify', checked: switchOn, phase: 0.2,
      onClick: 'lab:cult:switch:notify',
    }), `Notifications ${switchOn ? 'on' : 'off'}`),
    labelledControl('cultg:switch:sm', CultHaloSwitch.render({
      key: 'cultg:switch:compact', size: 'sm', checked: true, phase: 0.36,
    }), 'Compact'),
    labelledControl('cultg:switch:solid-row', CultHaloSwitch.render({
      key: 'cultg:switch:solid', checked: true, translucent: false, phase: 0.52,
    }), 'Solid shell'),
    labelledControl('cultg:switch:disabled-row', CultHaloSwitch.render({
      key: 'cultg:switch:disabled', checked: false, disabled: true, phase: 0.68,
    }), 'Disabled'),
  ];
  const segmentActions = [
    { value: 'day', label: 'Day', onClick: 'lab:cult:segmented:day' },
    { value: 'week', label: 'Week', onClick: 'lab:cult:segmented:week' },
    { value: 'month', label: 'Month', onClick: 'lab:cult:segmented:month' },
  ];
  const toggleActions = [
    { value: 'list', label: 'List', onClick: 'lab:cult:toggle:list' },
    { value: 'grid', label: 'Grid', onClick: 'lab:cult:toggle:grid' },
    { value: 'board', label: 'Board', onClick: 'lab:cult:toggle:board' },
  ];
  return pageShell('selection', 'Cult UI — Selection',
    'HaloSwitch, HaloSegmented and HaloToggleGroup animate their thumbs with retained host-driven spring bounds and native shader tracks.',
    contentWidth, pageWidth, pageHeight, [
      section('cultg:switches', 'HaloSwitch',
        'Gradient track, radial underglow and 14px thumb (12px in the compact 34x18 track); checked transitions mix natively and slide.',
        contentWidth, [
          row('cultg:switches:row', contentWidth, switches, { gap: 22, lineGap: 14 }),
        ]),
      section('cultg:segments', 'HaloSegmented & HaloToggleGroup',
        'Single-select pill with a sliding thumb, frosted track and two native glow bands. Labels cross-fade while the thumb springs between slots.',
        contentWidth, [
          row('cultg:segments:row', contentWidth, [
            CultHaloSegmented.render({
              key: 'cultg:segmented:period', items: segmentActions, value: segment,
              width: segmentedWidth, phase: 0.18,
            }),
            CultHaloToggleGroup.render({
              key: 'cultg:toggle:view', items: toggleActions, value: toggle,
              width: toggleWidth, phase: 0.46,
            }),
            CultHaloSegmented.render({
              key: 'cultg:segmented:solid', items: toggleActions, value: 'grid',
              width: toggleWidth, translucent: false, phase: 0.72,
            }),
          ], { gap: 20, lineGap: 18 }),
        ]),
    ], FOOTER);
}

function renderDisplay(data, contentWidth, pageWidth, pageHeight) {
  const progressWidth = Math.min(420, contentWidth);
  const badgeCount = Number.isFinite(data.cultBadgeCount) ? Math.max(0, Math.round(data.cultBadgeCount)) : 3;
  const badges = [
    CultHaloBadge.render({
      key: 'cultg:badge:count', variant: 'secondary', tabularNums: true, label: String(badgeCount),
      phase: 0.2, onClick: 'lab:cult:badge:bump',
    }),
    CultHaloBadge.render({ key: 'cultg:badge:live', variant: 'outline', live: true, label: 'Live', phase: 0.32 }),
    CultHaloBadge.render({ key: 'cultg:badge:new', variant: 'default', label: 'New', phase: 0.44 }),
    CultHaloBadge.render({ key: 'cultg:badge:action', variant: 'destructive', label: 'Action', phase: 0.56 }),
    CultHaloBadge.render({ key: 'cultg:badge:single', variant: 'default', tabularNums: true, label: '7', phase: 0.68 }),
    CultHaloBadge.render({ key: 'cultg:badge:solid', variant: 'outline', translucent: false, label: 'Solid', phase: 0.8 }),
    CultHaloBadge.render({ key: 'cultg:badge:ghost', variant: 'ghost', layout: false, label: 'Static label' }),
  ];
  return pageShell('display', 'Cult UI — Badges & Progress',
    'HaloBadge rim blobs and live-dot pulse share the phase clock; HaloProgress animates its fill, indeterminate strip and track glow natively.',
    contentWidth, pageWidth, pageHeight, [
      section('cultg:badges', 'HaloBadge',
        'Chromed pills with rim blobs, tabular count sizing, a live pulse dot and minimal variants.',
        contentWidth, [
          row('cultg:badges:row', contentWidth, badges, { gap: 12, lineGap: 12 }),
        ]),
      section('cultg:progress', 'HaloProgress',
        'Determinate fill with gradient and optional value, or an indeterminate 40% strip. The top example advances from 0 to 100% over 6 s.',
        contentWidth, [
          ui.column({
            key: 'cultg:progress:list', interactive: false, pointerEvents: 'none',
            style: { display: 'flex', flexDirection: 'column', alignItems: 'stretch', gap: 18, width: 'fill' },
          }, [
            CultHaloProgress.render({
              key: 'cultg:progress:animated', width: progressWidth, label: 'Uploading', showValue: true,
              value: 0, phase: 0.24,
            }),
            row('cultg:progress:actions', contentWidth, [
              CultHaloButton.render({
                key: 'cultg:btn:reset-upload', label: 'Reset upload', width: 152, translucent: false,
                phase: 0.4, onClick: 'lab:cult:progress:reset',
              }),
            ]),
            CultHaloProgress.render({
              key: 'cultg:progress:determinate', width: progressWidth, label: 'Storage used', showValue: true,
              value: 62, phase: 0.36,
            }),
            CultHaloProgress.render({
              key: 'cultg:progress:indeterminate', width: progressWidth, value: null, phase: 0.48,
            }),
            CultHaloProgress.render({
              key: 'cultg:progress:solid', width: progressWidth, label: 'Solid track', showValue: true,
              value: 35, translucent: false, phase: 0.6,
            }),
          ]),
        ]),
    ], FOOTER);
}

const NOTICE_SAMPLES = Object.freeze([
  Object.freeze({
    title: 'Saved to workspace',
    description: 'Your changes are synced. You can continue editing or invite collaborators from the share menu.',
    alert: false,
  }),
  Object.freeze({
    title: 'Copied to clipboard',
    description: 'The snippet is ready to paste wherever you need it.',
    alert: false,
  }),
  Object.freeze({
    title: 'Connection lost',
    description: 'We will retry automatically. Check your network if this message persists.',
    alert: true,
  }),
]);

function renderOverlays(data, contentWidth, pageWidth, pageHeight) {
  const noticeWidth = Math.min(384, contentWidth);
  const visible = data.cultNoticeVisible !== false;
  const sampleIndex = Number.isInteger(data.cultNoticeSample)
    ? ((data.cultNoticeSample % NOTICE_SAMPLES.length) + NOTICE_SAMPLES.length) % NOTICE_SAMPLES.length : 0;
  const sample = NOTICE_SAMPLES[sampleIndex];
  const slideFrom = data.cultNoticeSlideFrom === 'top' ? 'top' : 'bottom';
  const noticeWrap = ui.panel({
    key: 'cultg:notice:wrap', interactive: false, pointerEvents: 'none',
    style: { position: 'relative', width: noticeWidth, height: 150 },
    children: visible ? [CultHaloNotification.render({
      key: 'cultg:notice:primary', width: noticeWidth,
      rim: sample.alert ? 'destructive' : 'default',
      title: sample.title, description: sample.description,
      onDismiss: 'lab:cult:notice:hide', phase: 0.26,
    })] : [],
  });
  return pageShell('overlays', 'Cult UI - Notifications & Toasts',
    'HaloToast follows the Sonner bottom-right stack: push different rim characters, collapse to the front toast, expand the whole stack on hover, and pause auto-dismiss while hovered.',
    contentWidth, pageWidth, pageHeight, [
      section('cultg:toasts', 'HaloToast stack',
        'Push toasts of different character. Up to four stack in the bottom-right corner; exit lasts 200 ms, auto-dismiss is 4 s (paused while hovered), and the close control dismisses an individual toast.',
        contentWidth, [
          row('cultg:toasts:buttons', contentWidth, [
            CultHaloButton.render({
              key: 'cultg:btn:toast-default', label: 'Push toast (default rim)', width: 270,
              phase: 0.2, onClick: 'lab:cult:toast:default',
            }),
            CultHaloButton.render({
              key: 'cultg:btn:toast-close', label: 'Push toast (with close)', width: 270,
              phase: 0.34, onClick: 'lab:cult:toast:close',
            }),
            CultHaloButton.render({
              key: 'cultg:btn:toast-success', label: 'Success rim', width: 156, rim: 'success',
              phase: 0.48, onClick: 'lab:cult:toast:success',
            }),
            CultHaloButton.render({
              key: 'cultg:btn:toast-error', label: 'Error rim', width: 156, rim: 'destructive',
              phase: 0.62, onClick: 'lab:cult:toast:error',
            }),
            CultHaloButton.render({
              key: 'cultg:btn:toast-clear', label: 'Clear all', width: 132, translucent: false,
              phase: 0.76, onClick: 'lab:cult:toast:clear',
            }),
          ], { gap: 12, lineGap: 12 }),
          label('cultg:toasts:hint',
            'Collapsed: older toast headers peek above the front toast. Hover the stack to fan it out; move away to collapse.',
            contentWidth, { size: 13, lineHeight: 20, color: MUTED, wrap: true, maxLines: 2 }),
        ]),
      section('cultg:notifications', 'HaloNotification local',
        'A local slide-and-fade notification with slide-from direction, show/hide, next sample and dismiss; the host animates enter/exit on the retained card.',
        contentWidth, [
          noticeWrap,
          row('cultg:notifications:buttons', contentWidth, [
            CultHaloButton.render({
              key: 'cultg:btn:notice-slide', label: `Slide from: ${slideFrom}`, width: 218,
              translucent: false, phase: 0.24, onClick: 'lab:cult:notice:slide-toggle',
            }),
            CultHaloButton.render({
              key: 'cultg:btn:notice-show', label: 'Show', width: 104, phase: 0.36,
              onClick: 'lab:cult:notice:show',
            }),
            CultHaloButton.render({
              key: 'cultg:btn:notice-hide', label: 'Hide', width: 104, translucent: false,
              phase: 0.48, onClick: 'lab:cult:notice:hide',
            }),
            CultHaloButton.render({
              key: 'cultg:btn:notice-next', label: 'Next message', width: 158,
              phase: 0.6, onClick: 'lab:cult:notice:next',
            }),
          ], { gap: 12, lineGap: 12 }),
        ]),
    ], FOOTER);
}

function renderNavigation(data, contentWidth, pageWidth, pageHeight) {
  const tabWidth = Math.min(420, contentWidth);
  const selected = typeof data.cultTab === 'string' ? data.cultTab : 'overview';
  const items = [
    { value: 'overview', label: 'Overview', onClick: 'lab:cult:tab:overview' },
    { value: 'activity', label: 'Activity', onClick: 'lab:cult:tab:activity' },
    { value: 'settings', label: 'Settings', onClick: 'lab:cult:tab:settings' },
  ];
  const panelContent = selected === 'activity'
    ? 'Recent API volume, seat counts and workspace events for the current billing period.'
    : selected === 'settings'
      ? 'Workspace name, retention window and notification preferences.'
      : 'Project summary, health metrics and rollouts for the current workspace.';
  return pageShell('navigation', 'Cult UI — Tabs',
    'HaloTabs provides gradient-indicator underline and frosted pill variants. Both indicators retarget with a native 300 ms ease-out slide.',
    contentWidth, pageWidth, pageHeight, [
      section('cultg:tabs-underline', 'Underline tabs',
        '24px tab gaps, 36px triggers, 2px gradient indicator with a moving left/width transition and full-width content panel.',
        contentWidth, [
          CultHaloTabs.render({
            key: 'cultg:tabs:main', variant: 'underline', width: tabWidth,
            items, value: selected, content: panelContent,
          }),
        ]),
      section('cultg:tabs-pill', 'Pill tabs',
        'Frosted pill track with a sliding gradient thumb, hairline ring and bottom glow, matching the card rim palette.',
        contentWidth, [
          CultHaloTabs.render({
            key: 'cultg:tabs:pill', variant: 'pill', width: tabWidth,
            items, value: selected, content: panelContent,
          }),
        ]),
    ], FOOTER);
}

export function renderCultGallery(data, width, page) {
  const pageWidth = Math.max(320, width);
  const contentWidth = Math.max(240, pageWidth - 56);
  const activePage = CULT_GALLERY_PAGES.includes(page) ? page : CULT_GALLERY_PAGES[0];
  const pageHeight = pageHeightFor(activePage, contentWidth);
  let detail;
  if (activePage === 'controls') {
    detail = renderControls(data, contentWidth, pageWidth, pageHeight);
  } else if (activePage === 'effects') {
    detail = renderEffects(data, contentWidth, pageWidth, pageHeight);
  } else if (activePage === 'forms') {
    detail = renderForms(data, contentWidth, pageWidth, pageHeight);
  } else if (activePage === 'color-picker') {
    detail = renderColorPicker(data, contentWidth, pageWidth, pageHeight);
  } else if (activePage === 'search') {
    detail = renderSearch(data, contentWidth, pageWidth, pageHeight);
  } else if (activePage === 'dropzone') {
    detail = renderDropzone(data, contentWidth, pageWidth, pageHeight);
  } else if (activePage === 'selection') {
    detail = renderSelection(data, contentWidth, pageWidth, pageHeight);
  } else if (activePage === 'display') {
    detail = renderDisplay(data, contentWidth, pageWidth, pageHeight);
  } else if (activePage === 'overlays') {
    detail = renderOverlays(data, contentWidth, pageWidth, pageHeight);
  } else if (activePage === 'navigation') {
    detail = renderNavigation(data, contentWidth, pageWidth, pageHeight);
  } else {
    detail = renderActions(data, contentWidth, pageWidth, pageHeight);
  }
  return [detail];
}

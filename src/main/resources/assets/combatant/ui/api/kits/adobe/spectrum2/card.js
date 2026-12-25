/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractSurfaceComponent } from '../../common/abstract.js';

/* Spectrum 2-inspired implementation; not Adobe source code. */
import { ui } from '../../../ui.js';
import { column, row, text as baseText } from '../../common/base.js';
import { SpectrumFoundation } from './foundation.js';

/**
 * Content card composed from a passive surface and native column flow. The
 * metadata row is the only source of title/description wrapping; state layers
 * remain owner-driven by the host.
 */
export class SpectrumCard extends AbstractSurfaceComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:card'), p = SpectrumFoundation.colors(props.colors);
    const w = Math.max(200, ui.num(props.width, 320)), h = Math.max(148, ui.num(props.height, 182));
    const selected = !!props.selected, disabled = !!props.disabled;
    const variant = ui.str(props.variant, 'primary');
    const fill = variant === 'quiet' ? '#00000000' : variant === 'secondary' ? p.surface : p.raised;
    const title = ui.str(props.title, 'Card title');
    const description = ui.str(props.description, '');
    const warning = props.status === 'warning';
    const content = column({
      key: `${key}:content`,
      style: { width: 'fill', height: 'fill', paddingLeft: 18, paddingRight: 18,
        paddingTop: 16, paddingBottom: 14, gap: 8, alignItems: 'stretch', justifyContent: 'start' },
    }, [
      baseText(`${key}:title`, title, { size: 19, strong: true, color: p.text,
        style: { flexShrink: 0 } }),
      baseText(`${key}:description`, description, { size: 15, color: p.muted, wrap: true,
        maxLines: 2, style: { flexGrow: 1, minHeight: 0 } }),
      ui.shape({ key: `${key}:divider`, shape: 'rect', interactive: false, pointerEvents: 'none',
        style: { width: 'fill', height: 1, flexShrink: 0 }, fill: p.border }),
      row({ key: `${key}:footer`, style: { width: 'fill', height: 26, gap: 8,
        alignItems: 'center', justifyContent: 'start' } }, [
        ui.shape({ key: `${key}:status-dot`, shape: 'circle', interactive: false, pointerEvents: 'none',
          style: { width: 9, height: 9, flexShrink: 0 },
          fill: warning ? '#FFF6B44D' : '#FF4CAF82' }),
        baseText(`${key}:status`, warning ? 'Needs review' : 'Published', {
          size: 14, color: p.muted, style: { flexGrow: 1, minWidth: 0 },
        }),
      ]),
    ]);
    const children = [
      ui.shape({ key: `${key}:surface`, shape: 'box', radius: 12, fill, stroke: p.border,
        strokeWidth: 1, interactive: false, pointerEvents: 'none', stateSource: 'parent',
        strokeReactive: { base: p.border, mix: p.accent, mixTerms: { selected: 1 } } }),
      ui.shape({ key: `${key}:state`, shape: 'box', radius: 12, fill: '#00000000', interactive: false,
        pointerEvents: 'none', stateSource: 'parent',
        fillReactive: { base: p.text, alphaBase: 0,
          alphaTerms: disabled ? {} : { hover: .045, press: .065 } } }),
      content,
    ];
    // Position the background layers without participating in the card's flow.
    const layered = children.map((node, i) => i < 2
      ? { ...node, style: ui.absolute(0, 0, w, h) } : node);
    return ui.button({
      key, style: { width: w, height: h, cursor: SpectrumFoundation.cursor(disabled) },
      stateValues: { selected, disabled },
      stateMotions: { selected: { durationMs: 150, easing: 'ease-out-cubic' },
        focusVisible: { durationMs: 110, easing: 'ease-out-cubic' },
        hover: { durationMs: 110, easing: 'ease-out-cubic' },
        press: { durationMs: 90, easing: 'ease-out-cubic' } },
      ...(disabled || typeof props.onClick !== 'string' || !props.onClick.trim()
        ? {} : { onClick: props.onClick }),
      interactive: true, children: layered,
    });
  }
}

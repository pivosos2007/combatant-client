/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { color } from './paint.js';
import { range } from './range.js';
import { control } from './control.js';
import { settingControl } from './setting-control.js';
import { settings } from './settings.js';

const CHANNELS = new Set(['hue', 'alpha', 'area']);

function flag(value, name) {
  if (typeof value !== 'boolean') throw new TypeError(name + ' must be boolean.');
  return value;
}

/** One resolved color projection for hue, alpha and SV area. No retained hue or color draft. */
function project(value, hueHint) {
  if (!Number.isInteger(value) || value < -0x80000000 || value > 0x7fffffff) {
    throw new TypeError('Color control value must be a signed Java ARGB int.');
  }
  if (!Number.isFinite(hueHint)) throw new TypeError('Color control requires a finite host hue hint.');
  const hex = color.fromArgb(value);
  const hsva = color.toHsv(hex, hueHint);
  return Object.freeze({ hex, ...hsva, alphaByte: color.alphaByte(hex),
    opaque: color.withAlphaByte(hex, 255), transparent: color.withAlphaByte(hex, 0),
    hueColor: color.fromHsv(hsva.hue, 100, 100),
    hueFraction: hsva.hue / 360, alphaFraction: hsva.alpha / 100,
    areaX: hsva.saturation / 100, areaY: 1 - hsva.brightness / 100 });
}

/** Complete semantic fallback proposal from local coordinates. Preserve unaffected
 * channels byte-exactly and never replace the independent rainbow flag with an animated sample.
 * Hue/alpha accept an axis and orientation; SV always increases saturation rightward and
 * brightness upward. The caller supplies the achromatic hue hint; nothing is retained here. */
function pointerProposal(snapshot, channel, hueHint, geometry, axis = 'x', reverse = false) {
  if (!orientation(channel, hueHint, axis, reverse) || !channelAvailable(snapshot, channel)) return null;
  const {argb, rainbow} = snapshot;
  const fraction = range.pointerFraction(geometry, axis, reverse);
  if (fraction === null) return null;
  if (channel === 'alpha') {
    return {argb: (Math.round(fraction * 255) << 24) | (argb & 0x00ffffff), rainbow};
  }
  const hsv = color.toHsv(color.fromArgb(argb), hueHint);
  let rgb;
  if (channel === 'hue') {
    rgb = color.hsvToRgb(fraction * 360, hsv.saturation, hsv.brightness);
  } else {
    const brightness = range.pointerFraction(geometry, 'y', true);
    if (brightness === null) return null;
    rgb = color.hsvToRgb(hsv.hue, fraction * 100, brightness * 100);
  }
  return {argb: (argb & 0xff000000) | (rgb[0] << 16) | (rgb[1] << 8) | rgb[2], rainbow};
}

// A revoked target must not commit an older accepted preview. The shared
// router still owns callback correlation, phases and the final-preview fence.
function routeDrag(props, kind, available, propose) {
  const event = props?.event;
  if (typeof event?.action !== 'string' || event.action.includes(':')) return null;
  if (!available) {
    if (event.type === 'dragBegin') return null;
    if (event.type === 'dragEnd') return settingControl.cancelEdit(props);
  }
  return settingControl.dragComposite(props, kind, available ? propose : () => null);
}

function orientation(channel, hueHint, axis, reverse) {
  return CHANNELS.has(channel) && Number.isFinite(hueHint) &&
    (axis === 'x' || axis === 'y') && typeof reverse === 'boolean' &&
    (channel !== 'area' || (axis === 'x' && !reverse));
}

function channelAvailable(snapshot, channel) {
  return snapshot != null && typeof snapshot === 'object' && !Array.isArray(snapshot) &&
    Number.isInteger(snapshot.argb) && snapshot.argb >= -0x80000000 && snapshot.argb <= 0x7fffffff &&
    typeof snapshot.rainbow === 'boolean' && typeof snapshot.supportsAlpha === 'boolean' &&
    (snapshot.supportsAlpha || (channel !== 'alpha' && (snapshot.argb >>> 24) === 255));
}

/** Route one fixed native color channel from the authoritative callback. No
 * repeated quantization of a previous preview; unaffected channels use committed data. */
function drag(props, channel, hueHint, axis = 'x', reverse = false) {
  const available = orientation(channel, hueHint, axis, reverse) &&
    channelAvailable(props?.committed, channel) && channelAvailable(props?.display, channel);
  return routeDrag(props, 'color', available, current =>
    pointerProposal(current.committed, channel, hueHint, current.event, axis, reverse));
}

function findStop(snapshot, id) {
  if (typeof id !== 'string' || id.length === 0 || id.length > 64 ||
      !Array.isArray(snapshot?.stops) || snapshot.stops.length > 256) return null;
  return snapshot.stops.find(stop => stop?.id === id) ?? null;
}

function stopColor(snapshot, stop) {
  return stop === null ? null : {argb: stop.argb, rainbow: stop.rainbow, supportsAlpha: snapshot.supportsAlpha};
}

/** Match the fixed stop ID and channel of the native DRAG declaration. Lower
 * a full replacement through gradientProposal; never edit a rendered stop index. */
function dragStop(props, stopId, channel, hueHint, axis = 'x', reverse = false) {
  const committed = props?.committed, display = props?.display;
  const source = stopColor(committed, findStop(committed, stopId));
  const shown = stopColor(display, findStop(display, stopId));
  const available = orientation(channel, hueHint, axis, reverse) &&
    channelAvailable(source, channel) && channelAvailable(shown, channel);
  return routeDrag(props, 'gradient', available, current => {
    const proposal = pointerProposal(source, channel, hueHint, current.event, axis, reverse);
    return proposal === null ? null : settings.gradientProposal(current.committed,
      {type: 'recolor', id: stopId, color: proposal});
  });
}

/** A stop's position is a unit fraction. Endpoint coverage, stable stop IDs
 * and equal-position ordering are validated by the existing gradient proposal. */
function dragStopPosition(props, stopId, axis = 'x', reverse = false) {
  const available = (axis === 'x' || axis === 'y') && typeof reverse === 'boolean' &&
    findStop(props?.committed, stopId) !== null && findStop(props?.display, stopId) !== null;
  return routeDrag(props, 'gradient', available, current => {
    const position = range.pointerFraction(current.event, axis, reverse);
    return position === null ? null : settings.gradientProposal(current.committed,
      {type: 'move', id: stopId, position});
  });
}

/**
 * One native BUTTON activation owner with passive kit decoration. The channel is supplied
 * by the host; keep a stable key per logical channel. Activation is not a value change,
 * and no pointer gesture, edit session or color binding is invented here.
 */
function define(id, definition) {
  if (definition === null || typeof definition !== 'object' || Array.isArray(definition)) {
    throw new TypeError('Color control definition must be an object.');
  }
  for (const key of Object.keys(definition)) {
    if (key !== 'motions' && key !== 'present') throw new TypeError('Unknown color control field: ' + key);
  }
  const { motions, present } = definition;
  if (typeof present !== 'function') throw new TypeError('Color control requires a presentation.');
  const Button = control.defineButton(id, 'action', {
    motions, present: (props, scope) => present(props, project(props.value, props.hueHint), scope),
  });
  return function colorPresentation(props) {
    if (props === null || typeof props !== 'object' || Array.isArray(props)) {
      throw new TypeError('Color control props must be an object.');
    }
    if (!CHANNELS.has(props.channel)) throw new TypeError('Unknown color control channel.');
    const supportsAlpha = flag(props.supportsAlpha, 'supportsAlpha');
    const disabled = props.disabled === undefined ? false : flag(props.disabled, 'disabled');
    const readOnly = props.readOnly === undefined ? false : flag(props.readOnly, 'readOnly');
    if (props.onSecondaryClick !== undefined || props.onAuxiliaryClick !== undefined) {
      throw new TypeError('Color control owns only its primary activation.');
    }
    return Button({ ...props, readOnly, disabled: disabled || readOnly || (props.channel === 'alpha' && !supportsAlpha) });
  };
}

export const colorControl = Object.freeze({ project, pointerProposal, define, drag, dragStop, dragStopPosition });

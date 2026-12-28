/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { color } from '../../../paint.js';

// Existing presentation accepts out-of-range channel coordinates. Keep that policy
// at this boundary; the shared value contract itself rejects invalid channels.
export const clampColor = (value, min, max) => color.clamp(Number.isFinite(value) ? value : min, min, max);
const finiteHue = value => Number.isFinite(value) ? value : 0;
export function hsvToRgb(h, s, v) {
  return color.hsvToRgb(finiteHue(h), clampColor(s, 0, 100), clampColor(v, 0, 100));
}
export function rgbHex(r, g, b) {
  return color.fromRgb(clampColor(r, 0, 255), clampColor(g, 0, 255), clampColor(b, 0, 255));
}
export function hsvHex(h, s, v) {
  return opacityHex(h, s, v, 100);
}
export function opacityHex(h, s, v, alpha) {
  return color.fromHsv(finiteHue(h), clampColor(s, 0, 100), clampColor(v, 0, 100), clampColor(alpha, 0, 100));
}
export function colorHandle(key,x,y,fill,p,large=false){
  const d=large?28:20;
  return [
    ui.shape({key:`${key}:shadow`,shape:'circle',style:ui.absolute(x-d/2-2,y-d/2-2,d+4,d+4),
      fill:'#A0000000',interactive:false}),
    ui.shape({key:`${key}:outline`,shape:'circle',style:ui.absolute(x-d/2,y-d/2,d,d),
      fill,stroke:'#FFFFFFFF',strokeWidth:3,interactive:false}),
    ui.shape({key:`${key}:inner`,shape:'circle',style:ui.absolute(x-d/2+3,y-d/2+3,d-6,d-6),
      fill:'#00000000',stroke:'#AA000000',strokeWidth:1,interactive:false})
  ];
}

/** Config text can be an incomplete draft. White is the existing presentation fallback. */
export function argbToHsv(value) {
  if (typeof value !== 'string') return color.toHsv('#FFFFFFFF');
  let hex;
  if (value.startsWith('#')) hex = value;
  else if (value.length > 1 && value.charCodeAt(0) === 48 && (value.charCodeAt(1) | 32) === 120) hex = '#' + value.slice(2);
  else hex = '#' + value;
  try {
    return color.toHsv(hex);
  } catch (error) {
    if (!(error instanceof TypeError)) throw error;
    return color.toHsv('#FFFFFFFF');
  }
}

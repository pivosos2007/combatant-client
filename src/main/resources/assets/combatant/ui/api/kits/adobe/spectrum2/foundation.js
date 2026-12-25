/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/* Spectrum 2-inspired implementation; not Adobe source code. */
// TODO: Replace independent absolute-layout helpers and hardcoded control tokens with shared layout, semantic tokens and style contracts; retain Spectrum-specific presentation helpers only.
const HEX8_PATTERN = /^#[0-9a-fA-F]{8}$/;
const HEX_DIGITS = '0123456789abcdef';
const EMPTY_EXTRA = Object.freeze({});

export class SpectrumFoundation {
  static CURSOR_UNSUPPORTED = 'cursor-unsupported';
  static cursor(disabled,enabled='cursor-pointer') {
    return disabled ? SpectrumFoundation.CURSOR_UNSUPPORTED : enabled;
  }
  static dark = Object.freeze({
    // sRGB, 8-bit per channel. Accent blue 800/900/1000 is from Spectrum design-data dark palette.
    background:'#FF1D1D1D', surface:'#FF292929', raised:'#FF333333',
    field:'#FF242424', border:'#FF737373', muted:'#FFB9B9B9', text:'#FFF4F4F4',
    accent:'#FF4069FD', accentHover:'#FF5681FF', accentPress:'#FF6995FE',
    onAccent:'#FFFFFFFF', danger:'#FFF8796E', disabled:'#FF818181',
    control:'#FFD4D4D4', controlMuted:'#FFB0B0B0', disabledSurface:'#FF505050',
    selected:'#FF394A79', focus:'#FF8BAEFF',
  });
  static colors(overrides=undefined) {
    return overrides===undefined?{...SpectrumFoundation.dark}:{...SpectrumFoundation.dark,...overrides};
  }
  static withOpacity(hex,opacity) {
    if(typeof hex!=='string'||!HEX8_PATTERN.test(hex)) return hex;
    const c1=hex.charCodeAt(1),c2=hex.charCodeAt(2);
    const channel=(c1<=57?c1-48:(c1|32)-87)*16+(c2<=57?c2-48:(c2|32)-87);
    const a=Math.max(0,Math.min(255,Math.round(channel*Math.max(0,Math.min(1,opacity)))));
    const alpha=Number.isInteger(a)?HEX_DIGITS[a>>4]+HEX_DIGITS[a&15]:a.toString(16).padStart(2,'0');
    return '#'+alpha+hex.slice(3);
  }
  static size = Object.freeze({small:32,medium:40,large:48,extraLarge:56});
  static rect(key,x,y,w,h,radius,fill,stroke,strokeWidth=0,extra=undefined) {
    const base={key,x,y,w,h,radius,fill,stroke,strokeWidth,interactive:false};
    return ui.roundedRect(extra===undefined?base:{...base,...extra});
  }
  static text(key,value,x,y,w,h,opts={}) {
    const sz=ui.num(opts.size,16), textStyle=opts.wrap
      ? {whiteSpace:'normal',overflowWrap:'break-word',maxLines:ui.num(opts.maxLines,3)}
      : opts.ellipsis ? {whiteSpace:'nowrap',textOverflow:'ellipsis',maxLines:1} : null;
    const nodeProps={key,text:String(value??''),color:opts.color||SpectrumFoundation.dark.text,
      verticalAlign:opts.wrap?'top':'center',interactive:false};
    if(textStyle) nodeProps.style=ui.style(textStyle);
    if(opts.colorReactive){nodeProps.colorReactive=opts.colorReactive;nodeProps.stateSource='parent';}
    nodeProps.class=ui.abs(x,y,w,h,`font-${opts.strong?'SourceSans3-semibold':'SourceSans3'} font-size-${ui.fmt(sz)} line-height-${ui.fmt(sz+6)} text-align-${opts.align||'left'}`);
    return ui.text(nodeProps);
  }
  static surface(key,w,h,children) {
    return ui.stack({key,class:ui.abs(0,0,w,h),children});
  }
}

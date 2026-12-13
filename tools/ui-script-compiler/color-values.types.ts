/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { color, paint, type UiResolvedColor, type UiHsva, type UiRgb, type UiRgba, type UiLinearFill } from '../../src/main/resources/assets/combatant/ui/api/paint.js';

const input: UiResolvedColor = '#00123456';
const hsva: UiHsva = color.toHsv(input, 120);
const rgb: UiRgb = color.hsvToRgb(hsva.hue, hsva.saturation, hsva.brightness);
const rgba: UiRgba = color.toRgba(input);
const fromRgb: UiResolvedColor = color.fromRgb(...rgba);
const fromHsv: UiResolvedColor = color.fromHsv(hsva.hue, hsva.saturation, hsva.brightness, hsva.alpha);
const fill: UiLinearFill = paint.linear(color.withAlphaByte(fromRgb, 0), fromHsv);
void [rgb, fill, color.wrapHue(360), color.clamp(2, 0, 1)];
// @ts-expect-error String coercion is not part of the canonical contract.
color.fromHsv('120', 100, 100);
// @ts-expect-error Packed integers are decoded separately via fromArgb.
color.toHsv(0xff000000);
// @ts-expect-error RGB channels are numeric.
color.fromRgb(0, 0, false);
// @ts-expect-error Native alpha-first color inputs are strings with a # prefix.
color.toRgba('AABBCCDD');
// @ts-expect-error RGBA has four fields, not three.
const wrongTuple: UiRgb = rgba;
void wrongTuple;

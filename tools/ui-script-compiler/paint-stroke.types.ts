/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { paint, type UiLinearStroke, type UiCornerStroke, type UiFillPaint, type UiStrokePaint } from '../../src/main/resources/assets/combatant/ui/api/paint.js';
const linear: UiLinearStroke = paint.stroke(paint.linear('#00000000','#FFFFFFFF',45));
const solid: UiCornerStroke = paint.stroke(paint.solid('#abcdef'));
const corners: UiCornerStroke = paint.stroke(paint.corners('#000000','#FFFFFF','#FF0000','#00FF00'));
function outline(fill: UiFillPaint): UiStrokePaint { return paint.stroke(fill); }
void [linear,solid,corners,outline];
// @ts-expect-error Not a complete fill fragment.
paint.stroke({startColor:'#000000'});
// @ts-expect-error Numeric packed color is not a fill fragment.
paint.stroke(0xff000000);
// @ts-expect-error Already a stroke fragment.
paint.stroke(linear);

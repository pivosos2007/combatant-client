/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { paint, type UiLinearStroke, type UiCornerStroke, type UiFillPaint, type UiStrokePaint, type UiSolidFill, type UiLinearFill, type UiSolidTextPaint, type UiLinearTextPaint, type UiTextPaint } from '../../src/main/resources/assets/combatant/ui/api/paint.js';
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

const solidText: UiSolidTextPaint = paint.text(paint.solid('#abcdef'));
const linearText: UiLinearTextPaint = paint.text(paint.linear('#80123456','#00000000',45));
function textPaint(fill: UiSolidFill | UiLinearFill): UiTextPaint { return paint.text(fill); }
const gradient: true = linearText.textGradient;
const plain: false = solidText.textGradient;
void [solidText,linearText,textPaint,gradient,plain];
// @ts-expect-error Corner gradients have no native text lowering.
paint.text(paint.corners('#000000','#FFFFFF','#FF0000','#00FF00'));
// @ts-expect-error Stroke output is not fill input.
paint.text(linear);
// @ts-expect-error A partial fill is invalid.
paint.text({startColor:'#FFFFFF'});
// @ts-expect-error Text paint is immutable.
linearText.gradientAngle = 90;

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

/** Presence bits for optional properties read on the per-frame paint and input paths. */
public final class UiPropBits {
    private UiPropBits() { }

    public static final long RUNTIME_OPACITY = 1L;
    public static final long OPACITY_REACTIVE = 1L << 1;
    public static final long PAINT_TRANSLATE = 1L << 2;
    public static final long PAINT_SCALE = 1L << 3;
    public static final long TRANSLATE_TO = 1L << 4;
    public static final long SCALE_TO = 1L << 5;
    public static final long FILL = 1L << 6;
    public static final long STROKE = 1L << 7;
    public static final long FILL_REACTIVE = 1L << 8;
    public static final long STROKE_REACTIVE = 1L << 9;
    public static final long COLOR = 1L << 10;
    public static final long COLOR_REACTIVE = 1L << 11;
    public static final long START_COLOR = 1L << 12;
    public static final long END_COLOR = 1L << 13;
    public static final long STROKE_START_COLOR = 1L << 14;
    public static final long STROKE_END_COLOR = 1L << 15;
    public static final long FILL_CORNERS = 1L << 16;
    public static final long STROKE_CORNERS = 1L << 17;
    public static final long COORDINATE_SPACE = 1L << 18;
    public static final long VECTOR_RECT = 1L << 19;
    public static final long MATERIAL = 1L << 20;
    public static final long LIQUID_GLASS = 1L << 21;
    public static final long BLUR = 1L << 22;
    public static final long STRUCTURE_MODE = 1L << 23;
    public static final long RENDER_SIZE = 1L << 24;
    public static final long CUT = 1L << 25;
    public static final long MORPH_TO = 1L << 26;
    public static final long STATE_VALUES = 1L << 27;
    public static final long STATE_MOTIONS = 1L << 28;
    public static final long STATE_SOURCE = 1L << 29;
    public static final long TEXT_MORPH = 1L << 30;
    public static final long TEXT_BACKEND = 1L << 31;
    public static final long TEXT_OFFSET = 1L << 32;
    public static final long MARQUEE = 1L << 33;
    public static final long TEXT_FADE = 1L << 34;
    public static final long TEXT_GLOW = 1L << 35;
    public static final long TEXT_GRADIENT = 1L << 36;
    public static final long TEXT_EFFECT = 1L << 37;
    public static final long TEXT_ANCHOR = 1L << 38;
    public static final long INTERACTIVE = 1L << 39;
    public static final long POINTER_EVENTS = 1L << 40;
    public static final long GLASS_PARAMS = 1L << 41;
    public static final long SHAPE_PARAMS = 1L << 42;
    public static final long TEXT_VERTICAL = 1L << 43;
    public static final long BOX_EDGES = 1L << 44;
    public static final long MATERIAL_MODE = 1L << 45;
    public static final long MATERIAL_RIPPLE = 1L << 46;
    public static final long RENDER_RADIUS = 1L << 47;
    public static final long RENDER_BLUR = 1L << 48;
    public static final long BLUR_MASK = 1L << 49;
    public static final long BACKGROUND_PAINT = 1L << 50;
    public static final long BORDER_PAINT = 1L << 51;
    public static final long IMAGE_PLACEMENT = 1L << 52;
    public static final long IMAGE_POSITION = 1L << 53;
    public static final long TINT_REACTIVE = 1L << 54;
    public static final long IMAGE_GRADIENT = 1L << 55;
    public static final long GLOW_COLOR_REACTIVE = 1L << 56;
    public static final long RIPPLE_COLOR_REACTIVE = 1L << 57;
    public static final long SHADOW_COLOR_REACTIVE = 1L << 58;
    public static final long EMPHASIZED_REACTIVE = 1L << 59;
    public static final long ANIMATION = 1L << 60;

    /** Global bit for a property key, or zero when the key is outside the tracked set. */
    public static long maskOf(String key) {
        if (key == null) return 0L;
        return switch (key) {
            case "runtimeOpacity" -> RUNTIME_OPACITY;
            case "opacityReactive" -> OPACITY_REACTIVE;
            case "paintTranslateX", "paintTranslateY" -> PAINT_TRANSLATE;
            case "paintScale" -> PAINT_SCALE;
            case "translateXTo", "translateYTo" -> TRANSLATE_TO;
            case "scaleTo" -> SCALE_TO;
            case "fill" -> FILL;
            case "stroke" -> STROKE;
            case "fillReactive" -> FILL_REACTIVE;
            case "strokeReactive" -> STROKE_REACTIVE;
            case "color" -> COLOR;
            case "colorReactive" -> COLOR_REACTIVE;
            case "startColor" -> START_COLOR;
            case "endColor" -> END_COLOR;
            case "strokeStartColor" -> STROKE_START_COLOR;
            case "strokeEndColor" -> STROKE_END_COLOR;
            case "topLeftColor", "topRightColor", "bottomRightColor", "bottomLeftColor",
                 "cTopLeft", "cTopRight", "cBottomRight", "cBottomLeft" -> FILL_CORNERS;
            case "strokeTopLeftColor", "strokeTopRightColor", "strokeBottomRightColor", "strokeBottomLeftColor" ->
                    STROKE_CORNERS;
            case "coordinateSpace" -> COORDINATE_SPACE;
            case "vectorX", "vectorY", "vectorWidth", "vectorHeight" -> VECTOR_RECT;
            case "material" -> MATERIAL;
            case "materialMode" -> MATERIAL_MODE;
            case "liquidGlass" -> LIQUID_GLASS;
            case "blur" -> BLUR;
            case "structureMode" -> STRUCTURE_MODE;
            case "renderWidth", "renderHeight" -> RENDER_SIZE;
            case "cut", "chamfer" -> CUT;
            case "cornerMorphTo", "strokeWidthMorphTo" -> MORPH_TO;
            case "stateValues" -> STATE_VALUES;
            case "stateMotions" -> STATE_MOTIONS;
            case "stateSource" -> STATE_SOURCE;
            case "fontSizeMorphTo", "textMorphOffsetY" -> TEXT_MORPH;
            case "textBackend", "backend" -> TEXT_BACKEND;
            case "textOffsetX", "textOffsetY" -> TEXT_OFFSET;
            case "verticalAlign" -> TEXT_VERTICAL;
            case "materialRippleSurface" -> MATERIAL_RIPPLE;
            case "renderRadius" -> RENDER_RADIUS;
            case "renderBlurAlpha" -> RENDER_BLUR;
            case "blurMask", "backdropBlur" -> BLUR_MASK;
            case "backgroundPaint", "backgroundMaterial" -> BACKGROUND_PAINT;
            case "borderPaint" -> BORDER_PAINT;
            case "texturePlacement", "textureCoverage" -> IMAGE_PLACEMENT;
            case "renderX", "renderY" -> IMAGE_POSITION;
            case "tintReactive" -> TINT_REACTIVE;
            case "gradientEnabled" -> IMAGE_GRADIENT;
            case "textGlowColorReactive" -> GLOW_COLOR_REACTIVE;
            case "rippleColorReactive" -> RIPPLE_COLOR_REACTIVE;
            case "shadowColorReactive" -> SHADOW_COLOR_REACTIVE;
            case "emphasizedReactive" -> EMPHASIZED_REACTIVE;
            case "animation" -> ANIMATION;
            case "runtimeMarquee" -> MARQUEE;
            case "textFade", "marqueeFadeWidth", "fadeLeft", "fadeRight" -> TEXT_FADE;
            case "textGlowWidth", "textGlowStrength", "textGlowColor" -> TEXT_GLOW;
            case "textGradient", "gradientStartColor", "gradientEndColor" -> TEXT_GRADIENT;
            case "textEffect", "textEffectSpeed", "textEffectPhase" -> TEXT_EFFECT;
            case "textAnchor", "verticalAnchor" -> TEXT_ANCHOR;
            case "interactive" -> INTERACTIVE;
            case "pointerEvents" -> POINTER_EVENTS;
            case "glassTint", "glassAlpha", "glassRefraction", "glassThemeBlend", "glassTintStrength",
                 "glassBlurScale", "blurAlpha", "blurQuality", "blurBrightness" -> GLASS_PARAMS;
            case "profile", "power", "exponent", "preset" -> SHAPE_PARAMS;
            case "corners", "edges", "cornerTL", "cornerTopLeft", "cornerTR", "cornerTopRight",
                 "cornerBR", "cornerBottomRight", "cornerBL", "cornerBottomLeft",
                 "edgeTop", "topEdge", "edgeRight", "rightEdge", "edgeBottom", "bottomEdge",
                 "edgeLeft", "leftEdge" -> BOX_EDGES;
            default -> 0L;
        };
    }
}

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.style;

import combatant.client.render.engine.text.TextRole;
import combatant.client.render.engine.renderer.ui.runtime.render.UiBlendSpec;
import combatant.client.render.engine.text.FontInfo;

import java.util.Locale;

// TODO: Support composable layout/appearance modifiers with predictable precedence and inheritance. Keep control behavior independent of presentation
public final class UiStyle {
    public static final UiStyle DEFAULT = builder().build();

    private final Float width;
    private final Float height;
    private final Float minWidth;
    private final Float minHeight;
    private final Float maxWidth;
    private final Float maxHeight;
    private final float paddingLeft;
    private final float paddingTop;
    private final float paddingRight;
    private final float paddingBottom;
    private final float marginLeft;
    private final float marginTop;
    private final float marginRight;
    private final float marginBottom;
    private final float gap;
    private final Float lineGap;
    private final float grow;
    private final float shrink;
    private final UiFlexBasis flexBasis;
    private final UiFlexWrap flexWrap;
    private final UiAlign alignSelf;
    private final UiAlignContent alignContent;
    private final UiRelativeSizing relativeSizing;
    private final float aspectRatio;
    private final byte sizingPolicies;
    private final UiGridTemplate grid;
    private final UiGridPlacement gridPlacement;
    private final UiDisplay display;
    private final UiFlexDirection flexDirection;
    private final boolean absolute;
    private final Float offsetX;
    private final Float offsetY;
    private final Float offsetRight;
    private final Float offsetBottom;
    private final UiAlign align;
    private final UiJustify justify;
    private final UiOverflow overflow;
    private final float radius;
    private final Integer backgroundColor;
    private final Integer strokeColor;
    private final float strokeWidth;
    private final Integer shadowColor;
    private final float shadowBlur;
    private final float shadowInnerAlpha;
    private final boolean blur;
    private final boolean liquidGlass;
    private final byte boxPaintFlags;
    private final boolean clip;
    private final boolean marquee;
    private final float blurQuality;
    private final float blurBrightness;
    private final float blurAlpha;
    private final Integer textColor;
    private final FontInfo font;
    private final TextRole fontRole;
    private final float fontSize;
    private final Float lineHeight;
    private final boolean textShadow;
    private final String textEffect;
    private final int textEffectSpeed;
    private final String textBackend;
    private final float maxTextWidth;
    private final boolean ellipsis;
    private final String whiteSpace;
    private final String overflowWrap;
    private final int maxLines;
    private final String textOverflow;
    private final String textAlign;
    private final String cursor;
    private final UiBlendSpec blend;
    private final float opacity;
    private final boolean layer;
    private final int zIndex;
    private final UiLayerClip layerClip;
    private final float translateX;
    private final float translateY;
    private final float scale;
    private final UiTransformOrigin transformOriginX;
    private final UiTransformOrigin transformOriginY;

    /** Inclusive authored z-order limit for layer siblings. */
    public static final int MIN_Z_INDEX = -100_000;
    /** Inclusive authored z-order limit for layer siblings. */
    public static final int MAX_Z_INDEX = 100_000;

    private UiStyle(Builder builder) {
        this.width = builder.width;
        this.height = builder.height;
        this.minWidth = builder.minWidth;
        this.minHeight = builder.minHeight;
        this.maxWidth = builder.maxWidth;
        this.maxHeight = builder.maxHeight;
        this.paddingLeft = builder.paddingLeft;
        this.paddingTop = builder.paddingTop;
        this.paddingRight = builder.paddingRight;
        this.paddingBottom = builder.paddingBottom;
        this.marginLeft = builder.marginLeft;
        this.marginTop = builder.marginTop;
        this.marginRight = builder.marginRight;
        this.marginBottom = builder.marginBottom;
        this.gap = builder.gap;
        this.lineGap = builder.lineGap;
        this.grow = builder.grow;
        this.shrink = builder.shrink;
        this.flexBasis = builder.flexBasis;
        this.flexWrap = builder.flexWrap;
        this.alignSelf = builder.alignSelf;
        this.alignContent = builder.alignContent;
        this.relativeSizing = builder.relativeSizing;
        this.aspectRatio = builder.aspectRatio;
        this.sizingPolicies = builder.sizingPolicies;
        this.grid = builder.grid;
        this.gridPlacement = builder.gridPlacement;
        this.display = builder.display;
        this.flexDirection = builder.flexDirection;
        this.absolute = builder.absolute;
        this.offsetX = builder.offsetX;
        this.offsetY = builder.offsetY;
        this.offsetRight = builder.offsetRight;
        this.offsetBottom = builder.offsetBottom;
        this.align = builder.align;
        this.justify = builder.justify;
        this.overflow = builder.overflow;
        this.radius = builder.radius;
        this.backgroundColor = builder.backgroundColor;
        this.strokeColor = builder.strokeColor;
        this.strokeWidth = builder.strokeWidth;
        this.shadowColor = builder.shadowColor;
        this.shadowBlur = builder.shadowBlur;
        this.shadowInnerAlpha = builder.shadowInnerAlpha;
        this.blur = builder.blur;
        this.liquidGlass = builder.liquidGlass;
        this.boxPaintFlags = (byte) ((builder.backgroundColor != null ? 1 : 0)
                | (builder.strokeColor != null && builder.strokeWidth > 0.0f ? 2 : 0)
                | (builder.shadowColor != null && builder.shadowBlur > 0.0f ? 4 : 0)
                | (builder.blur ? 8 : 0)
                | (builder.liquidGlass ? 16 : 0));
        this.clip = builder.clip;
        this.marquee = builder.marquee;
        this.blurQuality = builder.blurQuality;
        this.blurBrightness = builder.blurBrightness;
        this.blurAlpha = builder.blurAlpha;
        this.textColor = builder.textColor;
        this.font = builder.font;
        this.fontRole = builder.fontRole;
        this.fontSize = builder.fontSize;
        this.lineHeight = builder.lineHeight;
        this.textShadow = builder.textShadow;
        this.textEffect = builder.textEffect;
        this.textEffectSpeed = builder.textEffectSpeed;
        this.textBackend = builder.textBackend;
        this.maxTextWidth = builder.maxTextWidth;
        this.ellipsis = builder.ellipsis;
        this.whiteSpace = builder.whiteSpace;
        this.overflowWrap = builder.overflowWrap;
        this.maxLines = builder.maxLines;
        this.textOverflow = builder.textOverflow;
        this.textAlign = builder.textAlign;
        this.cursor = builder.cursor;
        this.blend = builder.blend;
        this.opacity = builder.opacity;
        this.layer = builder.layer;
        this.zIndex = builder.zIndex;
        this.layerClip = builder.layerClip;
        this.translateX = builder.translateX;
        this.translateY = builder.translateY;
        this.scale = builder.scale;
        this.transformOriginX = builder.transformOriginX;
        this.transformOriginY = builder.transformOriginY;
    }

    private static float clamp(float value, Float min, Float max) {
        float out = value;
        if (min != null) out = Math.max(out, min);
        if (max != null) out = Math.min(out, max);
        return out;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static Builder builder(UiStyle base) {
        return new Builder(base != null ? base : DEFAULT);
    }

    public Float width() {
        return width;
    }

    public Float height() {
        return height;
    }

    public Float minWidth() {
        return minWidth;
    }

    public Float minHeight() {
        return minHeight;
    }

    public Float maxWidth() {
        return maxWidth;
    }

    public Float maxHeight() {
        return maxHeight;
    }

    public float paddingLeft() {
        return paddingLeft;
    }

    public float paddingTop() {
        return paddingTop;
    }

    public float paddingRight() {
        return paddingRight;
    }

    public float paddingBottom() {
        return paddingBottom;
    }

    public float paddingX() {
        return paddingLeft + paddingRight;
    }

    public float paddingY() {
        return paddingTop + paddingBottom;
    }

    public float marginLeft() {
        return marginLeft;
    }

    public float marginTop() {
        return marginTop;
    }

    public float marginRight() {
        return marginRight;
    }

    public float marginBottom() {
        return marginBottom;
    }

    public float marginX() {
        return marginLeft + marginRight;
    }

    public float marginY() {
        return marginTop + marginBottom;
    }

    public float gap() {
        return gap;
    }

    /** Cross-axis spacing between wrap lines; falls back to the main-axis gap when unset. */
    public float lineGap() {
        return lineGap != null ? lineGap : gap;
    }

    public float grow() {
        return grow;
    }

    /** Main-axis shrink weight, defaulting to zero (no shrink). */
    public float shrink() {
        return shrink;
    }

    public UiFlexBasis flexBasis() { return flexBasis; }

    public UiFlexWrap flexWrap() { return flexWrap; }

    /** Per-item cross-axis override; null inherits the container's alignment. */
    public UiAlign alignSelf() { return alignSelf; }

    public UiAlignContent alignContent() { return alignContent; }

    public UiRelativeSizing relativeSizing() { return relativeSizing; }

    /** Preferred border-box width divided by height; zero disables the constraint. */
    public float aspectRatio() { return aspectRatio; }

    public UiSizingPolicy widthPolicy() { return UiSizingPolicy.decode(sizingPolicies & 3); }
    public UiSizingPolicy heightPolicy() { return UiSizingPolicy.decode((sizingPolicies >>> 2) & 3); }

    /** A non-null template selects grid flow for ordinary containers. */
    public UiGridTemplate grid() { return grid; }

    public UiGridPlacement gridPlacement() { return gridPlacement; }

    public UiDisplay display() {
        return display;
    }

    public UiFlexDirection flexDirection() {
        return flexDirection;
    }

    public boolean absolute() {
        return absolute;
    }

    public Float offsetX() {
        return offsetX;
    }

    public Float offsetY() {
        return offsetY;
    }

    public Float offsetRight() {
        return offsetRight;
    }

    public Float offsetBottom() {
        return offsetBottom;
    }

    public UiAlign align() {
        return align;
    }

    public UiJustify justify() {
        return justify;
    }

    public UiOverflow overflow() {
        return overflow;
    }

    public float radius() {
        return radius;
    }

    public Integer backgroundColor() {
        return backgroundColor;
    }

    public Integer strokeColor() {
        return strokeColor;
    }

    public float strokeWidth() {
        return strokeWidth;
    }

    public Integer shadowColor() {
        return shadowColor;
    }

    public float shadowBlur() {
        return shadowBlur;
    }

    public float shadowInnerAlpha() {
        return shadowInnerAlpha;
    }

    public boolean blur() {
        return blur;
    }

    public boolean liquidGlass() {
        return liquidGlass;
    }

    /** Bitmask of box surface paint inputs: background, stroke, shadow, blur and liquid glass. */
    public int boxPaintFlags() {
        return boxPaintFlags;
    }

    public boolean clip() {
        return clip;
    }

    public boolean marquee() {
        return marquee;
    }

    public float blurQuality() {
        return blurQuality;
    }

    public float blurBrightness() {
        return blurBrightness;
    }

    public float blurAlpha() {
        return blurAlpha;
    }

    public Integer textColor() {
        return textColor;
    }

    public FontInfo font() {
        return font;
    }

    public TextRole fontRole() {
        return fontRole;
    }

    /** Authored font size in logical UI units, matching width/height/padding units. */
    public float fontSize() {
        return fontSize;
    }

    /**
     * @deprecated Backend compatibility only. UI code should author {@link #fontSize()} instead.
     */
    @Deprecated(forRemoval = false)
    public float textScale() {
        return UiUnits.fontScale(fontSize);
    }

    /** Optional authored line-box height in logical UI units. */
    public Float lineHeight() {
        return lineHeight;
    }

    public boolean textShadow() {
        return textShadow;
    }

    public String textEffect() {
        return textEffect;
    }

    public int textEffectSpeed() {
        return textEffectSpeed;
    }

    public String textBackend() {
        return textBackend;
    }

    public float maxTextWidth() {
        return maxTextWidth;
    }

    public boolean ellipsis() {
        return ellipsis;
    }

    public String whiteSpace() {
        return whiteSpace;
    }

    public String overflowWrap() {
        return overflowWrap;
    }

    public int maxLines() {
        return maxLines;
    }

    public String textOverflow() {
        return textOverflow;
    }

    public boolean wrapsText() {
        return "normal".equals(whiteSpace) || "pre-wrap".equals(whiteSpace);
    }

    public boolean ellipsizesText() {
        return ellipsis || "ellipsis".equals(textOverflow);
    }

    public String textAlign() {
        return textAlign;
    }

    public String cursor() {
        return cursor;
    }

    public UiBlendSpec blend() {
        return blend;
    }

    public float opacity() {
        return opacity;
    }

    /** Whether this node establishes an isolated retained paint layer (stacking context). */
    public boolean layer() {
        return layer;
    }

    /**
     * Authored paint and hit order among siblings when {@link #layer()} is true.
     * Higher values paint later (in front); ties preserve tree order.
     */
    public int zIndex() {
        return zIndex;
    }

    /** Analytic contour clipping this layer and its subtree, never using a stencil attachment. */
    public UiLayerClip layerClip() {
        return layerClip;
    }

    /** Paint-only horizontal translation in logical UI units. */
    public float translateX() {
        return translateX;
    }

    /** Paint-only vertical translation in logical UI units. */
    public float translateY() {
        return translateY;
    }

    /** Positive uniform paint-only scale about the node transform origin. */
    public float scale() {
        return scale;
    }

    /** Horizontal transform origin resolved against the node's logical bounds. */
    public UiTransformOrigin transformOriginX() {
        return transformOriginX;
    }

    /** Vertical transform origin resolved against the node's logical bounds. */
    public UiTransformOrigin transformOriginY() {
        return transformOriginY;
    }

    public float resolveWidth(float fallback) {
        return clamp(width != null ? width : fallback, minWidth, maxWidth);
    }

    public float resolveHeight(float fallback) {
        return clamp(height != null ? height : fallback, minHeight, maxHeight);
    }

    public boolean hasDefiniteWidth(boolean parentDefinite) {
        return width != null || (parentDefinite && (!Float.isNaN(relativeSizing.width()) || widthPolicy() == UiSizingPolicy.FILL));
    }

    public boolean hasDefiniteHeight(boolean parentDefinite) {
        return height != null || (parentDefinite && (!Float.isNaN(relativeSizing.height()) || heightPolicy() == UiSizingPolicy.FILL));
    }

    /** Resolve against the parent's inner viewport, not a margin-adjusted proposal or flex allocation. */
    public float resolveWidth(float fallback, float parentWidth, boolean parentDefinite) {
        if (parentDefinite && widthPolicy() == UiSizingPolicy.FILL) {
            fallback = fill(parentWidth, marginX(), absolute ? offsetX : null, absolute ? offsetRight : null);
        }
        if (relativeSizing == UiRelativeSizing.NONE || !parentDefinite) return resolveWidth(fallback);
        return resolveAxis(fallback, width, minWidth, maxWidth, relativeSizing.width(),
                relativeSizing.minWidth(), relativeSizing.maxWidth(), parentWidth);
    }

    public float resolveHeight(float fallback, float parentHeight, boolean parentDefinite) {
        if (parentDefinite && heightPolicy() == UiSizingPolicy.FILL) {
            fallback = fill(parentHeight, marginY(), absolute ? offsetY : null, absolute ? offsetBottom : null);
        }
        if (relativeSizing == UiRelativeSizing.NONE || !parentDefinite) return resolveHeight(fallback);
        return resolveAxis(fallback, height, minHeight, maxHeight, relativeSizing.height(),
                relativeSizing.minHeight(), relativeSizing.maxHeight(), parentHeight);
    }

    private static float fill(float reference, float margin, Float start, Float end) {
        double value = (double) reference - margin - (start != null ? start : 0.0f) - (end != null ? end : 0.0f);
        if (!Float.isFinite(reference) || reference < 0.0f || !Double.isFinite(value) || value > Float.MAX_VALUE) {
            throw new IllegalArgumentException("Invalid fill size");
        }
        return (float) Math.max(0.0, value);
    }

    private static float resolveAxis(float fallback, Float fixed, Float min, Float max,
                                     float fraction, float minFraction, float maxFraction, float reference) {
        float value = fixed != null ? fixed : UiRelativeSizing.resolve(fraction, reference, true, fallback);
        float lower = min != null ? min : UiRelativeSizing.resolve(minFraction, reference, true, Float.NEGATIVE_INFINITY);
        float upper = max != null ? max : UiRelativeSizing.resolve(maxFraction, reference, true, Float.POSITIVE_INFINITY);
        return Math.min(Math.max(value, lower), upper);
    }

    public static final class Builder {
        private Float width;
        private Float height;
        private Float minWidth;
        private Float minHeight;
        private Float maxWidth;
        private Float maxHeight;
        private float paddingLeft;
        private float paddingTop;
        private float paddingRight;
        private float paddingBottom;
        private float marginLeft;
        private float marginTop;
        private float marginRight;
        private float marginBottom;
        private float gap;
        private Float lineGap;
        private float grow;
        private float shrink;
        private UiFlexBasis flexBasis = UiFlexBasis.AUTO;
        private UiFlexWrap flexWrap = UiFlexWrap.NOWRAP;
        private UiAlign alignSelf;
        private UiAlignContent alignContent = UiAlignContent.START;
        private UiRelativeSizing relativeSizing = UiRelativeSizing.NONE;
        private float aspectRatio;
        private byte sizingPolicies;
        private UiGridTemplate grid;
        private UiGridPlacement gridPlacement = UiGridPlacement.AUTO;
        private UiDisplay display;
        private UiFlexDirection flexDirection;
        private boolean absolute;
        private Float offsetX;
        private Float offsetY;
        private Float offsetRight;
        private Float offsetBottom;
        private UiAlign align = UiAlign.START;
        private UiJustify justify = UiJustify.START;
        private UiOverflow overflow = UiOverflow.VISIBLE;
        private float radius;
        private Integer backgroundColor;
        private Integer strokeColor;
        private float strokeWidth = 1.0f;
        private Integer shadowColor;
        private float shadowBlur = 10.0f;
        private float shadowInnerAlpha = 0.18f;
        private boolean blur;
        private boolean liquidGlass;
        private boolean clip;
        private boolean marquee;
        private float blurQuality = 8.0f;
        private float blurBrightness = 1.0f;
        private float blurAlpha = 0.35f;
        private Integer textColor = 0xFFFFFFFF;
        private FontInfo font = new FontInfo(null);
        private TextRole fontRole;
        private float fontSize = UiUnits.FONT_REFERENCE_SIZE;
        private Float lineHeight;
        private boolean textShadow;
        private String textEffect = "";
        private int textEffectSpeed = 18;
        private String textBackend = "auto";
        private float maxTextWidth;
        private boolean ellipsis;
        private String whiteSpace = "nowrap";
        private String overflowWrap = "normal";
        private int maxLines;
        private String textOverflow = "clip";
        private String textAlign = "left";
        private String cursor = "";
        private UiBlendSpec blend = UiBlendSpec.TRANSLUCENT;
        private float opacity = 1.0f;
        private boolean layer;
        private int zIndex;
        private UiLayerClip layerClip = UiLayerClip.NONE;
        private float translateX;
        private float translateY;
        private float scale = 1.0f;
        private UiTransformOrigin transformOriginX = UiTransformOrigin.CENTER;
        private UiTransformOrigin transformOriginY = UiTransformOrigin.CENTER;

        private Builder() {
        }

        private Builder(UiStyle base) {
            this.width = base.width;
            this.height = base.height;
            this.minWidth = base.minWidth;
            this.minHeight = base.minHeight;
            this.maxWidth = base.maxWidth;
            this.maxHeight = base.maxHeight;
            this.paddingLeft = base.paddingLeft;
            this.paddingTop = base.paddingTop;
            this.paddingRight = base.paddingRight;
            this.paddingBottom = base.paddingBottom;
            this.marginLeft = base.marginLeft;
            this.marginTop = base.marginTop;
            this.marginRight = base.marginRight;
            this.marginBottom = base.marginBottom;
            this.gap = base.gap;
            this.lineGap = base.lineGap;
            this.grow = base.grow;
            this.shrink = base.shrink;
            this.flexBasis = base.flexBasis;
            this.flexWrap = base.flexWrap;
            this.alignSelf = base.alignSelf;
            this.alignContent = base.alignContent;
            this.relativeSizing = base.relativeSizing;
            this.aspectRatio = base.aspectRatio;
            this.sizingPolicies = base.sizingPolicies;
            this.grid = base.grid;
            this.gridPlacement = base.gridPlacement;
            this.display = base.display;
            this.flexDirection = base.flexDirection;
            this.absolute = base.absolute;
            this.offsetX = base.offsetX;
            this.offsetY = base.offsetY;
            this.offsetRight = base.offsetRight;
            this.offsetBottom = base.offsetBottom;
            this.align = base.align;
            this.justify = base.justify;
            this.overflow = base.overflow;
            this.radius = base.radius;
            this.backgroundColor = base.backgroundColor;
            this.strokeColor = base.strokeColor;
            this.strokeWidth = base.strokeWidth;
            this.shadowColor = base.shadowColor;
            this.shadowBlur = base.shadowBlur;
            this.shadowInnerAlpha = base.shadowInnerAlpha;
            this.blur = base.blur;
            this.liquidGlass = base.liquidGlass;
            this.clip = base.clip;
            this.marquee = base.marquee;
            this.blurQuality = base.blurQuality;
            this.blurBrightness = base.blurBrightness;
            this.blurAlpha = base.blurAlpha;
            this.textColor = base.textColor;
            this.font = base.font;
            this.fontRole = base.fontRole;
            this.fontSize = base.fontSize;
            this.lineHeight = base.lineHeight;
            this.textShadow = base.textShadow;
            this.textEffect = base.textEffect;
            this.textEffectSpeed = base.textEffectSpeed;
            this.textBackend = base.textBackend;
            this.maxTextWidth = base.maxTextWidth;
            this.ellipsis = base.ellipsis;
            this.whiteSpace = base.whiteSpace;
            this.overflowWrap = base.overflowWrap;
            this.maxLines = base.maxLines;
            this.textOverflow = base.textOverflow;
            this.textAlign = base.textAlign;
            this.cursor = base.cursor;
            this.blend = base.blend;
            this.opacity = base.opacity;
            this.layer = base.layer;
            this.zIndex = base.zIndex;
            this.layerClip = base.layerClip;
            this.translateX = base.translateX;
            this.translateY = base.translateY;
            this.scale = base.scale;
            this.transformOriginX = base.transformOriginX;
            this.transformOriginY = base.transformOriginY;
        }

        public Builder width(float width) {
            this.width = width;
            sizingPolicies &= ~3;
            return this;
        }

        public Builder height(float height) {
            this.height = height;
            sizingPolicies &= ~(3 << 2);
            return this;
        }

        public Builder minWidth(float minWidth) {
            this.minWidth = minWidth;
            return this;
        }

        public Builder minHeight(float minHeight) {
            this.minHeight = minHeight;
            return this;
        }

        public Builder maxWidth(float maxWidth) {
            this.maxWidth = maxWidth;
            return this;
        }

        public Builder maxHeight(float maxHeight) {
            this.maxHeight = maxHeight;
            return this;
        }

        public Builder padding(float padding) {
            return padding(padding, padding, padding, padding);
        }

        public Builder padding(float horizontal, float vertical) {
            return padding(horizontal, vertical, horizontal, vertical);
        }

        public Builder padding(float left, float top, float right, float bottom) {
            this.paddingLeft = left;
            this.paddingTop = top;
            this.paddingRight = right;
            this.paddingBottom = bottom;
            return this;
        }

        public Builder paddingLeft(float paddingLeft) {
            this.paddingLeft = paddingLeft;
            return this;
        }

        public Builder paddingTop(float paddingTop) {
            this.paddingTop = paddingTop;
            return this;
        }

        public Builder paddingRight(float paddingRight) {
            this.paddingRight = paddingRight;
            return this;
        }

        public Builder paddingBottom(float paddingBottom) {
            this.paddingBottom = paddingBottom;
            return this;
        }

        public Builder margin(float margin) {
            return margin(margin, margin, margin, margin);
        }

        public Builder margin(float horizontal, float vertical) {
            return margin(horizontal, vertical, horizontal, vertical);
        }

        public Builder margin(float left, float top, float right, float bottom) {
            this.marginLeft = left;
            this.marginTop = top;
            this.marginRight = right;
            this.marginBottom = bottom;
            return this;
        }

        public Builder marginLeft(float marginLeft) {
            this.marginLeft = marginLeft;
            return this;
        }

        public Builder marginTop(float marginTop) {
            this.marginTop = marginTop;
            return this;
        }

        public Builder marginRight(float marginRight) {
            this.marginRight = marginRight;
            return this;
        }

        public Builder marginBottom(float marginBottom) {
            this.marginBottom = marginBottom;
            return this;
        }

        public Builder gap(float gap) {
            if (!Float.isFinite(gap) || gap < 0.0f)
                throw new IllegalArgumentException("Invalid flex gap");
            this.gap = gap == 0.0f ? 0.0f : gap;
            return this;
        }

        public Builder lineGap(float lineGap) {
            if (!Float.isFinite(lineGap) || lineGap < 0.0f)
                throw new IllegalArgumentException("Invalid flex line gap");
            this.lineGap = lineGap == 0.0f ? 0.0f : lineGap;
            return this;
        }

        public Builder flexWrap(UiFlexWrap flexWrap) {
            this.flexWrap = flexWrap != null ? flexWrap : UiFlexWrap.NOWRAP;
            return this;
        }

        public Builder alignSelf(UiAlign alignSelf) {
            this.alignSelf = alignSelf;
            return this;
        }

        public Builder alignContent(UiAlignContent alignContent) {
            this.alignContent = alignContent != null ? alignContent : UiAlignContent.START;
            return this;
        }

        public Builder grow(float grow) {
            this.grow = Math.max(0.0f, grow);
            return this;
        }

        public Builder shrink(float shrink) {
            this.shrink = Math.max(0.0f, shrink);
            return this;
        }

        /** Applies only authored dimensions; a replacement clears the corresponding alternate unit. */
        Builder inlineDimensions(UiInlineDimensions dimensions) {
            var w = dimensions.width();
            var h = dimensions.height();
            var minW = dimensions.minWidth();
            var minH = dimensions.minHeight();
            var maxW = dimensions.maxWidth();
            var maxH = dimensions.maxHeight();
            if (w != null) {
                width = w.logical();
                sizingPolicies = (byte) ((sizingPolicies & ~3) | w.policy().code());
            }
            if (h != null) {
                height = h.logical();
                sizingPolicies = (byte) ((sizingPolicies & ~(3 << 2)) | (h.policy().code() << 2));
            }
            if (minW != null) minWidth = minW.logical();
            if (minH != null) minHeight = minH.logical();
            if (maxW != null) maxWidth = maxW.logical();
            if (maxH != null) maxHeight = maxH.logical();
            if (w != null || h != null || minW != null || minH != null || maxW != null || maxH != null) {
                UiRelativeSizing merged = new UiRelativeSizing(
                        UiInlineDimensions.fraction(w, relativeSizing.width()),
                        UiInlineDimensions.fraction(h, relativeSizing.height()),
                        UiInlineDimensions.fraction(minW, relativeSizing.minWidth()),
                        UiInlineDimensions.fraction(minH, relativeSizing.minHeight()),
                        UiInlineDimensions.fraction(maxW, relativeSizing.maxWidth()),
                        UiInlineDimensions.fraction(maxH, relativeSizing.maxHeight()));
                if (!merged.equals(relativeSizing)) {
                    relativeSizing = merged.equals(UiRelativeSizing.NONE) ? UiRelativeSizing.NONE : merged;
                }
            }
            if (dimensions.aspectRatio() != null) aspectRatio(dimensions.aspectRatio());
            return this;
        }

        /** Replaces relative fields; specified fractions supersede earlier logical fields. */
        public Builder relativeSizing(UiRelativeSizing sizing) {
            this.relativeSizing = java.util.Objects.requireNonNull(sizing);
            if (!Float.isNaN(sizing.width())) { width = null; sizingPolicies &= ~3; }
            if (!Float.isNaN(sizing.height())) { height = null; sizingPolicies &= ~(3 << 2); }
            if (!Float.isNaN(sizing.minWidth())) minWidth = null;
            if (!Float.isNaN(sizing.minHeight())) minHeight = null;
            if (!Float.isNaN(sizing.maxWidth())) maxWidth = null;
            if (!Float.isNaN(sizing.maxHeight())) maxHeight = null;
            return this;
        }

        /** Replaces the authored width; bounds and the other axis are retained. */
        public Builder widthPolicy(UiSizingPolicy policy) {
            int code = java.util.Objects.requireNonNull(policy).code();
            width = null;
            if (!Float.isNaN(relativeSizing.width())) {
                relativeSizing = new UiRelativeSizing(UiRelativeSizing.UNSET, relativeSizing.height(),
                        relativeSizing.minWidth(), relativeSizing.minHeight(), relativeSizing.maxWidth(), relativeSizing.maxHeight());
            }
            sizingPolicies = (byte) ((sizingPolicies & ~3) | code);
            return this;
        }

        /** Replaces the authored height; bounds and the other axis are retained. */
        public Builder heightPolicy(UiSizingPolicy policy) {
            int code = java.util.Objects.requireNonNull(policy).code();
            height = null;
            if (!Float.isNaN(relativeSizing.height())) {
                relativeSizing = new UiRelativeSizing(relativeSizing.width(), UiRelativeSizing.UNSET,
                        relativeSizing.minWidth(), relativeSizing.minHeight(), relativeSizing.maxWidth(), relativeSizing.maxHeight());
            }
            sizingPolicies = (byte) ((sizingPolicies & ~(3 << 2)) | (code << 2));
            return this;
        }

        public Builder aspectRatio(float ratio) {
            if (!Float.isFinite(ratio) || ratio < 0.0f) throw new IllegalArgumentException("Invalid aspect ratio");
            this.aspectRatio = ratio == 0.0f ? 0.0f : ratio;
            return this;
        }

        public Builder flexBasis(UiFlexBasis basis) {
            this.flexBasis = java.util.Objects.requireNonNull(basis);
            return this;
        }

        public Builder grid(UiGridTemplate template) {
            this.grid = template;
            return this;
        }

        public Builder gridPlacement(UiGridPlacement placement) {
            this.gridPlacement = java.util.Objects.requireNonNull(placement);
            return this;
        }

        public Builder display(UiDisplay display) {
            this.display = display;
            return this;
        }

        public Builder flexDirection(UiFlexDirection flexDirection) {
            this.flexDirection = flexDirection;
            return this;
        }

        public Builder absolute(boolean absolute) {
            this.absolute = absolute;
            return this;
        }

        public Builder offsetX(float offsetX) {
            this.offsetX = offsetX;
            return this;
        }

        public Builder offsetY(float offsetY) {
            this.offsetY = offsetY;
            return this;
        }

        public Builder offsetRight(float offsetRight) {
            this.offsetRight = offsetRight;
            return this;
        }

        public Builder offsetBottom(float offsetBottom) {
            this.offsetBottom = offsetBottom;
            return this;
        }

        public Builder align(UiAlign align) {
            this.align = align != null ? align : UiAlign.START;
            return this;
        }

        public Builder justify(UiJustify justify) {
            this.justify = justify != null ? justify : UiJustify.START;
            return this;
        }

        public Builder overflow(UiOverflow overflow) {
            this.overflow = overflow != null ? overflow : UiOverflow.VISIBLE;
            this.clip = this.overflow.clips();
            return this;
        }

        public Builder radius(float radius) {
            this.radius = radius;
            return this;
        }

        public Builder backgroundColor(int backgroundColor) {
            this.backgroundColor = backgroundColor;
            return this;
        }

        public Builder strokeColor(int strokeColor) {
            this.strokeColor = strokeColor;
            return this;
        }

        public Builder strokeWidth(float strokeWidth) {
            this.strokeWidth = strokeWidth;
            return this;
        }

        public Builder shadow(int color, float blur, float innerAlpha) {
            this.shadowColor = color;
            this.shadowBlur = Math.max(0.0f, blur);
            this.shadowInnerAlpha = Math.max(0.0f, Math.min(1.0f, innerAlpha));
            return this;
        }

        public Builder clearShadow() {
            this.shadowColor = null;
            return this;
        }

        public Builder blur(boolean blur) {
            this.blur = blur;
            return this;
        }

        public Builder liquidGlass(boolean liquidGlass) {
            this.liquidGlass = liquidGlass;
            return this;
        }

        public Builder clip(boolean clip) {
            this.clip = clip;
            return this;
        }

        public Builder marquee(boolean marquee) {
            this.marquee = marquee;
            this.clip = marquee || this.clip;
            return this;
        }

        public Builder blur(float quality, float brightness, float alpha) {
            this.blur = true;
            this.blurQuality = quality;
            this.blurBrightness = brightness;
            this.blurAlpha = alpha;
            return this;
        }

        public Builder textColor(int textColor) {
            this.textColor = textColor;
            return this;
        }

        public Builder fontRole(TextRole role) {
            this.fontRole = role;
            return this;
        }

        public Builder font(FontInfo font) {
            this.font = font != null ? font : new FontInfo(null);
            return this;
        }

        /** Sets the preferred script-facing text size in logical UI units. */
        public Builder fontSize(float fontSize) {
            this.fontSize = Float.isFinite(fontSize)
                    ? Math.max(UiUnits.MIN_FONT_SIZE, fontSize)
                    : UiUnits.FONT_REFERENCE_SIZE;
            return this;
        }

        /**
         * @deprecated Backend-scale authoring retained only for compatibility. Prefer {@link #fontSize(float)}.
         */
        @Deprecated(forRemoval = false)
        public Builder textScale(float textScale) {
            return fontSize(UiUnits.fontSize(textScale));
        }

        public Builder lineHeight(float lineHeight) {
            this.lineHeight = Float.isFinite(lineHeight) ? Math.max(0.0f, lineHeight) : null;
            return this;
        }

        public Builder textShadow(boolean textShadow) {
            this.textShadow = textShadow;
            return this;
        }

        public Builder textEffect(String textEffect, int speed) {
            this.textEffect = textEffect != null ? textEffect : "";
            this.textEffectSpeed = Math.max(1, speed);
            return this;
        }

        public Builder textBackend(String textBackend) {
            this.textBackend = textBackend != null && !textBackend.isBlank() ? textBackend : "auto";
            return this;
        }

        public Builder maxTextWidth(float maxTextWidth) {
            this.maxTextWidth = Math.max(0.0f, maxTextWidth);
            return this;
        }

        public Builder ellipsis(boolean ellipsis) {
            this.ellipsis = ellipsis;
            this.textOverflow = ellipsis ? "ellipsis" : "clip";
            return this;
        }

        public Builder whiteSpace(String whiteSpace) {
            String value = whiteSpace == null ? "nowrap" : whiteSpace.trim().toLowerCase(Locale.ROOT);
            this.whiteSpace = switch (value) {
                case "normal", "pre-wrap", "nowrap" -> value;
                default -> "nowrap";
            };
            return this;
        }

        public Builder overflowWrap(String overflowWrap) {
            String value = overflowWrap == null ? "normal" : overflowWrap.trim().toLowerCase(Locale.ROOT);
            this.overflowWrap = switch (value) {
                case "break-word", "anywhere", "normal" -> value;
                default -> "normal";
            };
            return this;
        }

        public Builder maxLines(int maxLines) {
            this.maxLines = Math.max(0, maxLines);
            return this;
        }

        public Builder textOverflow(String textOverflow) {
            String value = textOverflow == null ? "clip" : textOverflow.trim().toLowerCase(Locale.ROOT);
            this.textOverflow = "ellipsis".equals(value) ? "ellipsis" : "clip";
            this.ellipsis = "ellipsis".equals(this.textOverflow);
            return this;
        }

        public Builder textAlign(String textAlign) {
            this.textAlign = textAlign != null ? textAlign : "left";
            return this;
        }

        public Builder cursor(String cursor) {
            this.cursor = cursor != null ? cursor : "";
            return this;
        }

        public Builder blend(UiBlendSpec blend) {
            this.blend = blend != null ? blend : UiBlendSpec.TRANSLUCENT;
            return this;
        }

        public Builder opacity(float opacity) {
            this.opacity = Math.max(0.0f, Math.min(1.0f, opacity));
            return this;
        }

        public Builder layer(boolean layer) {
            this.layer = layer;
            return this;
        }

        /**
         * Sets sibling layer order; nonfinite or out-of-range values fall back to zero and the
         * inclusive {@link #MIN_Z_INDEX}..{@link #MAX_Z_INDEX} range is enforced.
         */
        public Builder zIndex(int zIndex) {
            this.zIndex = Math.max(MIN_Z_INDEX, Math.min(MAX_Z_INDEX, zIndex));
            return this;
        }

        public Builder layerClip(UiLayerClip layerClip) {
            this.layerClip = layerClip != null ? layerClip : UiLayerClip.NONE;
            return this;
        }

        /** Nonfinite translations are ignored and retain zero/previous value semantics. */
        public Builder translateX(float translateX) {
            if (Float.isFinite(translateX)) this.translateX = translateX;
            return this;
        }

        /** Nonfinite translations are ignored and retain zero/previous value semantics. */
        public Builder translateY(float translateY) {
            if (Float.isFinite(translateY)) this.translateY = translateY;
            return this;
        }

        /** Nonpositive or nonfinite scales are ignored, preserving a valid positive transform. */
        public Builder scale(float scale) {
            if (Float.isFinite(scale) && scale > 0.0f) this.scale = scale;
            return this;
        }

        public Builder transformOriginX(UiTransformOrigin origin) {
            if (origin != null) this.transformOriginX = origin;
            return this;
        }

        public Builder transformOriginY(UiTransformOrigin origin) {
            if (origin != null) this.transformOriginY = origin;
            return this;
        }

        public UiStyle build() {
            return new UiStyle(this);
        }
    }
}

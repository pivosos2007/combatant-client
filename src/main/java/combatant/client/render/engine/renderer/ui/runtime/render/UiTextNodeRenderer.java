/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiEnvironment;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiPropBits;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.style.UiColor;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.text.RuntimeTextLayout;
import combatant.client.render.engine.text.TextEffectSpec;

/** Owns text-node paint behavior; tree traversal and clipping remain in {@link UiRenderer}. */
// TODO: Provide common text presentation for controls, including wrapping, truncation, marquee, alignment and selection decorations using the existing text engine.
final class UiTextNodeRenderer {
    private final UiTextRenderer textRenderer;

    UiTextNodeRenderer(UiTextRenderer textRenderer) {
        this.textRenderer = textRenderer;
    }

    void render(UiNode node, UiBounds bounds, UiStyle style, UiRenderContext context) {
        UiProps props = node.props();
        long features = props.features();
        // Optional retained font/position morph used by floating labels. It is
        // paint-only: intrinsic layout and hit areas remain stable through focus.
        float textMorph = 0.0f;
        boolean morph = (features & UiPropBits.TEXT_MORPH) != 0L;
        if (morph) {
            textMorph = UiReactiveVisual.signal(node, props.string("textMorphSignal", "selected"));
            if (props.get("fontSizeMorphTo") != null) {
                float size = style.fontSize() + (props.number("fontSizeMorphTo", style.fontSize())
                        - style.fontSize()) * textMorph;
                float lineHeight = style.lineHeight() != null ? style.lineHeight() : style.fontSize() * 1.4f;
                float targetLeading = Math.max(1.0f, lineHeight * size / Math.max(1.0f, style.fontSize()));
                style = UiStyle.builder(style).fontSize(size).lineHeight(targetLeading).build();
            }
        }
        if ((features & UiPropBits.TEXT_BACKEND) != 0L) {
            String textBackend = props.string(
                    "textBackend", props.string("backend", style.textBackend()));
            if (!java.util.Objects.equals(textBackend, style.textBackend())) {
                style = UiStyle.builder(style).textBackend(textBackend).build();
            }
        }
        String text = props.string("text", "");
        // Vector coordinates and animated font sizes intentionally retain their authored constraint.
        boolean ordinary = context.vectorSpace() == null && (!morph || props.get("fontSizeMorphTo") == null);
        UiNode.PreparedText prepared = ordinary ? node.preparedText(context.textRenderer()) : null;
        boolean reusable = prepared != null && style == node.style();
        UiTextRenderer.LayoutRequest request;
        if (reusable) {
            request = prepared.request();
        } else {
            request = ordinary
                    ? textRenderer.request(context.textRenderer(), text, style,
                        Math.max(0.0f, bounds.width() - style.paddingX()),
                        node.environment(UiEnvironment.LOCALE), node.environment(UiEnvironment.TYPOGRAPHY))
                    : textRenderer.request(context.textRenderer(), text, style,
                        node.environment(UiEnvironment.LOCALE), node.environment(UiEnvironment.TYPOGRAPHY));
        }
        UiTextRenderer.TextLayout textLayout;
        if (reusable) {
            textLayout = prepared.layout();
        } else {
            UiNode.PreparedText fallbackPrepared = ordinary ? node.preparedText() : null;
            textLayout = fallbackPrepared != null && fallbackPrepared.request().equals(request)
                    ? fallbackPrepared.layout() : textRenderer.layout(request);
        }
        if (textLayout.lines().isEmpty()) return;
        if (textLayout.multiline()) {
            renderMultiline(node, bounds, style, context, request, textLayout, textMorph);
            return;
        }
        UiTextRenderer.TextLine line = textLayout.lines().getFirst();
        float renderScale = context.transform().scale();
        UiVectorSpace vector = context.vectorSpace();
        if (vector != null && (features & UiPropBits.COORDINATE_SPACE) != 0L) {
            String coordinateSpace = props.string("coordinateSpace", "viewBox").trim().toLowerCase();
            if (coordinateSpace.equals("local") || coordinateSpace.equals("bounds")) vector = null;
        }
        boolean vectorPosition = vector != null
                && (features & UiPropBits.VECTOR_RECT) != 0L
                && props.get("vectorX") != null
                && props.get("vectorY") != null;
        float textX;
        float textY;
        if (vectorPosition) {
            textX = (float) vector.logicalX(props.number("vectorX", 0.0f));
            textY = (float) vector.logicalY(props.number("vectorY", 0.0f));
            float measuredWidth = textLayout.width();
            float measuredHeight = textLayout.height();
            if ((features & UiPropBits.TEXT_ANCHOR) != 0L) {
                String anchor = props.string("textAnchor", "start").trim().toLowerCase();
                if (anchor.equals("middle") || anchor.equals("center")) textX -= measuredWidth * 0.5f;
                else if (anchor.equals("end") || anchor.equals("right")) textX -= measuredWidth;
                String verticalAnchor = props.string("verticalAnchor", "top").trim().toLowerCase();
                if (verticalAnchor.equals("middle") || verticalAnchor.equals("center")) textY -= measuredHeight * 0.5f;
                else if (verticalAnchor.equals("bottom") || verticalAnchor.equals("end")) textY -= measuredHeight;
            }
            textY += textRenderer.lineOffsetY(request);
        } else {
            textX = textX(textLayout.width(), bounds, style);
            textY = localTextY(bounds, style, textLayout.height(), features, props)
                    + textRenderer.lineOffsetY(request);
        }
        textY += paintOffsetY(props, features, textMorph);
        float textOffsetX = (features & UiPropBits.TEXT_OFFSET) != 0L ? props.number("textOffsetX", 0.0f) : 0.0f;
        boolean runtimeMarquee = (features & UiPropBits.MARQUEE) != 0L && props.bool("runtimeMarquee", false);
        String marqueeText = RuntimeTextLayout.singleLine(props.string("text", ""));
        var marqueeState = node.state();
        if (!marqueeText.equals(marqueeState.marqueeText())) {
            marqueeState.setMarqueeText(marqueeText);
            marqueeState.setMarqueeOffset(0.0f);
            marqueeState.setMarqueeForward(true);
            marqueeState.setMarqueeHoldUntilNanos(0L);
        }
        // Layout width is capped by the element box; marquee travel needs the unclipped advance.
        float marqueeFullWidth = runtimeMarquee
                ? textRenderer.measureUnclippedWidth(context.textRenderer(), marqueeText, style)
                : line.width();
        float marqueeOverflow = runtimeMarquee
                ? Math.max(0.0f, marqueeFullWidth - Math.max(0.0f, bounds.width() - style.paddingX()))
                : 0.0f;
        float runtimeMarqueeOffset = runtimeMarquee ? marqueeOffset(node, marqueeOverflow) : 0.0f;
        UiNode marqueeSource = UiReactiveVisual.stateSource(node);
        boolean marqueeHovered = props.bool("marqueeAlways", false)
                || marqueeSource != null && marqueeSource.state().hovered();
        boolean marqueeEngaged = runtimeMarquee && marqueeOverflow > 0.5f
                && (marqueeHovered || runtimeMarqueeOffset > 0.5f);
        UiTextRenderer.TextLine displayLine = line;
        if (marqueeEngaged
                && (!marqueeText.contentEquals(line.text()) || Math.abs(marqueeFullWidth - line.width()) > 0.01f)) {
            displayLine = new UiTextRenderer.TextLine(marqueeText, marqueeFullWidth);
        }
        if (!marqueeEngaged) runtimeMarqueeOffset = 0.0f;
        textOffsetX -= runtimeMarqueeOffset;
        boolean fadeProps = (features & UiPropBits.TEXT_FADE) != 0L;
        boolean marqueeFade = marqueeEngaged && marqueeOverflow > 0.5f;
        boolean textFade = (fadeProps && props.bool("textFade", false)) || marqueeFade;
        float fadeWidth = fadeProps ? props.number("marqueeFadeWidth", Math.min(16.0f, bounds.width() * 0.25f))
                : Math.min(16.0f, bounds.width() * 0.25f);
        float fadeLeftDefault = runtimeMarqueeOffset > 0.5f ? fadeWidth : 0.0f;
        float fadeLeft = fadeProps && props.get("fadeLeft") != null
                ? props.number("fadeLeft", fadeLeftDefault) : fadeLeftDefault;
        float fadeRightDefault = textFade ? fadeWidth : 0.0f;
        float fadeRight = fadeProps && props.get("fadeRight") != null
                ? props.number("fadeRight", fadeRightDefault) : fadeRightDefault;
        int fallbackColor = style.textColor() != null ? style.textColor() : 0xFFFFFFFF;
        int rawColor = (features & (UiPropBits.COLOR | UiPropBits.COLOR_REACTIVE)) != 0L
                ? UiReactiveVisual.color(node, "color", fallbackColor) : fallbackColor;
        int color = UiColor.multiplyAlpha(rawColor, context.alpha());
        boolean textGradient = (features & UiPropBits.TEXT_GRADIENT) != 0L && props.bool("textGradient", false);
        int gradientStart = 0, gradientEnd = 0;
        float gradientAngle = 90.0f;
        if (textGradient) {
            gradientStart = UiColor.multiplyAlpha(
                    UiColor.parse(props.string("gradientStartColor", ""), rawColor),
                    context.alpha());
            gradientEnd = UiColor.multiplyAlpha(
                    UiColor.parse(props.string("gradientEndColor", ""), rawColor),
                    context.alpha());
            gradientAngle = props.number("gradientAngle", 90.0f);
        }

        boolean glow = (features & UiPropBits.TEXT_GLOW) != 0L;
        float glowWidth = glow ? props.number("textGlowWidth", 0.0f) : 0.0f;
        float glowStrength = glow ? props.number("textGlowStrength", 0.0f) : 0.0f;
        if (glowWidth > 0.0f && glowStrength > 0.0f) {
            int rawGlowColor = UiReactiveVisual.color(node, "textGlowColor", rawColor);
            textRenderer.renderLineGlow(
                    request,
                    displayLine,
                    context.renderX(textX + textOffsetX),
                    context.renderY(textY),
                    UiColor.multiplyAlpha(rawGlowColor, context.alpha()),
                    glowWidth,
                    glowStrength,
                    renderScale
            );
        }
        if (textFade || fadeLeft > 0.0f || fadeRight > 0.0f || textOffsetX != 0.0f) {
            float clipLeft = context.renderX(bounds.x());
            float clipRight = context.renderX(bounds.x() + bounds.width());
            if (textGradient) {
                textRenderer.renderLineFadeGradientClipped(
                        request,
                        displayLine,
                        context.renderX(textX + textOffsetX),
                        context.renderY(textY),
                        clipLeft,
                        clipRight,
                        context.renderLength(fadeLeft),
                        context.renderLength(fadeRight),
                        gradientStart,
                        gradientEnd,
                        gradientAngle,
                        marqueeEngaged ? Math.max(displayLine.width(), marqueeFullWidth) : displayLine.width(),
                        renderScale
                );
            } else {
                textRenderer.renderLineFadeClipped(
                        request,
                        displayLine,
                        context.renderX(textX + textOffsetX),
                        context.renderY(textY),
                        clipLeft,
                        clipRight,
                        context.renderLength(fadeLeft),
                        context.renderLength(fadeRight),
                        color,
                        renderScale
                );
            }
            return;
        }

        if (textGradient) {
            textRenderer.renderLineGradient(
                    request,
                    displayLine,
                    context.renderX(textX),
                    context.renderY(textY),
                    gradientStart,
                    gradientEnd,
                    gradientAngle,
                    renderScale
            );
            return;
        }

        String effect;
        int effectSpeed;
        float effectPhase;
        if ((features & UiPropBits.TEXT_EFFECT) != 0L) {
            effect = props.string("textEffect", style.textEffect());
            effectSpeed = Math.max(1, (int) props.number("textEffectSpeed", style.textEffectSpeed()));
            effectPhase = props.number("textEffectPhase", 0.0f);
        } else {
            effect = style.textEffect();
            effectSpeed = Math.max(1, (int) style.textEffectSpeed());
            effectPhase = 0.0f;
        }
        TextEffectSpec effectSpec = TextEffectSpec.of(effect, Math.max(0.1f, effectSpeed * 0.08f)).withPhase(effectPhase);
        textRenderer.renderLine(
                request,
                displayLine,
                context.renderX(textX),
                context.renderY(textY),
                color,
                effectSpec,
                renderScale
        );
    }

    private void renderMultiline(UiNode node,
                                 UiBounds bounds,
                                 UiStyle style,
                                 UiRenderContext context,
                                 UiTextRenderer.LayoutRequest request,
                                 UiTextRenderer.TextLayout layout,
                                 float textMorph) {
        UiProps props = node.props();
        long features = props.features();
        float renderScale = context.transform().scale();
        UiVectorSpace vector = context.vectorSpace();
        if (vector != null && (features & UiPropBits.COORDINATE_SPACE) != 0L) {
            String coordinateSpace = props.string("coordinateSpace", "viewBox").trim().toLowerCase();
            if (coordinateSpace.equals("local") || coordinateSpace.equals("bounds")) vector = null;
        }
        boolean vectorPosition = vector != null
                && (features & UiPropBits.VECTOR_RECT) != 0L
                && props.get("vectorX") != null
                && props.get("vectorY") != null;

        float blockX;
        float blockY;
        float availableWidth;
        if (vectorPosition) {
            blockX = (float) vector.logicalX(props.number("vectorX", 0.0f));
            blockY = (float) vector.logicalY(props.number("vectorY", 0.0f));
            if ((features & UiPropBits.TEXT_ANCHOR) != 0L) {
                String anchor = props.string("textAnchor", "start").trim().toLowerCase();
                if (anchor.equals("middle") || anchor.equals("center")) blockX -= layout.width() * 0.5f;
                else if (anchor.equals("end") || anchor.equals("right")) blockX -= layout.width();
                String verticalAnchor = props.string("verticalAnchor", "top").trim().toLowerCase();
                if (verticalAnchor.equals("middle") || verticalAnchor.equals("center")) blockY -= layout.height() * 0.5f;
                else if (verticalAnchor.equals("bottom") || verticalAnchor.equals("end")) blockY -= layout.height();
            }
            availableWidth = layout.width();
        } else {
            blockX = bounds.x() + style.paddingLeft();
            blockY = localTextY(bounds, style, layout.height(), features, props);
            availableWidth = Math.max(0.0f, bounds.width() - style.paddingX());
        }
        blockY += textRenderer.lineOffsetY(request)
                + paintOffsetY(props, features, textMorph);
        float textOffsetX = (features & UiPropBits.TEXT_OFFSET) != 0L ? props.number("textOffsetX", 0.0f) : 0.0f;

        int fallbackColor = style.textColor() != null ? style.textColor() : 0xFFFFFFFF;
        int rawColor = (features & (UiPropBits.COLOR | UiPropBits.COLOR_REACTIVE)) != 0L
                ? UiReactiveVisual.color(node, "color", fallbackColor) : fallbackColor;
        int color = UiColor.multiplyAlpha(rawColor, context.alpha());
        boolean glow = (features & UiPropBits.TEXT_GLOW) != 0L;
        float glowWidth = glow ? props.number("textGlowWidth", 0.0f) : 0.0f;
        float glowStrength = glow ? props.number("textGlowStrength", 0.0f) : 0.0f;
        boolean textGradient = (features & UiPropBits.TEXT_GRADIENT) != 0L && props.bool("textGradient", false);
        int gradientStart = 0, gradientEnd = 0;
        float gradientAngle = 90.0f;
        if (textGradient) {
            gradientStart = UiColor.multiplyAlpha(
                    UiColor.parse(props.string("gradientStartColor", ""), rawColor), context.alpha());
            gradientEnd = UiColor.multiplyAlpha(
                    UiColor.parse(props.string("gradientEndColor", ""), rawColor), context.alpha());
            gradientAngle = props.number("gradientAngle", 90.0f);
        }
        String effect;
        int effectSpeed;
        float effectPhase;
        if ((features & UiPropBits.TEXT_EFFECT) != 0L) {
            effect = props.string("textEffect", style.textEffect());
            effectSpeed = Math.max(1, (int) props.number("textEffectSpeed", style.textEffectSpeed()));
            effectPhase = props.number("textEffectPhase", 0.0f);
        } else {
            effect = style.textEffect();
            effectSpeed = Math.max(1, (int) style.textEffectSpeed());
            effectPhase = 0.0f;
        }
        TextEffectSpec effectSpec = TextEffectSpec.of(effect, Math.max(0.1f, effectSpeed * 0.08f)).withPhase(effectPhase);

        for (int i = 0; i < layout.lines().size(); i++) {
            var measuredLine = layout.lines().get(i);
            if (measuredLine.text().isEmpty()) continue;
            float lineWidth = measuredLine.width();
            float lineX = alignedTextX(blockX, availableWidth, lineWidth, style.textAlign()) + textOffsetX;
            float lineY = blockY + layout.lineHeight() * i;

            if (glowWidth > 0.0f && glowStrength > 0.0f) {
                int rawGlowColor = UiReactiveVisual.color(node, "textGlowColor", rawColor);
                textRenderer.renderLineGlow(
                        request, measuredLine, context.renderX(lineX), context.renderY(lineY),
                        UiColor.multiplyAlpha(rawGlowColor, context.alpha()), glowWidth, glowStrength, renderScale
                );
            }
            if (textGradient) {
                textRenderer.renderLineGradient(
                        request, measuredLine, context.renderX(lineX), context.renderY(lineY),
                        gradientStart, gradientEnd, gradientAngle, renderScale
                );
            } else {
                textRenderer.renderLine(
                        request, measuredLine, context.renderX(lineX), context.renderY(lineY),
                        color, effectSpec, renderScale
                );
            }
        }
    }

    /**
     * Positions the entire line box in the padded local content area before glyph leading.
     * Overflow remains aligned to the requested edge; the caller owns clipping.
     */
    static float localTextY(UiBounds bounds, UiStyle style, float textHeight, UiProps props) {
        return localTextY(bounds, style, textHeight, props.features(), props);
    }

    static float localTextY(UiBounds bounds, UiStyle style, float textHeight, long features, UiProps props) {
        float contentHeight = Math.max(0.0f, bounds.height() - style.paddingTop() - style.paddingBottom());
        float free = contentHeight - textHeight;
        if ((features & UiPropBits.TEXT_VERTICAL) == 0L) return bounds.y() + style.paddingTop();
        String align = props.string("verticalAlign", "top").trim().toLowerCase(java.util.Locale.ROOT);
        float offset = switch (align) {
            case "center", "middle" -> free * 0.5f;
            case "bottom", "end" -> free;
            default -> 0.0f;
        };
        return bounds.y() + style.paddingTop() + offset;
    }

    /** Paint-only translation in logical units, shared by local and vector text. */
    static float paintOffsetY(UiProps props, float textMorph) {
        return paintOffsetY(props, props.features(), textMorph);
    }

    static float paintOffsetY(UiProps props, long features, float textMorph) {
        float offset = (features & UiPropBits.TEXT_OFFSET) != 0L ? props.number("textOffsetY", 0.0f) : 0.0f;
        if (textMorph != 0.0f && (features & UiPropBits.TEXT_MORPH) != 0L) {
            offset += props.number("textMorphOffsetY", 0.0f) * textMorph;
        }
        return offset;
    }

    private static float alignedTextX(float x, float available, float textWidth, String align) {
        float free = Math.max(0.0f, available - Math.min(available, textWidth));
        return switch (align) {
            case "center" -> x + free * 0.5f;
            case "right", "end" -> x + free;
            default -> x;
        };
    }

    private float marqueeOffset(UiNode node, float overflow) {
        var state = node.state();
        long now = System.nanoTime();
        long last = state.marqueeLastNanos();
        state.setMarqueeLastNanos(now);
        if (overflow <= 0.5f) {
            state.setMarqueeOffset(0.0f);
            state.setMarqueeForward(true);
            state.setMarqueeHoldUntilNanos(0L);
            return 0.0f;
        }

        float dtSeconds = last == 0L ? 0.0f : Math.min(0.1f, (now - last) / 1_000_000_000.0f);
        float speed = Math.max(0.0f, node.props().number("marqueeSpeed", 35.0f));
        long holdNanos = Math.max(0L, Math.round(node.props().number("marqueeHoldMs", 600.0f))) * 1_000_000L;
        UiNode source = UiReactiveVisual.stateSource(node);
        boolean hovered = node.props().bool("marqueeAlways", false) || source != null && source.state().hovered();
        float offset = Math.min(overflow, state.marqueeOffset());

        if (!hovered) {
            offset = Math.max(0.0f, offset - speed * dtSeconds);
            if (offset <= 0.001f) {
                offset = 0.0f;
                state.setMarqueeForward(true);
                state.setMarqueeHoldUntilNanos(0L);
            }
        } else if (now >= state.marqueeHoldUntilNanos()) {
            if (state.marqueeForward()) {
                offset += speed * dtSeconds;
                if (offset >= overflow) {
                    offset = overflow;
                    state.setMarqueeForward(false);
                    state.setMarqueeHoldUntilNanos(now + holdNanos);
                }
            } else {
                offset -= speed * dtSeconds;
                if (offset <= 0.0f) {
                    offset = 0.0f;
                    state.setMarqueeForward(true);
                    state.setMarqueeHoldUntilNanos(now + holdNanos);
                }
            }
        }
        state.setMarqueeOffset(offset);
        return offset;
    }

    private static float textX(float measuredWidth, UiBounds bounds, UiStyle style) {
        float x = bounds.x() + style.paddingLeft();
        if ("left".equals(style.textAlign())) return x;
        float available = Math.max(0.0f, bounds.width() - style.paddingX());
        float textWidth = Math.min(available, measuredWidth);
        return switch (style.textAlign()) {
            case "center" -> x + Math.max(0.0f, available - textWidth) * 0.5f;
            case "right", "end" -> x + Math.max(0.0f, available - textWidth);
            default -> x;
        };
    }
}

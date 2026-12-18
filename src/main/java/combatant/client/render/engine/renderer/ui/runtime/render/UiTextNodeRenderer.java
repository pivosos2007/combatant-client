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
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.style.UiColor;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.text.TextEffectSpec;

/** Owns text-node paint behavior; tree traversal and clipping remain in {@link UiRenderer}. */
// TODO: Provide common text presentation for controls, including wrapping, truncation, marquee, alignment and selection decorations using the existing text engine.
final class UiTextNodeRenderer {
    private final UiTextRenderer textRenderer;

    UiTextNodeRenderer(UiTextRenderer textRenderer) {
        this.textRenderer = textRenderer;
    }

    void render(UiNode node, UiBounds bounds, UiStyle style, UiRenderContext context) {
        // Optional retained font/position morph used by floating labels. It is
        // paint-only: intrinsic layout and hit areas remain stable through focus.
        float textMorph = 0.0f;
        if (node.props().get("fontSizeMorphTo") != null || node.props().get("textMorphOffsetY") != null) {
            textMorph = UiReactiveVisual.signal(node, node.props().string("textMorphSignal", "selected"));
            if (node.props().get("fontSizeMorphTo") != null) {
                float size = style.fontSize() + (node.props().number("fontSizeMorphTo", style.fontSize())
                        - style.fontSize()) * textMorph;
                float lineHeight = style.lineHeight() != null ? style.lineHeight() : style.fontSize() * 1.4f;
                float targetLeading = Math.max(1.0f, lineHeight * size / Math.max(1.0f, style.fontSize()));
                style = UiStyle.builder(style).fontSize(size).lineHeight(targetLeading).build();
            }
        }
        String textBackend = node.props().string(
                "textBackend", node.props().string("backend", style.textBackend()));
        if (!java.util.Objects.equals(textBackend, style.textBackend())) {
            style = UiStyle.builder(style).textBackend(textBackend).build();
        }
        String text = node.props().string("text", "");
        // Vector coordinates and animated font sizes intentionally retain their authored constraint.
        boolean ordinary = context.vectorSpace() == null && node.props().get("fontSizeMorphTo") == null;
        UiTextRenderer.LayoutRequest request = ordinary
                ? textRenderer.request(context.textRenderer(), text, style,
                    Math.max(0.0f, bounds.width() - style.paddingX()),
                    node.environment(UiEnvironment.LOCALE), node.environment(UiEnvironment.TYPOGRAPHY))
                : textRenderer.request(context.textRenderer(), text, style,
                    node.environment(UiEnvironment.LOCALE), node.environment(UiEnvironment.TYPOGRAPHY));
        UiNode.PreparedText prepared = ordinary ? node.preparedText() : null;
        UiTextRenderer.TextLayout textLayout = prepared != null && prepared.request().equals(request)
                ? prepared.layout() : textRenderer.layout(request);
        if (textLayout.lines().isEmpty()) return;
        if (textLayout.multiline()) {
            renderMultiline(node, bounds, style, context, request, textLayout, textMorph);
            return;
        }
        UiTextRenderer.TextLine line = textLayout.lines().getFirst();
        float renderScale = context.transform().scale();
        UiVectorSpace vector = context.vectorSpace();
        String coordinateSpace = node.props().string("coordinateSpace", "viewBox").trim().toLowerCase();
        if (coordinateSpace.equals("local") || coordinateSpace.equals("bounds")) vector = null;
        boolean vectorPosition = vector != null
                && node.props().get("vectorX") != null
                && node.props().get("vectorY") != null;
        float textX;
        float textY;
        if (vectorPosition) {
            textX = (float) vector.logicalX(node.props().number("vectorX", 0.0f));
            textY = (float) vector.logicalY(node.props().number("vectorY", 0.0f));
            float measuredWidth = textLayout.width();
            float measuredHeight = textLayout.height();
            String anchor = node.props().string("textAnchor", "start").trim().toLowerCase();
            if (anchor.equals("middle") || anchor.equals("center")) textX -= measuredWidth * 0.5f;
            else if (anchor.equals("end") || anchor.equals("right")) textX -= measuredWidth;
            String verticalAnchor = node.props().string("verticalAnchor", "top").trim().toLowerCase();
            if (verticalAnchor.equals("middle") || verticalAnchor.equals("center")) textY -= measuredHeight * 0.5f;
            else if (verticalAnchor.equals("bottom") || verticalAnchor.equals("end")) textY -= measuredHeight;
            textY += textRenderer.lineOffsetY(context.textRenderer(), style);
        } else {
            textX = textX(textLayout.width(), bounds, style);
            textY = localTextY(bounds, style, textLayout.height(), node.props())
                    + textRenderer.lineOffsetY(context.textRenderer(), style);
        }
        textY += paintOffsetY(node.props(), textMorph);
        float textOffsetX = node.props().number("textOffsetX", 0.0f);
        boolean runtimeMarquee = node.props().bool("runtimeMarquee", false);
        // The layout's measured width is capped at the element width. A marquee
        // needs the *unclipped glyph advance* or its overflow is always zero.
        float marqueeOverflow = runtimeMarquee
                ? Math.max(0.0f, line.width()
                    - Math.max(0.0f, bounds.width() - style.paddingX()))
                : 0.0f;
        float runtimeMarqueeOffset = runtimeMarquee ? marqueeOffset(node, marqueeOverflow) : 0.0f;
        textOffsetX -= runtimeMarqueeOffset;
        // Do not fade a fully fitting label simply because marquee is enabled.
        boolean textFade = node.props().bool("textFade", false)
                || (runtimeMarquee && marqueeOverflow > 0.5f);
        float fadeWidth = node.props().number("marqueeFadeWidth", Math.min(16.0f, bounds.width() * 0.25f));
        float fadeLeft = node.props().number("fadeLeft", runtimeMarqueeOffset > 0.5f ? fadeWidth : 0.0f);
        float fadeRight = node.props().number("fadeRight", textFade ? fadeWidth : 0.0f);
        int rawColor = UiReactiveVisual.color(
                node, "color", style.textColor() != null ? style.textColor() : 0xFFFFFFFF);
        int color = UiColor.multiplyAlpha(rawColor, context.alpha());

        float glowWidth = node.props().number("textGlowWidth", 0.0f);
        float glowStrength = node.props().number("textGlowStrength", 0.0f);
        if (glowWidth > 0.0f && glowStrength > 0.0f) {
            int rawGlowColor = UiReactiveVisual.color(node, "textGlowColor", rawColor);
            textRenderer.renderLineGlow(
                    request,
                    line,
                    context.renderX(textX + textOffsetX),
                    context.renderY(textY),
                    UiColor.multiplyAlpha(rawGlowColor, context.alpha()),
                    glowWidth,
                    glowStrength,
                    renderScale
            );
        }
        if (textFade || fadeLeft > 0.0f || fadeRight > 0.0f || textOffsetX != 0.0f) {
            textRenderer.renderLineFadeClipped(
                    request,
                    line,
                    context.renderX(textX + textOffsetX),
                    context.renderY(textY),
                    context.renderX(bounds.x()),
                    context.renderX(bounds.x() + bounds.width()),
                    context.renderLength(fadeLeft),
                    context.renderLength(fadeRight),
                    color,
                    renderScale
            );
            return;
        }

        boolean textGradient = node.props().bool("textGradient", false);
        if (textGradient) {
            int gradientStart = UiColor.multiplyAlpha(
                    UiColor.parse(node.props().string("gradientStartColor", ""), rawColor),
                    context.alpha());
            int gradientEnd = UiColor.multiplyAlpha(
                    UiColor.parse(node.props().string("gradientEndColor", ""), rawColor),
                    context.alpha());
            float gradientAngle = node.props().number("gradientAngle", 90.0f);
            textRenderer.renderLineGradient(
                    request,
                    line,
                    context.renderX(textX),
                    context.renderY(textY),
                    gradientStart,
                    gradientEnd,
                    gradientAngle,
                    renderScale
            );
            return;
        }

        String effect = node.props().string("textEffect", style.textEffect());
        int effectSpeed = Math.max(1, (int) node.props().number("textEffectSpeed", style.textEffectSpeed()));
        float effectPhase = node.props().number("textEffectPhase", 0.0f);
        TextEffectSpec effectSpec = TextEffectSpec.of(effect, Math.max(0.1f, effectSpeed * 0.08f)).withPhase(effectPhase);
        textRenderer.renderLine(
                request,
                line,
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
        float renderScale = context.transform().scale();
        UiVectorSpace vector = context.vectorSpace();
        String coordinateSpace = node.props().string("coordinateSpace", "viewBox").trim().toLowerCase();
        if (coordinateSpace.equals("local") || coordinateSpace.equals("bounds")) vector = null;
        boolean vectorPosition = vector != null
                && node.props().get("vectorX") != null
                && node.props().get("vectorY") != null;

        float blockX;
        float blockY;
        float availableWidth;
        if (vectorPosition) {
            blockX = (float) vector.logicalX(node.props().number("vectorX", 0.0f));
            blockY = (float) vector.logicalY(node.props().number("vectorY", 0.0f));
            String anchor = node.props().string("textAnchor", "start").trim().toLowerCase();
            if (anchor.equals("middle") || anchor.equals("center")) blockX -= layout.width() * 0.5f;
            else if (anchor.equals("end") || anchor.equals("right")) blockX -= layout.width();
            String verticalAnchor = node.props().string("verticalAnchor", "top").trim().toLowerCase();
            if (verticalAnchor.equals("middle") || verticalAnchor.equals("center")) blockY -= layout.height() * 0.5f;
            else if (verticalAnchor.equals("bottom") || verticalAnchor.equals("end")) blockY -= layout.height();
            availableWidth = layout.width();
        } else {
            blockX = bounds.x() + style.paddingLeft();
            blockY = localTextY(bounds, style, layout.height(), node.props());
            availableWidth = Math.max(0.0f, bounds.width() - style.paddingX());
        }
        blockY += textRenderer.lineOffsetY(context.textRenderer(), style)
                + paintOffsetY(node.props(), textMorph);
        float textOffsetX = node.props().number("textOffsetX", 0.0f);

        int rawColor = UiReactiveVisual.color(
                node, "color", style.textColor() != null ? style.textColor() : 0xFFFFFFFF);
        int color = UiColor.multiplyAlpha(rawColor, context.alpha());
        float glowWidth = node.props().number("textGlowWidth", 0.0f);
        float glowStrength = node.props().number("textGlowStrength", 0.0f);
        boolean textGradient = node.props().bool("textGradient", false);
        int gradientStart = UiColor.multiplyAlpha(
                UiColor.parse(node.props().string("gradientStartColor", ""), rawColor), context.alpha());
        int gradientEnd = UiColor.multiplyAlpha(
                UiColor.parse(node.props().string("gradientEndColor", ""), rawColor), context.alpha());
        float gradientAngle = node.props().number("gradientAngle", 90.0f);
        String effect = node.props().string("textEffect", style.textEffect());
        int effectSpeed = Math.max(1, (int) node.props().number("textEffectSpeed", style.textEffectSpeed()));
        float effectPhase = node.props().number("textEffectPhase", 0.0f);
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
        float contentHeight = Math.max(0.0f, bounds.height() - style.paddingTop() - style.paddingBottom());
        String align = props.string("verticalAlign", "top").trim().toLowerCase(java.util.Locale.ROOT);
        float free = contentHeight - textHeight;
        float offset = switch (align) {
            case "center", "middle" -> free * 0.5f;
            case "bottom", "end" -> free;
            default -> 0.0f;
        };
        return bounds.y() + style.paddingTop() + offset;
    }

    /** Paint-only translation in logical units, shared by local and vector text. */
    static float paintOffsetY(UiProps props, float textMorph) {
        return props.number("textOffsetY", 0.0f) + props.number("textMorphOffsetY", 0.0f) * textMorph;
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
        boolean hovered = source != null && source.state().hovered();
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

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.primitive.UiRectComponent;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiEnvironment;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.style.UiColor;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.text.LanguageFallbackTextRenderer;

/**
 * Owner-local single-line editor paint. The host supplies the exact text run and owns the
 * resulting logical caret/selection geometry. No private text is written into node props,
 * retained layout requests or script state. The render tape supplies the ordered content scope.
 */
final class UiNativeTextEditorRenderer {
    private UiNativeTextEditorRenderer() { }

    static boolean paint(UiTextRenderer texts, UiRuntimeScissorStack clips, UiRenderer.NativeEditorPaint editor,
                         UiBounds bounds, UiStyle authoredStyle, UiRenderContext context) {
        UiNode node = editor.paintNode();
        if (context.vectorSpace() != null || !belongsTo(node, editor.origin())
                || node.props().get("fontSizeMorphTo") != null
                || node.props().number("textOffsetX", 0f) != 0f
                || node.props().number("textOffsetY", 0f) != 0f
                || node.props().number("textMorphOffsetY", 0f) != 0f) return false;
        UiBounds viewport = contentBounds(bounds, authoredStyle);
        if (!renderable(viewport) || !renderable(context.renderBounds(viewport))) return false;
        var host = editor.host();
        var run = host.textEditorTextRun(editor.origin());
        if (run == null) return false;

        String backend = node.props().string("textBackend", node.props().string("backend", authoredStyle.textBackend()));
        UiStyle style = java.util.Objects.equals(backend, authoredStyle.textBackend()) ? authoredStyle
                : UiStyle.builder(authoredStyle).textBackend(backend).build();
        // Resolve only the authored face. Never construct a retained LayoutRequest containing the draft.
        var request = texts.request(context.textRenderer(), "", style, viewport.width(),
                node.environment(UiEnvironment.LOCALE), node.environment(UiEnvironment.TYPOGRAPHY));
        var renderer = LanguageFallbackTextRenderer.customPrimary(request.renderer());
        if (renderer == null) return false; // No approximate Vanilla or mixed-face caret fallback.
        int foreground = UiColor.multiplyAlpha(UiReactiveVisual.color(node, "color",
                style.textColor() != null ? style.textColor() : 0xFFFFFFFF), context.alpha());
        float renderScale = context.transform().scale();

        boolean pushed = clips.push(viewport, context);
        try {
            if (!pushed) return false;
            return renderer.paintEditorLine(run.text(), style.fontSize(), renderScale, (carets, glyphHeight, draw) -> {
                float lineHeight = style.lineHeight() != null ? style.lineHeight() : glyphHeight;
                if (!Float.isFinite(lineHeight) || lineHeight <= 0f) return false;
                float top = lineTop(viewport, lineHeight, node.props().string("verticalAlign", "center"));
                float glyphTop = top + (lineHeight - glyphHeight) * 0.5f;
                float renderY = context.renderY(glyphTop);
                if (!Float.isFinite(renderY) || !Float.isFinite(top + lineHeight)) return false;
                var geometry = host.layoutTextEditor(editor.origin(), run, carets, viewport.x(),
                        viewport.width(), editor.caretWidth());
                if (geometry == null) return false; // Lease or exact run changed during shaping.
                float renderX = context.renderX(viewport.x() - geometry.viewportOffset());
                if (!Float.isFinite(renderX)) return false;

                // Selection and the focused IME block are below foreground glyphs.
                geometry.selection((left, right) -> band(context, viewport, left, right, top, lineHeight,
                        editor.selectionColor()));
                geometry.focusedCompositionBlock((left, right) -> band(context, viewport, left, right,
                        top, lineHeight, editor.focusedCompositionColor()));
                draw.paint(renderX, renderY, foreground);
                // The glyph callback submits its ordered mesh before returning.
                float underlineHeight = Math.min(1f, lineHeight);
                geometry.composition((left, right) -> band(context, viewport, left, right,
                        top + lineHeight - underlineHeight, underlineHeight, editor.compositionColor()));
                if (editor.caretVisible()) {
                    band(context, viewport, geometry.caretX(), geometry.caretX() + geometry.caretWidth(),
                            top, lineHeight, editor.caretColor());
                }
                return true;
            });
        } finally {
            clips.pop(); // Also balances a rejected push's logical marker.
        }
    }

    private static boolean belongsTo(UiNode node, UiNode origin) {
        for (UiNode current = node; current != null; current = current.parent()) {
            if (current == origin) return true;
        }
        return false;
    }

    static UiBounds contentBounds(UiBounds outer, UiStyle style) {
        return new UiBounds(outer.x() + style.paddingLeft(), outer.y() + style.paddingTop(),
                Math.max(0f, outer.width() - style.paddingX()),
                Math.max(0f, outer.height() - style.paddingTop() - style.paddingBottom()));
    }

    static boolean renderable(UiBounds bounds) {
        return Float.isFinite(bounds.x()) && Float.isFinite(bounds.y())
                && Float.isFinite(bounds.right()) && Float.isFinite(bounds.bottom())
                && bounds.width() > 0f && bounds.height() > 0f;
    }

    static float lineTop(UiBounds viewport, float lineHeight, String alignment) {
        float free = viewport.height() - lineHeight;
        return viewport.y() + switch (alignment.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "top", "start" -> 0f;
            case "bottom", "end" -> free;
            default -> free * 0.5f;
        };
    }

    /** Local X spans from host geometry, absolute logical Y; clip before transforming. */
    static UiBounds clippedBand(UiBounds viewport, float left, float right, float y, float height) {
        float x0 = viewport.x() + Math.max(0f, left);
        float x1 = viewport.x() + Math.min(viewport.width(), right);
        float y0 = Math.max(viewport.y(), y);
        float y1 = Math.min(viewport.bottom(), y + height);
        UiBounds result = new UiBounds(x0, y0, x1 - x0, y1 - y0);
        return renderable(result) ? result : UiBounds.ZERO;
    }

    private static void band(UiRenderContext context, UiBounds viewport, float left, float right,
                             float y, float height, int color) {
        int tint = UiColor.multiplyAlpha(color, context.alpha());
        if ((tint >>> 24) == 0) return;
        UiBounds logical = clippedBand(viewport, left, right, y, height);
        if (logical == UiBounds.ZERO) return;
        UiBounds paint = context.renderBounds(logical);
        context.commands().submit(UiRectComponent.fill(paint.x(), paint.y(), paint.width(), paint.height(), tint));
    }
}

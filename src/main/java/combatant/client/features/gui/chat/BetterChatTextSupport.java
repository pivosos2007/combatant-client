/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.gui.chat;

import combatant.client.features.module.modules.misc.NameProtect;
import combatant.client.render.engine.text.RuntimeTextLayout;
import combatant.client.render.engine.text.TextRole;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.TextBackendPreference;
import combatant.client.render.engine.text.TextGlyphFallback;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.text.TextSizing;
import combatant.client.render.engine.text.VanillaTextRenderer;
import net.minecraft.network.chat.Style;

import java.util.ArrayList;
import java.util.List;

/** Font selection, grapheme boundaries and measurement shared by BetterChat layout surfaces. */
final class BetterChatTextSupport {
    private BetterChatTextSupport() { }

    static TextRenderer interRegular() {
        return BuiltinFontCatalog.INTER_REGULAR.renderer(TextRole.BODY, TextRenderer.get());
    }

    static TextRenderer montserratMedium() {
        return BuiltinFontCatalog.MONTSERRAT_MEDIUM.renderer(TextRole.BODY, TextRenderer.get());
    }

    static TextRenderer montserratMediumItalic() {
        return BuiltinFontCatalog.MONTSERRAT_MEDIUM_ITALIC.renderer(TextRole.BODY, montserratMedium());
    }

    static TextRenderer montserratBold() {
        return BuiltinFontCatalog.MONTSERRAT_BOLD.renderer(TextRole.BODY, montserratMedium());
    }

    static TextRenderer montserratBoldItalic() {
        return BuiltinFontCatalog.MONTSERRAT_BOLD_ITALIC.renderer(TextRole.BODY, montserratBold());
    }

    static TextRenderer renderer(String key) {
        if (key == null) return montserratMedium();
        return switch (key) {
            case "montserrat_bold" -> montserratBold();
            case "montserrat_bold_italic" -> montserratBoldItalic();
            case "montserrat_medium_italic" -> montserratMediumItalic();
            case "vanilla_symbols" -> TextGlyphFallback.vanillaSymbols(montserratMedium());
            case "vanilla" -> VanillaTextRenderer.INSTANCE;
            default -> montserratMedium();
        };
    }

    static String fontForStyle(Style style) {
        Style safe = style == null ? Style.EMPTY : style;
        if (safe.isBold() && safe.isItalic()) return "montserrat_bold_italic";
        if (safe.isBold()) return "montserrat_bold";
        if (safe.isItalic()) return "montserrat_medium_italic";
        return "montserrat_medium";
    }

    static String fontForGlyph(String baseFont, int codePoint) {
        return TextGlyphFallback.fontKeyForGlyph(
                baseFont, renderer(baseFont), codePoint, "montserrat_medium");
    }

    static String fontForCluster(String baseFont, String cluster) {
        if (cluster == null || cluster.isEmpty()) return baseFont;
        int first = cluster.codePointAt(0);
        if (Character.charCount(first) == cluster.length()) return fontForGlyph(baseFont, first);

        TextRenderer preferred = renderer(baseFont);
        if (preferred != null && rendererForCluster(preferred, cluster, 0, cluster.length()) == preferred) {
            return baseFont != null ? baseFont : "montserrat_medium";
        }
        return TextGlyphFallback.VANILLA_KEY;
    }

    static float scale(float size) {
        return TextSizing.scaleForSize(size);
    }

    @FunctionalInterface
    interface RunVisitor {
        void visit(TextRenderer renderer, String text, String svgName, int start, int end);
    }

    static void visitRuns(TextRenderer preferred, String text, boolean coalesce, RunVisitor visitor) {
        int start = 0;
        TextRenderer current = null;
        for (int offset = 0; offset < text.length(); ) {
            int end = RuntimeTextLayout.nextClusterEnd(text, offset);
            int cp = text.codePointAt(offset);
            boolean single = end - offset == Character.charCount(cp);
            if (single && TextGlyphFallback.shouldUseVanillaSvg(preferred, cp)) {
                if (offset > start) visitor.visit(current, text.substring(start, offset), null, start, offset);
                visitor.visit(null, text.substring(offset, end), TextGlyphFallback.vanillaSvgName(cp), offset, end);
                current = null;
                start = end;
            } else {
                TextRenderer next = single ? TextGlyphFallback.rendererForGlyph(preferred, cp)
                        : rendererForCluster(preferred, text, offset, end);
                if (!coalesce) {
                    visitor.visit(next, text.substring(offset, end), null, offset, end);
                    start = end;
                } else if (current != next) {
                    if (offset > start) visitor.visit(current, text.substring(start, offset), null, start, offset);
                    start = offset;
                    current = next;
                }
            }
            offset = end;
        }
        if (start < text.length()) visitor.visit(current, text.substring(start), null, start, text.length());
    }

    private static TextRenderer rendererForCluster(TextRenderer preferred, String text, int start, int end) {
        if (preferred == null) return VanillaTextRenderer.INSTANCE;
        for (int offset = start; offset < end; ) {
            int cp = text.codePointAt(offset);
            if (cp == 0x200D || !TextGlyphFallback.usesLanguageFallback(preferred, cp) && !preferred.hasGlyph(cp)) {
                return VanillaTextRenderer.INSTANCE;
            }
            offset += Character.charCount(cp);
        }
        return preferred;
    }

    static float width(TextRenderer renderer, String text, float size) {
        if (renderer == null || text == null || text.isEmpty()) return 0f;
        float[] width = {0f};
        visitRuns(renderer, NameProtect.applyDisplay(text), true, (run, value, svg, start, end) -> {
            if (svg != null) {
                width[0] += svgGlyphSize(renderer, size, false);
            } else {
                run.begin(scale(size), true, false, TextBackendPreference.MSDF);
                try {
                    width[0] += (float) run.getWidth(value, false);
                } finally {
                    run.end();
                }
            }
        });
        return width[0];
    }

    static TextLayout layout(TextRenderer preferred, String displayText, float size, boolean sensitive) {
        RuntimeTextLayout.CaretBuilder geometry = new RuntimeTextLayout.CaretBuilder(displayText);
        List<TextRun> runs = new ArrayList<>();
        float[] x = {0f};
        // Do not introduce full plaintext password keys into shared shaping and width caches.
        visitRuns(preferred, displayText, !sensitive, (renderer, value, svg, start, end) -> {
            float advance;
            if (svg != null) {
                advance = svgGlyphSize(preferred, size, false);
                geometry.appendInline(start, end, advance);
            } else {
                renderer.begin(scale(size), true, false, TextBackendPreference.MSDF);
                try {
                    RuntimeTextLayout.CaretLayout carets = renderer.caretLayout(value);
                    geometry.append(carets, start);
                    advance = carets.width();
                } finally {
                    renderer.end();
                }
            }
            runs.add(new TextRun(renderer, value, svg, x[0], advance));
            x[0] += advance;
        });
        return new TextLayout(List.copyOf(runs), geometry.build());
    }

    record TextRun(TextRenderer renderer, String text, String svgName, float x, float width) { }

    record TextLayout(List<TextRun> runs, RuntimeTextLayout.CaretLayout carets) {
        float width() { return carets.width(); }
    }

    static float height(TextRenderer renderer, float size) {
        if (renderer == null) return 0f;
        renderer.begin(scale(size), true, false, TextBackendPreference.MSDF);
        try {
            return (float) renderer.getHeight(false);
        } finally {
            renderer.end();
        }
    }

    static float svgGlyphSize(TextRenderer renderer, float size, boolean shadow) {
        return Math.max(1.0f, height(renderer, size)) * 0.92f;
    }
}

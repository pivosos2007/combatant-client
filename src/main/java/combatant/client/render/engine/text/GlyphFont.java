/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.text;

import combatant.client.render.engine.Texture;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.rhi.resource.GlyphAtlasPage;
import combatant.client.render.engine.uniform.MeshBuilder;

/**
 * Atlas-backed font abstraction for measurement and glyph geometry emission.
 * The font owns its logical resources; callers borrow texture and atlas handles rather than
 * acquiring disposal authority. Resolved submissions using registered pages require separate
 * registry pins through the last CPU use.
 */
public interface GlyphFont {
    /** Returns the borrowed texture, if available; acquisition does not retain an atlas pin. */
    Texture getTexture();

    /** Registered physical page, or null when no page is exposed. Does not acquire a pin. */
    default GlyphAtlasPage atlasPage() { return null; }

    boolean isReady();

    /** Measures a text prefix with a UTF-16 length, at the font's nominal scale. */
    double getWidth(String string, int length);

    /** Default caret positions derive from prefix advances; shaped implementations may override. */
    default RuntimeTextLayout.CaretLayout caretLayout(String text, double scale) {
        return RuntimeTextLayout.prefixCarets(text, end -> getWidth(text, end) * scale);
    }

    int height();

    double render(MeshBuilder mesh, String string, double x, double y, RenderColor color, double scale);

    double renderGradient(MeshBuilder mesh, String string, double x, double y, double scale, Font.GlyphGradient gradient);

    /**
     * Default adapter exposes only the first and fourth corner colors to the two-color gradient
     * path. Implementations requiring real quad bounds or all four colors must override it.
     * Null gradient emits nothing and returns the original x coordinate.
     */
    default double renderQuadGradient(MeshBuilder mesh, String string, double x, double y, double scale, Font.GlyphQuadGradient gradient) {
        if (gradient == null) return x;
        int[] quad = new int[4];
        return renderGradient(mesh, string, x, y, scale, (index, codePoint, glyphX, out) -> {
            gradient.colors(index, codePoint, glyphX, y, glyphX, y, quad);
            out[0] = quad[0];
            out[1] = quad[3];
        });
    }

    double emitGlyphs(String string, double x, double y, double scale, GlyphConsumer consumer);

    /** Ends font ownership. A registry-owned texture may remain resident for previously pinned draws. */
    void close();

    default boolean isMsdf() {
        return false;
    }

    default float getPxRange() {
        return 0f;
    }

    default int getAtlasWidth() {
        Texture texture = getTexture();
        return texture != null ? texture.getWidth() : 0;
    }

    default int getAtlasHeight() {
        Texture texture = getTexture();
        return texture != null ? texture.getHeight() : 0;
    }

    /** Tests coverage of the entire shaped run; the default declines rather than claiming coverage. */
    default boolean canShape(String text) {
        return false;
    }

    default boolean hasGlyph(int codePoint) {
        return false;
    }

    /** Measures a standalone Unicode code point, not a contextual shaped advance. */
    default double getAdvance(int codePoint) {
        String glyph = new String(Character.toChars(codePoint));
        return getWidth(glyph, glyph.length());
    }

    @FunctionalInterface
    interface GlyphConsumer {
        void accept(double x0, double y0, double x1, double y1,
                    float u0, float v0, float u1, float v1);

        default void accept(int index, int codePoint, double x0, double y0, double x1, double y1,
                            float u0, float v0, float u1, float v1) {
            accept(x0, y0, x1, y1, u0, v0, u1, v1);
        }
    }
}

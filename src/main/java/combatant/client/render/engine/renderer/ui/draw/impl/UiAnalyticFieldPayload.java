/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.draw.impl;

import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.ui.geometry.UiAnalyticFieldCoverage;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.uniform.MeshBuilder;

import java.util.Arrays;

/** Render-thread scratch for full PRIMITIVE field modes 1..3 and 5. Only prepared vertices escape.
 * The same coverage and raster support are used for plain paint and table-backed materials.
 */
public final class UiAnalyticFieldPayload implements UiAnalyticFieldCoverage.Sink {
    private static final int ISLAND = 1, ROUNDED_UNION = 2, SQUIRCLE_UNION = 3, ELLIPSE = 5;
    private final float[] words = new float[16];
    private UiRect bounds;
    private int mode, count, written;
    private float smoothing;
    private boolean describing, ready;

    public void prepare(UiAnalyticFieldCoverage geometry) {
        if (describing) throw new IllegalStateException("Reentrant field description");
        ready = false;
        bounds = geometry.bounds();
        if (!finiteRect(bounds) || bounds.width() <= 0f || bounds.height() <= 0f)
            throw new IllegalArgumentException("Invalid analytic field bounds");
        Arrays.fill(words, 0f);
        mode = count = written = 0;
        describing = true;
        try {
            geometry.describeField(this);
            if (mode == 0 || written != count) throw new IllegalArgumentException("Incomplete analytic field description");
            ready = true;
        } finally {
            describing = false;
        }
    }

    private static boolean finiteRect(UiRect rect) {
        return rect != null && Float.isFinite(rect.x()) && Float.isFinite(rect.y())
                && Float.isFinite(rect.width()) && Float.isFinite(rect.height());
    }

    private void begin(int mode, int count, float smoothing) {
        if (!describing || this.mode != 0) throw new IllegalStateException("Expected exactly one analytic field");
        if (!Float.isFinite(smoothing) || smoothing < 0f)
            throw new IllegalArgumentException("Invalid analytic field smoothing");
        this.mode = mode;
        this.count = count;
        this.smoothing = smoothing;
    }

    @Override public void islandBlob(float smoothing, int circleCount) {
        if (circleCount < 1 || circleCount > 4) throw new IllegalArgumentException("Field requires one to four circle sources");
        begin(ISLAND, circleCount, smoothing);
    }

    @Override public void circle(double centerX, double centerY, double radius) {
        if (!describing || mode != ISLAND || written >= count)
            throw new IllegalStateException("Unexpected circle source");
        int offset = written * 4;
        words[offset] = finiteWord(centerX - bounds.x());
        words[offset + 1] = finiteWord(centerY - bounds.y());
        words[offset + 2] = finiteWord(radius);
        if (radius < 0.0) throw new IllegalArgumentException("Negative circle radius");
        written++;
    }

    @Override public void ellipse(double centerX, double centerY, double radiusX, double radiusY) {
        begin(ELLIPSE, 1, 0f);
        words[0] = finiteWord(centerX - bounds.x());
        words[1] = finiteWord(centerY - bounds.y());
        words[2] = finiteWord(radiusX);
        words[3] = finiteWord(radiusY);
        if (words[2] <= 0f || words[3] <= 0f)
            throw new IllegalArgumentException("Ellipse requires positive representable radii");
        written = 1;
    }

    @Override public void roundedUnion(UiRect first, float firstRadius, UiRect second, float secondRadius, float smoothing) {
        union(ROUNDED_UNION, first, firstRadius, second, secondRadius, smoothing, 0f, Float.MAX_VALUE);
    }

    @Override public void squircleUnion(UiRect first, float firstExponent, UiRect second, float secondExponent, float smoothing) {
        union(SQUIRCLE_UNION, first, firstExponent, second, secondExponent, smoothing, 2f, 16f);
    }

    private void union(int mode, UiRect first, float a, UiRect second, float b, float smoothing, float min, float max) {
        begin(mode, 2, smoothing);
        if (!Float.isFinite(a) || !Float.isFinite(b) || a < min || b < min || a > max || b > max)
            throw new IllegalArgumentException("Invalid analytic field union parameters");
        box(first, 0);
        box(second, 4);
        words[8] = a;
        words[9] = b;
        written = 2;
    }

    private void box(UiRect box, int offset) {
        if (!finiteRect(box) || box.width() < 0f || box.height() < 0f)
            throw new IllegalArgumentException("Invalid analytic field source bounds");
        words[offset] = finiteWord((double) box.x() - bounds.x());
        words[offset + 1] = finiteWord((double) box.y() - bounds.y());
        words[offset + 2] = box.width();
        words[offset + 3] = box.height();
    }

    private static float finiteWord(double value) {
        float word = (float) value;
        if (!Float.isFinite(word)) throw new IllegalArgumentException("Field coordinate exceeds finite vertex representation");
        return word;
    }

    private void requirePrepared(float strokeWidth, boolean fill) {
        if (!ready || describing) throw new IllegalStateException("Analytic field is not prepared");
        if (!Float.isFinite(strokeWidth) || strokeWidth < 0f || (!fill && strokeWidth == 0f))
            throw new IllegalArgumentException("Invalid analytic field stroke");
    }

    private float flags(boolean fill) { return mode * 16f + (fill ? 1f : 2f); }
    private static double outset(float strokeWidth, boolean fill) { return (fill ? 0.0 : strokeWidth * 0.5) + 2.0; }

    public void submit(UiDrawContext context, UiPaint paint, int[] colors, float strokeWidth, boolean fill) {
        requirePrepared(strokeWidth, fill);
        UiMeshPaint.submitPrimitiveQuad(context, bounds, paint, colors, words, count, smoothing,
                strokeWidth, flags(fill), outset(strokeWidth, fill));
    }

    /** Append into a batch already admitted by the same table-paint lowering used for other shapes. */
    public void append(MeshBuilder mesh, double opacity, int[] colors, float strokeWidth, boolean fill) {
        requirePrepared(strokeWidth, fill);
        UiMeshPaint.appendPrimitiveQuad(mesh, opacity, bounds, colors, words, count, smoothing,
                strokeWidth, flags(fill), outset(strokeWidth, fill));
    }
}

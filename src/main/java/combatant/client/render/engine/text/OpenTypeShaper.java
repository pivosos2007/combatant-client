/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.text;

import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.font.TextAttribute;
import java.io.InputStream;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.text.Bidi;
import java.util.HashMap;
import java.util.Map;
import java.util.function.LongFunction;
import org.lwjgl.system.MemoryStack;

/**
 * Shapes Unicode into font-specific glyph IDs and positioned runs, in em units.
 *
 * <p>Uses the Java runtime OpenType layout engine (typically backed by HarfBuzz
 * in OpenJDK). This is not a codepoint-to-glyph substitution table: GSUB/GPOS,
 * kerning and bidi visual run order are resolved before atlas lookup. An atlas
 * must still contain the resulting glyph IDs; consumers must fall back when it
 * does not. The shaper owns no GPU resources; raster sizes of a face share its cache.</p>
 */
public final class OpenTypeShaper {
    private static final float EM_SIZE = 1024f;
    private static final FontRenderContext CONTEXT = new FontRenderContext(null, true, true);
    private final Font font;
    private final LineMetrics metrics;

    private OpenTypeShaper(Font font) {
        Map<TextAttribute, Object> attributes = new HashMap<>();
        attributes.put(TextAttribute.SIZE, EM_SIZE);
        attributes.put(TextAttribute.KERNING, TextAttribute.KERNING_ON);
        attributes.put(TextAttribute.LIGATURES, TextAttribute.LIGATURES_ON);
        this.font = font.deriveFont(attributes);
        var line = this.font.getLineMetrics("Hg", CONTEXT);
        metrics = new LineMetrics(line.getAscent() / EM_SIZE, line.getDescent() / EM_SIZE,
                line.getLeading() / EM_SIZE, line.getHeight() / EM_SIZE);
    }

    static OpenTypeShaper fromFont(Font font) {
        return new OpenTypeShaper(font);
    }

    public static OpenTypeShaper load(InputStream stream) {
        try (InputStream in = stream) {
            return new OpenTypeShaper(Font.createFont(Font.TRUETYPE_FONT, in));
        } catch (Exception | LinkageError exception) {
            return null; // Atlas-only faces and unsupported font formats keep their legacy path.
        }
    }

    LineMetrics metrics() { return metrics; }

    Font rasterFont(float size) { return font.deriveFont(size); }

    boolean isMissingGlyph(int glyphId) { return glyphId == font.getMissingGlyphCode(); }

    public boolean canDisplay(int codePoint) {
        return font.canDisplay(codePoint);
    }

    public synchronized int glyphId(int codePoint) {
        return ShapingFrameCache.glyphId(this, codePoint);
    }

    int resolveGlyphId(int codePoint) {
        int result = -1;
        if (Character.isValidCodePoint(codePoint) && font.canDisplay(codePoint)) {
            char[] text = Character.toChars(codePoint);
            GlyphVector glyphs = font.createGlyphVector(CONTEXT, text);
            if (glyphs.getNumGlyphs() > 0) {
                int glyph = glyphs.getGlyphCode(0);
                if (glyph > 0 && glyph < 0xFFFE) result = glyph;
            }
        }
        return result;
    }

    public synchronized ShapedRun shape(String text) {
        return ShapingFrameCache.shape(this, text == null ? "" : text);
    }

    synchronized Layout layout(String text, LongFunction<MemorySegment> allocate) {
        if (text.isEmpty()) return new Layout(text, MemorySegment.NULL, 0, 0, metrics);
        char[] chars = text.toCharArray();
        long ordinalBytes = Math.multiplyExact((long) chars.length + 1, Integer.BYTES);
        try (MemoryStack stack = MemoryStack.stackPush(); Arena scratch = Arena.ofConfined()) {
            // Large inputs spill into a scoped native allocation rather than overflowing the LWJGL stack.
            MemorySegment cpOrdinal = ordinalBytes + 8 <= stack.getPointer()
                    ? MemorySegment.ofBuffer(stack.mallocInt(chars.length + 1))
                    : scratch.allocate(ordinalBytes, Integer.BYTES);
            for (int i = 0, cpIndex = 0; i < chars.length; ) {
                int size = Character.charCount(Character.codePointAt(chars, i));
                for (int k = 0; k < size; k++) cpOrdinal.setAtIndex(ValueLayout.JAVA_INT, i + k, cpIndex);
                i += size;
                cpIndex++;
                cpOrdinal.setAtIndex(ValueLayout.JAVA_INT, i, cpIndex);
            }
            return layout(text, chars, cpOrdinal, allocate);
        }
    }

    private Layout layout(String text, char[] chars, MemorySegment cpOrdinal, LongFunction<MemorySegment> allocate) {
        Bidi bidi = new Bidi(text, Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT);
        int count = bidi.getRunCount();
        VisualRun[] runs = new VisualRun[count];
        byte[] levels = new byte[count];
        for (int i = 0; i < count; i++) {
            int level = bidi.getRunLevel(i);
            runs[i] = new VisualRun(bidi.getRunStart(i), bidi.getRunLimit(i), (level & 1) != 0);
            levels[i] = (byte) level;
        }
        Bidi.reorderVisually(levels, 0, runs, 0, count);
        GlyphVector[] vectors = new GlyphVector[count];
        int capacity = 0;
        int largestRun = 0;
        for (int r = 0; r < count; r++) {
            VisualRun run = runs[r];
            vectors[r] = font.layoutGlyphVector(CONTEXT, chars, run.start, run.end,
                    run.rtl ? Font.LAYOUT_RIGHT_TO_LEFT : Font.LAYOUT_LEFT_TO_RIGHT);
            int glyphs = vectors[r].getNumGlyphs();
            capacity = Math.addExact(capacity, glyphs);
            largestRun = Math.max(largestRun, glyphs);
        }
        MemorySegment data = capacity == 0 ? MemorySegment.NULL : allocate.apply((long) capacity * STRIDE);
        float[] positions = new float[Math.multiplyExact(Math.addExact(largestRun, 1), 2)];
        int written = 0;
        double cursor = 0.0;
        for (int r = 0; r < count; r++) {
            VisualRun run = runs[r];
            GlyphVector vector = vectors[r];
            int n = vector.getNumGlyphs();
            vector.getGlyphPositions(0, n + 1, positions);
            for (int i = 0; i < n; i++) {
                // Indices are UTF-16 offsets into the input; one glyph can represent a
                // multi-codepoint cluster and multiple glyphs may refer to one cluster.
                int at = Math.max(run.start, Math.min(run.end - 1, run.start + vector.getGlyphCharIndex(i)));
                int glyphId = vector.getGlyphCode(i);
                if (glyphId == 0xFFFE || glyphId == 0xFFFF) continue;
                int p = i * 2;
                double x = positions[p] / (double) EM_SIZE;
                double y = positions[p + 1] / (double) EM_SIZE;
                long offset = (long) written++ * STRIDE;
                data.set(ValueLayout.JAVA_INT, offset, glyphId);
                data.set(ValueLayout.JAVA_INT, offset + 4, Character.codePointAt(chars, at));
                data.set(ValueLayout.JAVA_INT, offset + 8, at);
                data.set(ValueLayout.JAVA_INT, offset + 12, cpOrdinal.getAtIndex(ValueLayout.JAVA_INT, at));
                data.set(ValueLayout.JAVA_DOUBLE, offset + 16, cursor + x);
                data.set(ValueLayout.JAVA_DOUBLE, offset + 24, y);
                data.set(ValueLayout.JAVA_DOUBLE, offset + 32, positions[p + 2] / (double) EM_SIZE - x);
                data.set(ValueLayout.JAVA_DOUBLE, offset + 40, positions[p + 3] / (double) EM_SIZE - y);
            }
            cursor += positions[n * 2] / (double) EM_SIZE;
        }
        return new Layout(text, written == 0 ? MemorySegment.NULL
                : data.asSlice(0, (long) written * STRIDE).asReadOnly(), written, cursor, metrics);
    }

    private record VisualRun(int start, int end, boolean rtl) { }

    private static final long STRIDE = 48;

    public record LineMetrics(double ascent, double descent, double leading, double lineHeight) { }

    record Layout(String text, MemorySegment data, int count, double advance, LineMetrics metrics) { }

    /** Borrowed immutable glyph data. The lease must close on the acquiring thread. */
    public static final class ShapedRun implements AutoCloseable {
        private final Layout layout;
        private final MemorySegment data;
        private final long address;
        private final Runnable release;
        private final Thread owner = Thread.currentThread();
        private boolean closed;

        ShapedRun(Layout layout, Runnable release) {
            this.layout = layout;
            this.release = release;
            MemorySegment segment = layout.data();
            this.data = segment;
            this.address = segment.isNative() ? segment.address() : 0L;
        }

        private void requireOpen() {
            if (closed || owner != Thread.currentThread()) throw new IllegalStateException("Shaped run lease is not active");
        }

        private long offset(int index) {
            requireOpen();
            if (index < 0 || index >= layout.count()) throw new IndexOutOfBoundsException(index);
            return (long) index * STRIDE;
        }

        private int intAt(long offset) {
            return address != 0L ? org.lwjgl.system.MemoryUtil.memGetInt(address + offset)
                    : data.get(ValueLayout.JAVA_INT, offset);
        }

        private double doubleAt(long offset) {
            return address != 0L ? org.lwjgl.system.MemoryUtil.memGetDouble(address + offset)
                    : data.get(ValueLayout.JAVA_DOUBLE, offset);
        }

        public String text() { requireOpen(); return layout.text(); }
        public int glyphCount() { requireOpen(); return layout.count(); }
        public double advance() { requireOpen(); return layout.advance(); }
        public LineMetrics metrics() { requireOpen(); return layout.metrics(); }
        public int glyphId(int i) { return intAt(offset(i)); }
        public int codePoint(int i) { return intAt(offset(i) + 4); }
        public int cluster(int i) { return intAt(offset(i) + 8); }
        public int codePointIndex(int i) { return intAt(offset(i) + 12); }
        public double x(int i) { return doubleAt(offset(i) + 16); }
        public double y(int i) { return doubleAt(offset(i) + 24); }
        public double advanceX(int i) { return doubleAt(offset(i) + 32); }
        public double advanceY(int i) { return doubleAt(offset(i) + 40); }

        // Package-internal tight loops validate the lease once through glyphCount()/advance().
        int rawGlyphId(int i) { return intAt((long) i * STRIDE); }
        int rawCodePoint(int i) { return intAt((long) i * STRIDE + 4); }
        int rawCodePointIndex(int i) { return intAt((long) i * STRIDE + 12); }
        double rawX(int i) { return doubleAt((long) i * STRIDE + 16); }
        double rawY(int i) { return doubleAt((long) i * STRIDE + 24); }

        @Override public void close() {
            if (closed) return;
            requireOpen();
            closed = true;
            release.run();
        }
    }
}

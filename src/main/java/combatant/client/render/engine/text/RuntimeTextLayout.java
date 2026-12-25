/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.text;

import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.RenderWarpStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import org.lwjgl.system.MemoryStack;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.text.Bidi;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.IntToDoubleFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Runtime text normalization, grapheme boundaries and renderer-based layout metrics.
 *
 * <p>The important invariant is that screen layout is measured through the same
 * {@link TextRenderer} (including its language fallback) and at the same scale
 * that will draw it. World billboard callers must keep using
 * {@link WorldTextRenderer}, whose metrics match its direct glyph backend.</p>
 */
public enum RuntimeTextLayout {
    ;

    private static final Pattern GRAPHEME_CLUSTER = Pattern.compile("\\X");

    private static boolean simpleGrapheme(char c) {
        return c >= 0x20 && c <= 0x7E || c >= 0x0400 && c <= 0x0481
                || c >= 0x048A && c <= 0x052F;
    }

    private static boolean simpleGraphemeText(String text, int end) {
        for (int i = 0; i < end; i++) if (!simpleGrapheme(text.charAt(i))) return false;
        return true;
    }

    public static int safeUtf16End(String text, int requestedLength) {
        int end = Math.max(0, Math.min(requestedLength, text.length()));
        if (end == 0 || end == text.length()) return end;
        if (simpleGraphemeText(text, text.length())) return end;
        Matcher matcher = GRAPHEME_CLUSTER.matcher(text);
        int boundary = 0;
        while (matcher.find() && matcher.end() <= end) boundary = matcher.end();
        return boundary;
    }

    public static int previousClusterStart(String text, int offset) {
        int end = Math.max(0, Math.min(offset, text.length()));
        return end == 0 ? 0 : safeUtf16End(text, end - 1);
    }

    public static int ceilClusterEnd(String text, int offset) {
        int end = Math.max(0, Math.min(offset, text.length()));
        int floor = safeUtf16End(text, end);
        return floor == end ? end : nextClusterEnd(text, floor);
    }

    /** The supplied start must be a grapheme boundary in text. */
    public static int nextClusterEnd(String text, int start) {
        if (start < 0 || start >= text.length()) return text.length();
        int next = start + 1;
        if (simpleGrapheme(text.charAt(start)) && (next == text.length() || simpleGrapheme(text.charAt(next)))) {
            return next;
        }
        Matcher matcher = GRAPHEME_CLUSTER.matcher(text).region(start, text.length());
        return matcher.lookingAt() ? matcher.end() : start + Character.charCount(text.codePointAt(start));
    }

    public static int[] clusterEnds(String text) {
        int[] ends = new int[text.length()];
        if (simpleGraphemeText(text, text.length())) {
            for (int i = 0; i < ends.length; i++) ends[i] = i + 1;
            return ends;
        }
        Matcher matcher = GRAPHEME_CLUSTER.matcher(text);
        int count = 0;
        while (matcher.find()) ends[count++] = matcher.end();
        return Arrays.copyOf(ends, count);
    }

    public record RasterContext(double pixelDensity, ViewportContext.ProjectionMode mode, boolean warped) { }

    public static RasterContext rasterContext() {
        return new RasterContext(FontRasterSelection.activePixelDensity(), ViewportContext.activeMode(), RenderWarpStack.active());
    }

    public static CaretLayout carets(TextRenderer renderer, String text, double scale) {
        if (renderer == null) return prefixCarets(text, end -> 0);
        boolean started = !renderer.isBuilding();
        if (started) renderer.begin(scale, true, false);
        try {
            return renderer.caretLayout(text);
        } finally {
            if (started) renderer.end();
        }
    }

    static CaretLayout prefixCarets(String text, IntToDoubleFunction measure) {
        int[] ends = clusterEnds(text);
        float[] leading = new float[ends.length];
        float[] trailing = new float[ends.length];
        float width = 0;
        for (int i = 0; i < ends.length; i++) {
            leading[i] = width;
            width = (float) finiteNonNegative(measure.applyAsDouble(ends[i]));
            trailing[i] = width;
        }
        return new CaretLayout(ends, leading, trailing, width);
    }

    static CaretLayout shapedCarets(OpenTypeShaper.ShapedRun run, double scale) {
        String text = run.text();
        int[] ends = clusterEnds(text);
        int count = ends.length;
        if (count == 0) return new CaretLayout(ends, new float[0], new float[0], 0);
        long bytes = (long) count * CARET_SCRATCH_STRIDE;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            if (bytes + 8 <= stack.getPointer()) {
                MemorySegment scratch = MemorySegment.ofBuffer(stack.malloc(8, (int) bytes)).fill((byte) 0);
                return shapedCarets(run, scale, ends, scratch);
            }
            try (Arena arena = Arena.ofConfined()) {
                return shapedCarets(run, scale, ends, arena.allocate(bytes, 8));
            }
        }
    }

    // Per-grapheme scratch: advance (double), visual order (int), level and mapped flag (bytes).
    private static final long CARET_SCRATCH_STRIDE = 16;

    private static long scratchOffset(int cluster) { return cluster * CARET_SCRATCH_STRIDE; }

    private static int visualIndex(MemorySegment scratch, int index) {
        return scratch.get(ValueLayout.JAVA_INT, scratchOffset(index) + 8);
    }

    private static int visualLevel(MemorySegment scratch, int index) {
        return scratch.get(ValueLayout.JAVA_BYTE, scratchOffset(visualIndex(scratch, index)) + 12);
    }

    private static CaretLayout shapedCarets(OpenTypeShaper.ShapedRun run, double scale, int[] ends,
                                            MemorySegment scratch) {
        int count = ends.length;
        for (int i = 0, glyphs = run.glyphCount(); i < glyphs; i++) {
            int cluster = Arrays.binarySearch(ends, run.cluster(i) + 1);
            if (cluster < 0) cluster = -cluster - 1;
            long at = scratchOffset(cluster);
            double advance = scratch.get(ValueLayout.JAVA_DOUBLE, at) + run.advanceX(i) * scale;
            scratch.set(ValueLayout.JAVA_DOUBLE, at, advance);
            scratch.set(ValueLayout.JAVA_BYTE, at + 13, (byte) 1);
        }

        String text = run.text();
        Bidi bidi = simpleGraphemeText(text, text.length()) ? null : new Bidi(text, Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT);
        int highest = 0, lowestOdd = Integer.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            int level = bidi == null ? 0 : bidi.getLevelAt(i == 0 ? 0 : ends[i - 1]);
            long at = scratchOffset(i);
            scratch.set(ValueLayout.JAVA_BYTE, at + 12, (byte) level);
            scratch.set(ValueLayout.JAVA_INT, at + 8, i);
            highest = Math.max(highest, level);
            if ((level & 1) != 0) lowestOdd = Math.min(lowestOdd, level);
        }
        // A ligature may cover several graphemes without exposing internal caret positions.
        for (int start = 0; start < count; ) {
            long at = scratchOffset(start);
            int end = start + 1;
            if (scratch.get(ValueLayout.JAVA_BYTE, at + 13) != 0) {
                byte level = scratch.get(ValueLayout.JAVA_BYTE, at + 12);
                while (end < count && scratch.get(ValueLayout.JAVA_BYTE, scratchOffset(end) + 13) == 0
                        && scratch.get(ValueLayout.JAVA_BYTE, scratchOffset(end) + 12) == level) end++;
                double advance = Math.max(0, scratch.get(ValueLayout.JAVA_DOUBLE, at)) / (end - start);
                for (int i = start; i < end; i++) scratch.set(ValueLayout.JAVA_DOUBLE, scratchOffset(i), advance);
            }
            start = end;
        }
        for (int level = highest; level >= lowestOdd; level--) {
            for (int start = 0; start < count; ) {
                if (visualLevel(scratch, start) < level) { start++; continue; }
                int end = start + 1;
                while (end < count && visualLevel(scratch, end) >= level) end++;
                for (int a = start, b = end - 1; a < b; a++, b--) {
                    int tmp = visualIndex(scratch, a);
                    scratch.set(ValueLayout.JAVA_INT, scratchOffset(a) + 8, visualIndex(scratch, b));
                    scratch.set(ValueLayout.JAVA_INT, scratchOffset(b) + 8, tmp);
                }
                start = end;
            }
        }
        double total = 0;
        for (int i = 0; i < count; i++) total += Math.max(0, scratch.get(ValueLayout.JAVA_DOUBLE, scratchOffset(i)));
        float width = (float) finiteNonNegative(run.advance() * scale);
        double factor = total > 0 ? width / total : 0;
        float[] leading = new float[count];
        float[] trailing = new float[count];
        double x = 0;
        for (int i = 0; i < count; i++) {
            int index = visualIndex(scratch, i);
            long at = scratchOffset(index);
            float left = (float) x;
            x += Math.max(0, scratch.get(ValueLayout.JAVA_DOUBLE, at)) * factor;
            float right = (float) x;
            boolean rtl = (scratch.get(ValueLayout.JAVA_BYTE, at + 12) & 1) != 0;
            leading[index] = rtl ? right : left;
            trailing[index] = rtl ? left : right;
        }
        return new CaretLayout(ends, leading, trailing, width);
    }

    static final class LinearCarets {
        private final int[] ends;
        private final float[] leading, trailing;
        private final double scale;
        private int count;
        private float width;

        LinearCarets(String text, double scale) {
            ends = clusterEnds(text);
            leading = new float[ends.length];
            trailing = new float[ends.length];
            this.scale = scale;
        }

        void advance(int offset, double cumulative) {
            if (count < ends.length && ends[count] == offset) {
                leading[count] = width;
                width = (float) finiteNonNegative(cumulative * scale);
                trailing[count++] = width;
            }
        }

        CaretLayout build() {
            if (count != ends.length) throw new IllegalStateException("Incomplete linear caret layout");
            return new CaretLayout(ends, leading, trailing, width);
        }
    }

    public static final class CaretBuilder {
        private final String text;
        private int[] ends;
        private float[] leading, trailing;
        private int count;
        private float width;
        private CaretLayout direct;

        public CaretBuilder(String text) { this.text = text; }

        public void append(CaretLayout run, int start) {
            if (direct != null || start < 0 || start > text.length()) throw new IllegalStateException("Invalid text run order");
            if (count == 0 && start == 0 && run.ends.length > 0 && run.ends[run.ends.length - 1] == text.length()) {
                direct = run;
                return;
            }
            if (ends == null) {
                ends = clusterEnds(text);
                leading = new float[ends.length];
                trailing = new float[ends.length];
            }
            for (int i = 0; i < run.ends.length; i++, count++) {
                if (count >= ends.length || ends[count] != start + run.ends[i]) throw new IllegalStateException("Invalid text run boundary");
                leading[count] = width + run.leading[i];
                trailing[count] = width + run.trailing[i];
            }
            width += run.width;
        }

        public void appendInline(int start, int end, float advance) {
            if (start < 0 || end <= start || end > text.length() || safeUtf16End(text, start) != start
                    || nextClusterEnd(text, start) != end || !Float.isFinite(advance) || advance < 0f) {
                throw new IllegalArgumentException("Invalid inline grapheme geometry");
            }
            append(new CaretLayout(new int[]{end - start}, new float[]{0f},
                    new float[]{advance}, advance), start);
        }

        public CaretLayout build() {
            if (direct != null) return direct;
            if (ends == null && text.isEmpty()) return new CaretLayout(new int[0], new float[0], new float[0], 0);
            if (ends == null || count != ends.length) throw new IllegalStateException("Incomplete caret layout");
            return new CaretLayout(ends, leading, trailing, width);
        }
    }

    /** Detached grapheme geometry. No reference to a native glyph lease or atlas is retained. */
    public static final class CaretLayout {
        private final int[] ends;
        private final float[] leading, trailing;
        private final float width;

        private CaretLayout(int[] ends, float[] leading, float[] trailing, float width) {
            this.ends = ends;
            this.leading = leading;
            this.trailing = trailing;
            this.width = width;
        }

        public float width() { return width; }

        public float advanceBetween(int start, int end) {
            if (end <= start) return 0f;
            int i = Arrays.binarySearch(ends, start);
            i = i >= 0 ? i + 1 : -i - 1;
            float advance = 0f;
            for (; i < ends.length && (i == 0 || ends[i - 1] < end); i++) {
                advance += Math.abs(trailing[i] - leading[i]);
            }
            return advance;
        }

        public float position(int offset) { return position(offset, false); }

        public float position(int offset, boolean leadingAffinity) {
            if (ends.length == 0) return 0;
            int i = Arrays.binarySearch(ends, offset);
            if (i < 0) i = -i - 2;
            if (i < 0) return leading[0];
            if (leadingAffinity && i + 1 < ends.length) return leading[i + 1];
            return trailing[Math.min(i, ends.length - 1)];
        }

        public Hit hit(float x) {
            Hit nearest = new Hit(0, true);
            float distance = Float.POSITIVE_INFINITY;
            for (int i = 0; i < ends.length; i++) {
                float a = Math.abs(x - leading[i]), b = Math.abs(x - trailing[i]);
                int start = i == 0 ? 0 : ends[i - 1];
                if (x > Math.min(leading[i], trailing[i]) && x < Math.max(leading[i], trailing[i])) {
                    return a <= b ? new Hit(start, true) : new Hit(ends[i], false);
                }
                if (a < distance) { distance = a; nearest = new Hit(start, true); }
                if (b < distance) { distance = b; nearest = new Hit(ends[i], false); }
            }
            return nearest;
        }

        public record Hit(int offset, boolean leadingAffinity) { }

        public void selection(int start, int end, SelectionVisitor visitor) {
            if (end <= start) return;
            float left = 0, right = 0;
            boolean pending = false;
            for (int i = 0; i < ends.length; i++) {
                if (ends[i] <= start) continue;
                if (i > 0 && ends[i - 1] >= end) break;
                float a = Math.min(leading[i], trailing[i]);
                float b = Math.max(leading[i], trailing[i]);
                if (b <= a) continue;
                if (pending && a <= right && b >= left) {
                    left = Math.min(left, a); right = Math.max(right, b);
                } else {
                    if (pending) visitor.visit(left, right);
                    left = a; right = b; pending = true;
                }
            }
            if (pending) visitor.visit(left, right);
        }
    }

    @FunctionalInterface
    public interface SelectionVisitor {
        void visit(float left, float right);
    }

    public static String ellipsize(TextRenderer renderer, String text, double maxWidth,
                                   boolean shadow, String suffix, boolean forceSuffix) {
        if (!forceSuffix && renderer.getWidth(text, shadow) <= maxWidth) return text;
        int[] ends = clusterEnds(text);
        int low = 0, high = ends.length;
        while (low < high) {
            int mid = (low + high + 1) >>> 1;
            String candidate = text.substring(0, ends[mid - 1]) + suffix;
            if (renderer.getWidth(candidate, shadow) <= maxWidth) low = mid;
            else high = mid - 1;
        }
        return low == 0 ? suffix : text.substring(0, ends[low - 1]) + suffix;
    }

    static <T> double visitClusterRuns(String text, int end, Function<String, T> selector, RunVisitor<T> visitor) {
        if (end <= 0) return 0.0;
        double result = 0.0;
        int runStart = 0;
        T runRenderer = null;
        if (simpleGraphemeText(text, end)) {
            for (int offset = 0; offset < end; ) {
                int next = offset + Character.charCount(text.codePointAt(offset));
                T renderer = selector.apply(text.substring(offset, next));
                if (offset > runStart && !Objects.equals(runRenderer, renderer)) {
                    result += visitor.visit(runRenderer, runStart, offset);
                    runStart = offset;
                }
                runRenderer = renderer;
                offset = next;
            }
        } else {
            Matcher matcher = GRAPHEME_CLUSTER.matcher(text);
            matcher.region(0, end);
            while (matcher.find()) {
                int clusterStart = matcher.start();
                T renderer = selector.apply(text.substring(clusterStart, matcher.end()));
                if (clusterStart > runStart && !Objects.equals(runRenderer, renderer)) {
                    result += visitor.visit(runRenderer, runStart, clusterStart);
                    runStart = clusterStart;
                }
                runRenderer = renderer;
            }
        }
        return runStart < end ? result + visitor.visit(runRenderer, runStart, end) : result;
    }

    static boolean mayContainMultiCodepointGraphemes(String text, int end) {
        for (int i = 0; i < end; ) {
            int cp = text.codePointAt(i);
            int type = Character.getType(cp);
            if (type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
                    || type == Character.ENCLOSING_MARK || cp == 0x200C || cp == 0x200D
                    || (cp >= 0x1F1E6 && cp <= 0x1F1FF)
                    || (cp >= 0x1F3FB && cp <= 0x1F3FF)
                    || (cp >= 0x1100 && cp <= 0x11FF)
                    || (cp >= 0xFE00 && cp <= 0xFE0F)
                    || (cp >= 0xE0020 && cp <= 0xE007F)
                    || (cp >= 0xE0100 && cp <= 0xE01EF)) return true;
            i += Character.charCount(cp);
        }
        if (!simpleGraphemeText(text, end)) {
            Matcher matcher = GRAPHEME_CLUSTER.matcher(text).region(0, end);
            while (matcher.find()) {
                if (matcher.end() - matcher.start() > Character.charCount(text.codePointAt(matcher.start()))) return true;
            }
        }
        return false;
    }

    @FunctionalInterface
    interface RunVisitor<T> {
        double visit(T renderer, int start, int end);
    }

    public static String singleLine(String value) {
        if (value == null || value.isEmpty()) return "";

        StringBuilder out = null;
        int previous = -1;
        for (int offset = 0; offset < value.length(); ) {
            int codePoint = value.codePointAt(offset);
            int count = Character.charCount(codePoint);
            boolean separator = codePoint == '\r'
                    || codePoint == '\n'
                    || codePoint == '\t'
                    || Character.getType(codePoint) == Character.LINE_SEPARATOR
                    || Character.getType(codePoint) == Character.PARAGRAPH_SEPARATOR;
            boolean unsafeControl = Character.isISOControl(codePoint) && !separator;
            boolean unsafeFormat = Character.getType(codePoint) == Character.FORMAT
                    && codePoint != 0x200C
                    && codePoint != 0x200D;

            if (separator || unsafeControl || unsafeFormat) {
                if (out == null) {
                    out = new StringBuilder(value.length());
                    out.append(value, 0, offset);
                }
                if (separator && previous != ' ' && !out.isEmpty()) {
                    out.append(' ');
                    previous = ' ';
                }
            } else {
                if (out != null) out.appendCodePoint(codePoint);
                previous = codePoint;
            }
            offset += count;
        }
        return out == null ? value : out.toString();
    }


    /**
     * Sanitizes runtime text while preserving explicit line boundaries for UI wrapping.
     * Tabs become spaces; unsafe control/format code points are removed.
     */
    public static String multiLine(String value) {
        if (value == null || value.isEmpty()) return "";

        StringBuilder out = new StringBuilder(value.length());
        for (int offset = 0; offset < value.length(); ) {
            int codePoint = value.codePointAt(offset);
            int count = Character.charCount(codePoint);
            int type = Character.getType(codePoint);
            boolean lineBreak = codePoint == '\r' || codePoint == '\n'
                    || type == Character.LINE_SEPARATOR || type == Character.PARAGRAPH_SEPARATOR;
            boolean tab = codePoint == '\t';
            boolean unsafeControl = Character.isISOControl(codePoint) && !lineBreak && !tab;
            boolean unsafeFormat = type == Character.FORMAT && codePoint != 0x200C && codePoint != 0x200D;

            if (lineBreak) {
                out.append('\n');
                // Treat CRLF as one authored line break, but preserve repeated independent breaks.
                if (codePoint == '\r' && offset + count < value.length()
                        && value.codePointAt(offset + count) == '\n') {
                    offset += Character.charCount('\n');
                }
            } else if (tab) {
                // Tabs are normalized to a stable logical-space representation for predictable metrics.
                out.append("    ");
            } else if (!unsafeControl && !unsafeFormat) {
                out.appendCodePoint(codePoint);
            }
            offset += count;
        }
        return out.toString();
    }

    public static Component singleLine(Component value) {
        if (value == null) return Component.empty();
        MutableComponent out = Component.empty();
        boolean[] hasOutput = {false};
        boolean[] pendingSpace = {false};
        value.visitWithoutResult((style, text) -> {
            if (text == null || text.isEmpty()) return java.util.Optional.empty();
            StringBuilder safe = new StringBuilder(text.length() + 1);
            for (int offset = 0; offset < text.length(); ) {
                int codePoint = text.codePointAt(offset);
                int type = Character.getType(codePoint);
                boolean separator = codePoint == '\r' || codePoint == '\n' || codePoint == '\t'
                        || type == Character.LINE_SEPARATOR || type == Character.PARAGRAPH_SEPARATOR;
                boolean unsafeControl = Character.isISOControl(codePoint) && !separator;
                boolean unsafeFormat = type == Character.FORMAT && codePoint != 0x200C && codePoint != 0x200D;
                if (separator) {
                    pendingSpace[0] = hasOutput[0];
                } else if (!unsafeControl && !unsafeFormat) {
                    if (pendingSpace[0] && codePoint != ' ') safe.append(' ');
                    safe.appendCodePoint(codePoint);
                    hasOutput[0] = true;
                    pendingSpace[0] = false;
                }
                offset += Character.charCount(codePoint);
            }
            if (!safe.isEmpty()) {
                out.append(Component.literal(safe.toString()).setStyle(style != null ? style : Style.EMPTY));
            }
            return java.util.Optional.empty();
        }, Style.EMPTY);
        return out;
    }

    public static Metrics measure(TextRenderer renderer, String value, double scale, boolean shadow) {
        String text = singleLine(value);
        if (renderer == null) return new Metrics(text, 0.0, 0.0);

        boolean started = !renderer.isBuilding();
        if (started) renderer.begin(scale, true, false);
        try {
            double width = finiteNonNegative(renderer.getWidth(text, shadow));
            double height = finiteNonNegative(renderer.getHeight(shadow));
            return new Metrics(text, width, height);
        } finally {
            if (started && renderer.isBuilding()) renderer.end();
        }
    }

    public static double width(TextRenderer renderer, String value, double scale, boolean shadow) {
        return measure(renderer, value, scale, shadow).width();
    }

    public static double height(TextRenderer renderer, double scale, boolean shadow) {
        return measure(renderer, "Ag", scale, shadow).height();
    }

    private static double finiteNonNegative(double value) {
        return Double.isFinite(value) && value > 0.0 ? value : 0.0;
    }

    public record Metrics(String text, double width, double height) {
    }
}

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.style;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Parsed sparse Grid overrides. Missing or null fields inherit the corresponding base style. */
record UiGridInline(List<UiGridTrack> columns, List<UiGridTrack> rows,
                    int row, int column, int rowSpan, int columnSpan) {
    private static final int UNSET = Integer.MIN_VALUE;
    private static final int MAX_TRACKS = UiGridTemplate.MAX_TRACKS;
    private static final int MAX_TOKEN_LENGTH = 96;
    private static final int MAX_TEMPLATE_LENGTH = MAX_TRACKS * (MAX_TOKEN_LENGTH + 1);
    private static final Pattern DECIMAL = Pattern.compile("[0-9]+(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?");

    static UiGridInline parse(Map<String, ?> values) {
        List<UiGridTrack> columns = tracks(values.get("gridtemplatecolumns"), "gridTemplateColumns");
        List<UiGridTrack> rows = tracks(values.get("gridtemplaterows"), "gridTemplateRows");
        int row = index(values.get("gridrow"), "gridRow", false);
        int column = index(values.get("gridcolumn"), "gridColumn", false);
        int rowSpan = index(values.get("rowspan"), "rowSpan", true);
        int columnSpan = index(values.get("columnspan"), "columnSpan", true);
        if (columns == null && rows == null && row == UNSET && column == UNSET
                && rowSpan == UNSET && columnSpan == UNSET) return null;
        if (columns != null && columns.isEmpty() && rows != null && !rows.isEmpty()) {
            throw invalid("gridTemplateRows", "cannot declare tracks when columns are none");
        }
        // Validate authored coordinate/span combinations before resolving inherited fields.
        validateAxis(row, rowSpan, "gridRow/rowSpan");
        validateAxis(column, columnSpan, "gridColumn/columnSpan");
        return new UiGridInline(columns, rows, row, column, rowSpan, columnSpan);
    }

    void apply(UiStyle.Builder builder, UiStyle base) {
        if (columns != null || rows != null) {
            UiGridTemplate inherited = base.grid();
            if (columns != null && columns.isEmpty()) {
                builder.grid(null);
            } else {
                List<UiGridTrack> nextColumns = columns != null ? columns : inherited == null ? List.of() : inherited.columns();
                List<UiGridTrack> nextRows = rows != null ? rows : inherited == null ? List.of() : inherited.rows();
                if (nextColumns.isEmpty()) {
                    if (!nextRows.isEmpty()) throw invalid("gridTemplateRows", "requires a column template");
                } else if (inherited == null || !nextColumns.equals(inherited.columns()) || !nextRows.equals(inherited.rows())) {
                    builder.grid(new UiGridTemplate(nextColumns, nextRows));
                }
            }
        }
        if (row != UNSET || column != UNSET || rowSpan != UNSET || columnSpan != UNSET) {
            UiGridPlacement inherited = base.gridPlacement();
            int r = or(row, inherited.row()), c = or(column, inherited.column());
            int rs = or(rowSpan, inherited.rowSpan()), cs = or(columnSpan, inherited.columnSpan());
            if (r != inherited.row() || c != inherited.column() || rs != inherited.rowSpan() || cs != inherited.columnSpan()) {
                validateAxis(r, rs, "gridRow/rowSpan");
                validateAxis(c, cs, "gridColumn/columnSpan");
                builder.gridPlacement(new UiGridPlacement(r, c, rs, cs));
            }
        }
    }

    private static int or(int authored, int inherited) { return authored == UNSET ? inherited : authored; }

    private static void validateAxis(int index, int span, String key) {
        if (index >= 0 && span > 0 && index > MAX_TRACKS - span) {
            throw invalid(key, "coordinate plus span exceeds track limit");
        }
    }

    private static int index(Object raw, String key, boolean span) {
        if (raw == null) return UNSET;
        if (!span && "auto".equals(raw)) return UiGridPlacement.AUTO_INDEX;
        if (raw instanceof Number number) {
            try {
                int value;
                if (number instanceof BigInteger big) value = big.intValueExact();
                else if (number instanceof BigDecimal decimal) value = decimal.intValueExact();
                else {
                    double d = number.doubleValue();
                    if (!Double.isFinite(d) || d != (int) d) throw new ArithmeticException();
                    value = (int) d;
                }
                if (span ? value >= 1 && value <= MAX_TRACKS : value >= 0 && value < MAX_TRACKS) return value;
            } catch (ArithmeticException ignored) {
            }
        }
        throw invalid(key, span ? "must be an integer in [1, " + MAX_TRACKS + "]"
                : "must be auto or an integer in [0, " + (MAX_TRACKS - 1) + "]");
    }

    /** Parses whitespace-separated track tokens. The sole token none denotes an explicit empty template. */
    private static List<UiGridTrack> tracks(Object raw, String key) {
        if (raw == null) return null;
        if (!(raw instanceof String text) || text.length() > MAX_TEMPLATE_LENGTH) {
            throw invalid(key, "must be a bounded track string");
        }
        int length = text.length(), i = 0;
        while (i < length && Character.isWhitespace(text.charAt(i))) i++;
        if (i == length) throw invalid(key, "requires at least one track or none");
        if (text.startsWith("none", i)) {
            int end = i + 4;
            while (end < length && Character.isWhitespace(text.charAt(end))) end++;
            if (end == length) return List.of();
        }
        ArrayList<UiGridTrack> tracks = new ArrayList<>();
        while (i < length) {
            int start = i;
            while (i < length && !Character.isWhitespace(text.charAt(i))) {
                if (++i - start > MAX_TOKEN_LENGTH) throw invalid(key, "track token too long");
            }
            if (tracks.size() == MAX_TRACKS) throw invalid(key, "too many tracks");
            tracks.add(track(text.substring(start, i), key));
            while (i < length && Character.isWhitespace(text.charAt(i))) i++;
        }
        return List.copyOf(tracks);
    }

    private static UiGridTrack track(String token, String key) {
        if (token.equals("auto")) return UiGridTrack.AUTO;
        if (token.startsWith("minmax(") && token.endsWith(")")) {
            int comma = token.indexOf(',', 7);
            if (comma < 0) throw invalid(key, "minmax requires two arguments");
            float min = decimal(token.substring(7, comma), key);
            String upper = token.substring(comma + 1, token.length() - 1);
            if (upper.equals("auto")) return UiGridTrack.minmax(min, Float.POSITIVE_INFINITY);
            if (upper.endsWith("fr")) return fraction(min, upper, key);
            float max = decimal(upper, key);
            if (max < min) throw invalid(key, "minmax maximum is smaller than minimum");
            return UiGridTrack.minmax(min, max);
        }
        if (token.endsWith("fr")) return fraction(0.0f, token, key);
        return UiGridTrack.fixed(decimal(token, key));
    }

    private static UiGridTrack fraction(float min, String token, String key) {
        float value = decimal(token.substring(0, token.length() - 2), key);
        if (value <= 0.0f) throw invalid(key, "fractional weight must be positive");
        return UiGridTrack.minmaxFr(min, value);
    }

    private static float decimal(String text, String key) {
        if (!DECIMAL.matcher(text).matches()) throw invalid(key, "invalid track number");
        double value = Double.parseDouble(text);
        float converted = (float) value;
        if (!Float.isFinite(converted) || value > Float.MAX_VALUE || (converted == 0.0f && value > 0.0)) {
            throw invalid(key, "track number outside finite float range");
        }
        // A nonzero decimal may underflow even binary64. Zero is otherwise a legal fixed track.
        if (converted == 0.0f) {
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c == 'e' || c == 'E') break;
                if (c >= '1' && c <= '9') throw invalid(key, "track number underflows float range");
            }
        }
        return converted;
    }

    private static IllegalArgumentException invalid(String key, String reason) {
        return new IllegalArgumentException("UI inline style '" + key + "' " + reason + ".");
    }
}

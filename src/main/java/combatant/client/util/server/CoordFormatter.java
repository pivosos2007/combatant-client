/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.server;

import java.util.Locale;

/**
 * Formats world coordinates as locale-independent text without reading game state.
 * Formatting does not send chat messages or execute commands.
 */
public final class CoordFormatter {

    private CoordFormatter() {
    }

    /** Output layout; all layouts except {@link #XZ} include the vertical coordinate. */
    public enum Format {
        /** {@code 12 64 -30} */
        SPACES,
        /** {@code 12, 64, -30} */
        COMMAS,
        /** {@code [12, 64, -30]} */
        BRACKETS,
        /** {@code X: 12 Y: 64 Z: -30} */
        LABELED,
        /** {@code 12 -30} (no height) */
        XZ,
        /** {@code /tp 12 64 -30}; omits the dimension label. */
        TELEPORT_COMMAND
    }

    /**
     * Formats a position using the selected layout and numeric precision.
     * Non-positive precision floors coordinates to whole blocks, including negative values;
     * positive precision is capped at six fractional digits and uses the root locale.
     * Supply finite coordinates in the world coordinate range.
     *
     * @param format the output layout
     * @param x the horizontal X coordinate in blocks
     * @param y the vertical coordinate in blocks, omitted from the XZ layout
     * @param z the horizontal Z coordinate in blocks
     * @param decimals requested fractional digits
     * @param dimension optional dimension label; null or blank omits it
     * @return formatted text with a stripped dimension label in parentheses, except for teleport commands
     * @throws NullPointerException if the format is null
     */
    public static String format(Format format, double x, double y, double z, int decimals, String dimension) {
        String sx = number(x, decimals);
        String sy = format == Format.XZ ? null : number(y, decimals);
        String sz = number(z, decimals);
        String body = switch (format) {
            case SPACES -> sx + " " + sy + " " + sz;
            case COMMAS -> sx + ", " + sy + ", " + sz;
            case BRACKETS -> "[" + sx + ", " + sy + ", " + sz + "]";
            case LABELED -> "X: " + sx + " Y: " + sy + " Z: " + sz;
            case XZ -> sx + " " + sz;
            case TELEPORT_COMMAND -> "/tp " + sx + " " + sy + " " + sz;
        };
        if (dimension == null || dimension.isBlank() || format == Format.TELEPORT_COMMAND) return body;
        return body + " (" + dimension.strip() + ")";
    }

    /** Floors before integer conversion or formats with at most six fractional digits. */
    static String number(double value, int decimals) {
        if (decimals <= 0) return Long.toString((long) Math.floor(value));
        return String.format(Locale.ROOT, "%." + Math.min(decimals, 6) + "f", value);
    }
}

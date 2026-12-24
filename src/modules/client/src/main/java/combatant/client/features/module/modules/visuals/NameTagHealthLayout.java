/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

/** Local nameplate metrics in the logical units of the corresponding text backend. */
record NameTagHealthLayout(double scale, double nameGap, double width, double numberX,
                           double numberY, double heartY, double lineHeight, boolean hasHeart) {
    static final String HEART_GLYPH = "A";
    static final int HEART_COLOR = 0xFFFF5A6E;
    static final double HEALTH_SCALE = 6.0 / 7.0;
    static final NameTagHealthLayout EMPTY = new NameTagHealthLayout(0, 0, 0, 0, 0, 0, 0, false);

    static NameTagHealthLayout measure(double nameHeight, double scale, double numberWidth,
                                       double numberHeight, double heartWidth) {
        if (!Double.isFinite(nameHeight) || nameHeight <= 0.0
                || !Double.isFinite(scale) || scale <= 0.0
                || !Double.isFinite(numberWidth) || numberWidth <= 0.0
                || !Double.isFinite(numberHeight) || numberHeight <= 0.0) return EMPTY;
        double unit = nameHeight / 7.0;
        boolean hasHeart = Double.isFinite(heartWidth) && heartWidth > 0.0;
        double numberX = hasHeart ? heartWidth + 2.0 * unit : 0.0;
        double numberY = Math.max(0.0, (nameHeight - numberHeight) * 0.5);
        double heartY = numberY;
        return new NameTagHealthLayout(scale, 3.0 * unit, numberX + numberWidth, numberX,
                numberY, heartY, numberHeight, hasHeart);
    }
}

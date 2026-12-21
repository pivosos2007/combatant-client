/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.style;

/** Zero-based cell origin and positive rectangular span; -1 makes that axis automatic. */
public record UiGridPlacement(int row, int column, int rowSpan, int columnSpan) {
    public static final int AUTO_INDEX = -1;
    public static final UiGridPlacement AUTO = new UiGridPlacement(AUTO_INDEX, AUTO_INDEX);

    public UiGridPlacement(int row, int column) {
        this(row, column, 1, 1);
    }

    public UiGridPlacement {
        if (row < AUTO_INDEX || row >= UiGridTemplate.MAX_TRACKS
                || column < AUTO_INDEX || column >= UiGridTemplate.MAX_TRACKS) {
            throw new IllegalArgumentException("Invalid grid coordinate");
        }
        if (rowSpan < 1 || rowSpan > UiGridTemplate.MAX_TRACKS
                || columnSpan < 1 || columnSpan > UiGridTemplate.MAX_TRACKS
                || (row >= 0 && row > UiGridTemplate.MAX_TRACKS - rowSpan)
                || (column >= 0 && column > UiGridTemplate.MAX_TRACKS - columnSpan)) {
            throw new IllegalArgumentException("Invalid grid span");
        }
    }

    public boolean hasSpan() { return rowSpan != 1 || columnSpan != 1; }
    public boolean isAutomatic() { return row == AUTO_INDEX && column == AUTO_INDEX && !hasSpan(); }
}

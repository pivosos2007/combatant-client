/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.style;

import java.util.List;

/** Immutable row-major template. Unspecified rows use AUTO; absolute children do not occupy cells. */
public record UiGridTemplate(List<UiGridTrack> columns, List<UiGridTrack> rows) {
    public static final int MAX_TRACKS = 65_536;

    public UiGridTemplate {
        columns = List.copyOf(columns);
        rows = List.copyOf(rows);
        if (columns.isEmpty() || columns.size() > MAX_TRACKS || rows.size() > MAX_TRACKS) {
            throw new IllegalArgumentException("Invalid grid track count");
        }
    }

    public static UiGridTemplate ofColumns(UiGridTrack... tracks) {
        return new UiGridTemplate(List.of(tracks), List.of());
    }

    public UiGridTrack row(int index) {
        return index < rows.size() ? rows.get(index) : UiGridTrack.AUTO;
    }

    public int rowCount(int flowChildren) {
        if (flowChildren < 0) throw new IllegalArgumentException("Negative grid child count");
        int count = Math.max(rows.size(), (int) (((long) flowChildren + columns.size() - 1) / columns.size()));
        if (count > MAX_TRACKS) throw new IllegalArgumentException("Too many implicit grid rows");
        return count;
    }
}

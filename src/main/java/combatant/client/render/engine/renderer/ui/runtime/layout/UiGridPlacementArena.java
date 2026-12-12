/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.layout;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.style.UiGridPlacement;
import combatant.client.render.engine.renderer.ui.runtime.style.UiGridTemplate;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;

import java.util.Arrays;
import java.util.List;

/**
 * Owner-thread placement scratch. Parent cell ranges survive recursive child layout.
 * Fixed cells reserve first, then row-pinned, column-pinned and unpinned items in source order.
 */
final class UiGridPlacementArena {
    private static final int MAX_CUSTOM_ITEMS = 1 << 20;
    private static final int MAX_OCCUPIED_CELLS = 1 << 20;
    private static final int MAX_PROBES = 1 << 24;
    private static final int MAX_TRACKS = UiGridTemplate.MAX_TRACKS;
    private int[] cells = new int[0];
    private float[] contributions = new float[0];
    private int used, remainingProbes;
    private IntOpenHashSet occupied;
    private Int2IntOpenHashMap nextColumn, nextRow;

    int open(int count, boolean spans) {
        if (count < 0 || count > MAX_CUSTOM_ITEMS - used) {
            throw new IllegalArgumentException("Grid placement scratch limit exceeded");
        }
        int mark = used, end = mark + count;
        if (end > cells.length) {
            cells = Arrays.copyOf(cells, Math.min(MAX_CUSTOM_ITEMS,
                    Math.max(end, Math.max(16, cells.length * 2))));
        }
        if (spans) {
            if (end > contributions.length) contributions = Arrays.copyOf(contributions, cells.length);
            Arrays.fill(contributions, mark, end, 0.0f);
        }
        used = end;
        return mark;
    }

    void close(int mark) { used = mark; }

    int cell(int mark, int index, int columns) {
        return mark < 0 ? pack(index / columns, index % columns) : cells[mark + index];
    }

    void storeContribution(int mark, int index, float value) {
        if (!Float.isFinite(value)) throw new IllegalArgumentException("Non-finite grid contribution");
        contributions[mark + index] = value;
    }

    float takeContribution(int mark, int index) {
        int slot = mark + index;
        float value = contributions[slot];
        contributions[slot] = 0.0f;
        return value;
    }

    static int row(int cell) { return cell >>> 16; }
    static int column(int cell) { return cell & 0xffff; }
    private static int pack(int row, int column) { return (row << 16) | column; }

    int place(int mark, List<UiNode> children, int columns, int declaredRows) {
        if (occupied == null) {
            occupied = new IntOpenHashSet();
            nextColumn = new Int2IntOpenHashMap();
            nextRow = new Int2IntOpenHashMap();
        }
        long area = 0;
        for (int i = 0; i < children.size(); i++) {
            var style = children.get(i).style();
            if (style.absolute()) continue;
            var p = style.gridPlacement();
            if (p.columnSpan() > columns || p.column() > columns - p.columnSpan()) {
                throw new IllegalArgumentException("Grid column span outside template");
            }
            area += (long) p.rowSpan() * p.columnSpan();
            if (area > MAX_OCCUPIED_CELLS) throw new IllegalArgumentException("Grid occupancy limit exceeded");
        }
        remainingProbes = MAX_PROBES;
        int rows = declaredRows;
        long cursor = 0, limit = (long) columns * MAX_TRACKS;
        try {
            for (int phase = 0; phase < 4; phase++) {
                int index = 0;
                for (int i = 0; i < children.size(); i++) {
                    var style = children.get(i).style();
                    if (style.absolute()) continue;
                    int slot = mark + index++;
                    UiGridPlacement placement = style.gridPlacement();
                    int r = placement.row(), c = placement.column();
                    int kind = r >= 0 ? (c >= 0 ? 0 : 1) : (c >= 0 ? 2 : 3);
                    if (kind != phase) continue;
                    int rs = placement.rowSpan(), cs = placement.columnSpan();
                    int maxRow = MAX_TRACKS - rs, maxColumn = columns - cs;
                    if (kind == 0) {
                        if (!reserve(r, c, rs, cs)) throw new IllegalArgumentException("Overlapping explicit grid cells");
                    } else if (kind == 1) {
                        c = nextColumn.get(r);
                        while (c <= maxColumn && !reserve(r, c, rs, cs)) c++;
                        if (c > maxColumn) throw new IllegalArgumentException("Explicit grid row is full");
                        nextColumn.put(r, c + cs);
                    } else if (kind == 2) {
                        r = nextRow.get(c);
                        while (r <= maxRow && !reserve(r, c, rs, cs)) r++;
                        if (r > maxRow) throw new IllegalArgumentException("Explicit grid column is full");
                        nextRow.put(c, r + rs);
                    } else {
                        boolean found = false;
                        while (cursor < limit) {
                            r = (int) (cursor / columns);
                            c = (int) (cursor % columns);
                            if (r > maxRow) break;
                            if (c > maxColumn) {
                                cursor += columns - c;
                                continue;
                            }
                            if (reserve(r, c, rs, cs)) {
                                cursor += cs;
                                found = true;
                                break;
                            }
                            cursor++;
                        }
                        if (!found) throw new IllegalArgumentException("Too many implicit grid rows");
                    }
                    cells[slot] = pack(r, c);
                    rows = Math.max(rows, r + rs);
                }
            }
            return rows;
        } finally {
            occupied.clear();
            nextColumn.clear();
            nextRow.clear();
        }
    }

    private boolean reserve(int row, int column, int rowSpan, int columnSpan) {
        if (rowSpan == 1 && columnSpan == 1) {
            probe();
            return occupied.add(pack(row, column));
        }
        for (int r = row; r < row + rowSpan; r++) {
            for (int c = column; c < column + columnSpan; c++) {
                probe();
                if (occupied.contains(pack(r, c))) return false;
            }
        }
        for (int r = row; r < row + rowSpan; r++) {
            for (int c = column; c < column + columnSpan; c++) occupied.add(pack(r, c));
        }
        return true;
    }

    private void probe() {
        if (remainingProbes-- <= 0) throw new IllegalArgumentException("Grid placement probe limit exceeded");
    }
}

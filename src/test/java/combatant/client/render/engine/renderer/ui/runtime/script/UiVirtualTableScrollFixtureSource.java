/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiVirtualViewport;
import combatant.client.runtime.OwnerScope;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Test-only source for a native vertically virtualized table inside one horizontal viewport. */
final class UiVirtualTableScrollFixtureSource implements AutoCloseable {
    static final String INDEX_ID = "mounted-table-scroll";
    static final UiVirtualCollectionKeys KEYS = new UiVirtualCollectionKeys(INDEX_ID);
    private static final int ROWS = 0, WIDTHS = 1, SELECTED = 2;
    private static final UiScriptDataStore.Schema SCHEMA = new UiScriptDataStore.Schema(
            new UiScriptDataStore.Field("rows", UiScriptDataStore.Kind.VALUE),
            new UiScriptDataStore.Field("widths", UiScriptDataStore.Kind.VALUE),
            new UiScriptDataStore.Field("selectedId", UiScriptDataStore.Kind.VALUE));

    record Row(String id, String label, String detail, boolean expanded) { }

    private final OwnerScope owner;
    private final UiScriptSources.Registration registration;
    private final UiVirtualCollectionSource definition;

    UiVirtualTableScrollFixtureSource(OwnerScope owner) {
        this.owner = Objects.requireNonNull(owner);
        owner.requireOpen();
        registration = UiScriptSources.registerMounted(owner, SCHEMA, (source, previous) -> { });
        // Width changes can invalidate natural row heights. Keep the keys, not old measurements.
        definition = new UiVirtualCollectionSource(registration.view(), ROWS,
                new int[]{WIDTHS, SELECTED}, new int[]{WIDTHS},
                KEYS.indexFactory(ROWS, (row, snapshot) -> ((Map<?, ?>) row).get("id"),
                        (row, snapshot) -> Boolean.TRUE.equals(((Map<?, ?>) row).get("expanded"))
                                ? 48f : 24f, 0f, false));
        publish(List.of(), List.of(120f, 100f, 88f), null);
    }

    UiVirtualCollectionSource definition() { return definition; }
    UiScriptSources.ReadView view() { return registration.view(); }

    /** Publishes row order, track geometry and off-window selection as one owner transaction. */
    void publish(List<Row> rows, List<Float> widths, String selectedId) {
        owner.requireOpen();
        Objects.requireNonNull(rows);
        if (rows.size() > UiVirtualViewport.MAX_ITEMS) throw new IllegalArgumentException("Too many fixture rows");
        if (widths == null || widths.size() != 3) throw new IllegalArgumentException("Expected three track widths");
        float total = 0f;
        for (Float width : widths) {
            if (width == null || !Float.isFinite(width) || width <= 0f) {
                throw new IllegalArgumentException("Invalid fixture track width");
            }
            total += width;
        }
        if (!Float.isFinite(total + 8f) || total + 8f > UiVirtualViewport.MAX_CONTENT_EXTENT) {
            throw new IllegalArgumentException("Fixture tracks exceed extent limit");
        }
        var keys = new HashSet<String>();
        var data = new ArrayList<Map<String, ?>>(rows.size());
        for (Row row : rows) {
            Objects.requireNonNull(row);
            if (!keys.add(KEYS.key(row.id()))) throw new IllegalArgumentException("Duplicate fixture row ID");
            data.add(Map.of("id", row.id(), "label", row.label(), "detail", row.detail(), "expanded", row.expanded()));
        }
        if (selectedId != null) KEYS.key(selectedId); // Selection need not be visible or mounted.
        var previous = Objects.requireNonNull(registration.view().snapshot(), "Fixture source retired");
        try (var update = registration.begin(previous.revision())) {
            update.setValue(ROWS, data);
            update.setValue(WIDTHS, List.copyOf(widths));
            if (selectedId == null) update.remove(SELECTED);
            else update.setValue(SELECTED, selectedId);
            update.commit();
        }
    }

    @Override public void close() { registration.close(); }
}

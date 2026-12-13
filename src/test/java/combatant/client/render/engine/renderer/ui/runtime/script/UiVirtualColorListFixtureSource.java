/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.runtime.OwnerScope;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Test-only owner projection from the existing mounted binding into a native virtual source.
 * The complete collection stays on the owner; the worker receives only the requested window. */
final class UiVirtualColorListFixtureSource implements AutoCloseable {
    static final String CONTROL_KEY = "virtualColors";
    static final String INDEX_ID = "mounted-color-list";
    static final UiVirtualCollectionKeys KEYS = new UiVirtualCollectionKeys(INDEX_ID);
    private static final int ROWS = 0, ACCESS = 1, FALLBACK = 2, SELECTED = 3;
    private static final UiScriptDataStore.Schema SCHEMA = new UiScriptDataStore.Schema(
            new UiScriptDataStore.Field("rows", UiScriptDataStore.Kind.VALUE),
            new UiScriptDataStore.Field("access", UiScriptDataStore.Kind.VALUE),
            new UiScriptDataStore.Field("fallback", UiScriptDataStore.Kind.VALUE),
            new UiScriptDataStore.Field("selectedId", UiScriptDataStore.Kind.VALUE));

    private final OwnerScope owner;
    private final UiScriptSettingControls catalog;
    private final UiScriptSources.Registration registration;
    private final UiVirtualCollectionSource definition;
    private List<?> lastEntries;
    private String selectedId, expandedId, lastExpanded;

    UiVirtualColorListFixtureSource(OwnerScope owner, UiScriptSettingControls catalog) {
        this.owner = Objects.requireNonNull(owner);
        this.catalog = Objects.requireNonNull(catalog);
        registration = UiScriptSources.registerMounted(owner, SCHEMA, this::refresh);
        // Width/expansion may change natural height, so do not reuse old measurements.
        definition = new UiVirtualCollectionSource(registration.view(), ROWS,
                new int[]{ACCESS, FALLBACK, SELECTED}, new int[0],
                KEYS.indexFactory(ROWS, (row, snapshot) -> ((Map<?, ?>) row).get("key"),
                        (row, snapshot) -> Boolean.TRUE.equals(((Map<?, ?>) ((Map<?, ?>) row).get("data"))
                                .get("expanded")) ? 48f : 24f, 2f, false));
    }

    UiVirtualCollectionSource definition() { return definition; }
    UiScriptSources.ReadView view() { return registration.view(); }

    void select(String id) { owner.requireOpen(); selectedId = id; }
    void expand(String id) { owner.requireOpen(); expandedId = id; }

    private void refresh(UiScriptSources.Registration source, UiScriptDataStore.Snapshot previous) {
        var view = catalog.stateView(CONTROL_KEY);
        var state = view == null ? null : view.snapshot();
        boolean available = state != null && Boolean.TRUE.equals(state.get("available"));
        Map<String, Boolean> access;
        List<?> entries;
        Object fallback;
        String selected, expanded;
        if (available) {
            if (!(state.get("display") instanceof Map<?, ?> display)
                    || !(display.get("entries") instanceof List<?> rows)
                    || !(display.get("fallback") instanceof Map<?, ?>)) {
                throw new IllegalStateException("Expected mounted color-list projection");
            }
            entries = rows;
            fallback = display.get("fallback");
            access = Map.of("available", true, "writable", Boolean.TRUE.equals(state.get("writable")),
                    "editing", Boolean.TRUE.equals(state.get("editing")));
            selected = selectedId;
            expanded = expandedId;
        } else {
            entries = List.of();
            fallback = null;
            access = Map.of("available", false, "writable", false, "editing", false);
            selected = expanded = null;
        }
        boolean rowsChanged = !previous.isPresent(ROWS) || !Objects.equals(lastEntries, entries)
                || !Objects.equals(lastExpanded, expanded);
        boolean accessChanged = !Objects.equals(previous.get("access"), access);
        boolean fallbackChanged = !Objects.equals(previous.get("fallback"), fallback);
        boolean selectionChanged = !Objects.equals(previous.get("selectedId"), selected);
        if (!rowsChanged && !accessChanged && !fallbackChanged && !selectionChanged) return;

        // Read and publish all projected fields from this one authoritative snapshot.
        // The binding independently enforces permissions and complete-source revision on edit.
        try (var update = source.begin(previous.revision())) {
            if (rowsChanged) update.setValue(ROWS, projectRows(entries, expanded));
            if (accessChanged) update.setValue(ACCESS, access);
            if (fallbackChanged) {
                if (fallback == null) update.remove(FALLBACK);
                else update.setValue(FALLBACK, fallback);
            }
            if (selectionChanged) {
                if (selected == null) update.remove(SELECTED);
                else update.setValue(SELECTED, selected);
            }
            update.commit();
        }
        lastEntries = entries;
        lastExpanded = expanded;
    }

    private static List<Map<String, ?>> projectRows(List<?> entries, String expanded) {
        var result = new ArrayList<Map<String, ?>>(entries.size());
        for (int i = 0; i < entries.size(); i++) {
            if (!(entries.get(i) instanceof Map<?, ?> entry) || !(entry.get("id") instanceof String id)
                    || !entry.containsKey("override")) {
                throw new IllegalStateException("Invalid native color-list row");
            }
            var policy = Map.of("canRemove", true, "canMoveEarlier", i > 0,
                    "canMoveLater", i + 1 < entries.size());
            result.add(Map.of("key", id, "data", Map.of("entry", entry, "policy", policy,
                    "expanded", id.equals(expanded))));
        }
        return result;
    }

    @Override public void close() {
        registration.close();
        lastEntries = null;
        lastExpanded = selectedId = expandedId = null;
    }
}

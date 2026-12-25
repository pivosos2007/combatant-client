/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.gui.clickgui.layout.screen.settings.implement.config;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// TODO: Retain binding view data/composition only; use the same binding controls and list layout as ConfigBindingsComponent rather than another interaction implementation.
/** Patch only the mutable state of a profile-scoped bindings view. */
public final class ConfigBindingsView {
    private final Map<String, UiNode> nodes = new HashMap<>();
    private Map<?, ?> colors;
    private List<String> rowKeys = List.of();
    private String focusedKey;
    private boolean focusedKeyboardVisible;
    private int focusedRowIndex = -1;
    private long lastTreeRevision = Long.MIN_VALUE;

    public boolean update(UiRuntime runtime, Map<String, Object> props) {
        textChanged = false;
        nodes.clear();
        index(runtime.root());
        colors = (Map<?, ?>) props.get("colors");
        Map<?, ?> labels = (Map<?, ?>) props.get("labels");
        String selected = (String) props.get("context");
        boolean local = Boolean.TRUE.equals(props.get("local"));
        boolean fieldDisabled = Boolean.TRUE.equals(props.get("fieldDisabled"))
                || Boolean.TRUE.equals(props.get("pendingRemoval"));
        boolean editing = !fieldDisabled && Boolean.TRUE.equals(props.get("fieldEditing"));
        text("profile_name", props.get("profileName"));
        text("edit_mode", labels.get(Boolean.TRUE.equals(props.get("pendingRemoval"))
                ? "deleting_assignment" : Boolean.TRUE.equals(props.get("editingExisting"))
                ? "editing_assignment" : "new_assignment"));
        text("kind", labels.get(local ? "local" : "server"));
        text("address_label", labels.get(local ? "world_folder" : "server_address"));
        String value = (String) props.get("value");
        text("address:value", editing ? "" : value.isEmpty()
                ? labels.get(local ? "world_hint" : "server_hint") : value);
        patch("address:value", Map.of("color", color(fieldDisabled ? "disabled" : value.isEmpty() ? "muted" : "text")));
        patch("address", Map.of("disabled", fieldDisabled,
                "stateValues", Map.of("focusVisual", editing, "disabled", fieldDisabled)));
        // The script tree may have been baked while removal was pending. Update the
        // same chrome as initial authoring, including the reactive stroke's base.
        Object fieldStroke = color(fieldDisabled ? "disabled" : "border");
        patch("address:background", Map.of("fill", color(fieldDisabled ? "disabledSurface" : "field"),
                "stroke", fieldStroke, "strokeReactive", Map.of("base", fieldStroke,
                        "mix", color("accent"), "mixTerms", Map.of("focusVisual", 1))));
        button("save", Boolean.TRUE.equals(props.get("canSave")));
        button("cancel", Boolean.TRUE.equals(props.get("canCancel")));
        text("save:label", props.get("saveLabel"));
        text("current_world:label", props.get("currentLabel"));
        button("remove", Boolean.TRUE.equals(props.get("canRemove")));
        button("current_world", Boolean.TRUE.equals(props.get("currentAvailable")));
        text("assigned", props.get("assignedSummary"));
        List<?> rows = (List<?>) props.get("rows");
        visible("empty", rows.isEmpty());
        var currentRowKeys = new ArrayList<String>(rows.size());
        for (Object row : rows) {
            Map<?, ?> entry = (Map<?, ?>) row;
            String rowKey = "rows:item:" + entry.get("context");
            rowSelection(rowKey, selected.equals(entry.get("context")));
            currentRowKeys.add("assignments:" + rowKey);
        }
        updateFocus(runtime, runtime.root(), currentRowKeys);
        rowKeys = List.copyOf(currentRowKeys);
        lastTreeRevision = runtime.treeRevision();
        // Structural updates are already laid out by CachedUiScriptRuntime.
        // Property changes that affect text bounds trigger the layout in the host.
        return textChanged;
    }

    /** Clears remembered owner focus when the bindings document opens or closes. */
    void resetFocus() {
        focusedKey = null;
        focusedKeyboardVisible = false;
        focusedRowIndex = -1;
        rowKeys = List.of();
        lastTreeRevision = Long.MIN_VALUE;
    }

    private void updateFocus(UiRuntime runtime, UiNode root, List<String> currentRowKeys) {
        var input = runtime.input();
        input.pruneInactive();
        UiNode focused = input.state().focusedNode();
        if (focused != null) {
            rememberFocus(focused, currentRowKeys);
            return;
        }
        if (focusedKey == null) return;
        UiNode previous = nodes.get(focusedKey);
        boolean lost = runtime.treeRevision() != lastTreeRevision || previous == null
                || !previous.isInputEligible(root);
        if (!lost) {
            clearFocusMemory();
            return;
        }
        UiNode restore = restoreTarget(root, currentRowKeys);
        if (restore == null) {
            clearFocusMemory();
            return;
        }
        input.focus(restore);
        restore.state().setFocusVisible(focusedKeyboardVisible);
        focusedKey = restore.key();
        focusedRowIndex = currentRowKeys.indexOf(focusedKey);
    }

    private void rememberFocus(UiNode focused, List<String> currentRowKeys) {
        focusedKey = focused.key();
        focusedKeyboardVisible = focused.state().focusVisible();
        focusedRowIndex = currentRowKeys.indexOf(focusedKey);
    }

    private void clearFocusMemory() {
        focusedKey = null;
        focusedKeyboardVisible = false;
        focusedRowIndex = -1;
    }

    private UiNode restoreTarget(UiNode root, List<String> currentRowKeys) {
        UiNode same = nodes.get(focusedKey);
        if (same != null && same.isInputEligible(root)) return same;
        int previousIndex = rowKeys.indexOf(focusedKey);
        if (previousIndex < 0) previousIndex = focusedRowIndex;
        if (previousIndex < 0 || rowKeys.isEmpty()) return null;
        int anchor = Math.min(previousIndex, rowKeys.size() - 1);
        for (int distance = 1; distance <= rowKeys.size(); distance++) {
            UiNode previous = rowCandidate(root, currentRowKeys, anchor - distance);
            if (previous != null) return previous;
            UiNode next = rowCandidate(root, currentRowKeys, anchor + distance);
            if (next != null) return next;
        }
        return null;
    }

    private UiNode rowCandidate(UiNode root, List<String> currentRowKeys, int index) {
        if (index < 0 || index >= rowKeys.size()) return null;
        String key = rowKeys.get(index);
        if (!currentRowKeys.contains(key)) return null;
        UiNode node = nodes.get(key);
        return node != null && node.isInputEligible(root) ? node : null;
    }

    private boolean textChanged;

    private void rowSelection(String key, boolean selected) {
        patch(key, Map.of("stateValues", Map.of("selected", selected)));
        patch(key + ":bg", Map.of("fill", selected ? color("selected") : "#00000000",
                "fillReactive", Map.of("base", color("accent"), "alphaBase", selected ? .06 : 0,
                        "alphaTerms", Map.of("hover", .08, "press", .14))));
    }

    private void button(String key, boolean enabled) {
        patch(key, Map.of("stateValues", Map.of("disabled", !enabled)));
        patch(key + ":surface", Map.of("fill", color(enabled ? "surface" : "disabledSurface"),
                "stroke", color(enabled ? "border" : "disabled")));
        patch(key + ":label", Map.of("color", color(enabled ? "text" : "disabled")));
    }

    private void text(String key, Object text) {
        textChanged |= patch(key, Map.of("text", text == null ? "" : text));
    }

    private boolean patch(String key, Map<String, ?> props) {
        UiNode node = nodes.get("assignments:" + key);
        return node != null && node.patchProps(props);
    }

    private void visible(String key, boolean value) {
        UiNode node = nodes.get("assignments:" + key);
        if (node != null) node.state().setVisible(value);
    }

    private Object color(String key) {
        Object value = colors.get(key);
        return value == null ? "#FFFFFFFF" : value;
    }

    private void index(UiNode node) {
        if (node == null) return;
        nodes.put(node.key(), node);
        for (UiNode child : node.children()) index(child);
    }
}

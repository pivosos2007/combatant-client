/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.features.gui.clickgui.layout.screen.settings.implement.config.ConfigBindingsView;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.input.UiPointerEvent;
import combatant.client.render.engine.text.TextRenderer;
import net.minecraft.server.packs.resources.ResourceManager;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A2.3: actual config_assignments module loaded by Javet and retained by the current Java host.
 * Covers stable local/server context keys, retained state patches, action dispatch and narrow layout.
 */
final class ConfigAssignmentsJavetHostIntegrationTest {
    @Test
    void retainedHostActionsAndContextKeysSurviveEditsAndDeletion() throws Exception {
        ResourceManager resources = (ResourceManager) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{ResourceManager.class}, (proxy, method, args) -> {
                    if (method.getName().equals("listResources")) return Map.of();
                    throw new AssertionError("Missing UI source: " + method.getName());
                });
        var module = new UiScriptModuleLoader().load(resources,
                UiScriptModuleId.of("combatant:modules/clickgui/config_assignments"));
        var runtime = new UiRuntime();
        var values = hostProps();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var initial = instance.render(module, new UiScriptRenderContext(1, 0, 0, 716, 422,
                    new UiProps(values)));
            assertTrue(initial.success(), () -> String.valueOf(initial.error()));
            var view = new ConfigBindingsView();
            try {
                runtime.setTree(initial.root());
                view.update(runtime, values);
                runtime.layout(new MetricsFont(), 0, 0, 716, 422);
                UiNode root = runtime.root();
                UiNode localRow = find(root, "assignments:rows:item:local:My World");
                UiNode serverRow = find(root, "assignments:rows:item:play.example.com:25565");
                UiNode address = find(root, "assignments:address");
                UiNode save = find(root, "assignments:save");
                assertNotNull(localRow);
                assertNotNull(serverRow);
                assertNotNull(address);
                assertNotNull(save);
                assertEquals("assignments:edit:local:My World", localRow.events().get("click"));
                assertEquals("assignments:edit:play.example.com:25565", serverRow.events().get("click"));
                assertEquals("assignments:address", address.events().get("click"));
                assertTrue(save.state().disabled());
                assertEquals("assignments:save", save.events().get("click"));

                // Row selection and field focus are keyed by context and patched in place.
                values.put("context", "local:My World");
                values.put("value", "My World");
                values.put("local", true);
                values.put("editingExisting", true);
                values.put("fieldEditing", true);
                values.put("canRemove", true);
                view.update(runtime, values);
                runtime.layout(new MetricsFont(), 0, 0, 716, 422);
                assertSame(root, runtime.root());
                assertSame(localRow, find(root, "assignments:rows:item:local:My World"));
                assertTrue(selected(localRow));
                assertFalse(selected(serverRow));
                assertTrue(Boolean.TRUE.equals(address.props().get("stateValues") instanceof Map<?, ?> m
                        ? m.get("focusVisual") : null));
                assertFalse(address.state().disabled());
                assertEquals("",
                        find(root, "assignments:address:value").props().string("text", ""));

                // Editing text and saving uses the retained action node after owner flags change.
                values.put("value", "My World Updated");
                values.put("canSave", true);
                values.put("canCancel", true);
                values.put("assignedSummary", "Address changed — not saved");
                view.update(runtime, values);
                runtime.layout(new MetricsFont(), 0, 0, 716, 422);
                assertFalse(save.state().disabled());
                assertEquals("assignments:save", save.events().get("click"));
                assertEquals("Address changed — not saved",
                        find(root, "assignments:assigned").props().string("text", ""));
                AtomicInteger saves = new AtomicInteger();
                runtime.actions().register("assignments:save", event -> { saves.incrementAndGet(); return true; });
                click(runtime, save);
                assertEquals(1, saves.get());

                // Conflict summary and cancel reset retained nodes without changing identity.
                values.put("value", "My World");
                values.put("assignedSummary", "Another config will be replaced");
                view.update(runtime, values);
                runtime.layout(new MetricsFont(), 0, 0, 716, 422);
                assertEquals("Another config will be replaced",
                        find(root, "assignments:assigned").props().string("text", ""));
                assertTrue(selected(localRow));

                // Pending removal disables the field action and keeps the selected key until deletion.
                values.put("pendingRemoval", true);
                values.put("fieldDisabled", true);
                values.put("editingExisting", true);
                values.put("canRemove", false);
                values.put("canSave", true);
                values.put("saveLabel", "Apply");
                values.put("assignedSummary", "Removal — not saved");
                view.update(runtime, values);
                runtime.layout(new MetricsFont(), 0, 0, 716, 422);
                assertTrue(address.state().disabled());
                assertTrue(find(root, "assignments:remove").state().disabled());
                assertEquals("Apply", find(root, "assignments:save:label").props().string("text", ""));
                AtomicInteger addressActions = new AtomicInteger();
                runtime.actions().register("assignments:address", event -> {
                    addressActions.incrementAndGet(); return true;
                });
                click(runtime, address);
                assertEquals(0, addressActions.get());

                // Structural List refresh after deletion removes the row key and clears selection.
                values.put("rows", List.of(Map.of("context", "play.example.com:25565",
                        "label", "play.example.com:25565", "description", "Server")));
                values.put("context", "");
                values.put("value", "");
                values.put("local", false);
                values.put("pendingRemoval", false);
                values.put("fieldDisabled", false);
                values.put("fieldEditing", false);
                values.put("editingExisting", false);
                values.put("canSave", false);
                values.put("canCancel", false);
                values.put("canRemove", false);
                values.put("saveLabel", "Save");
                values.put("assignedSummary", "Enter an IP or select the current world");
                var refreshed = instance.render(module, new UiScriptRenderContext(2, 0, 0, 716, 422,
                        new UiProps(values)));
                assertTrue(refreshed.success(), () -> String.valueOf(refreshed.error()));
                runtime.setTree(refreshed.root());
                view.update(runtime, values);
                runtime.layout(new MetricsFont(), 0, 0, 716, 422);
                root = runtime.root();
                assertNull(find(root, "assignments:rows:item:local:My World"));
                assertNotNull(find(root, "assignments:rows:item:play.example.com:25565"));
                assertFalse(selected(find(root, "assignments:rows:item:play.example.com:25565")));
                assertTrue(find(root, "assignments:empty").state().visible() == false);
            } finally {
                runtime.releaseDocument();
            }
        }
    }

    @Test
    void localRowsAndNarrowLayoutReachCurrentHostWithoutIndexedIdentity() throws Exception {
        ResourceManager resources = (ResourceManager) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{ResourceManager.class}, (proxy, method, args) -> {
                    if (method.getName().equals("listResources")) return Map.of();
                    throw new AssertionError("Missing UI source: " + method.getName());
                });
        var module = new UiScriptModuleLoader().load(resources,
                UiScriptModuleId.of("combatant:modules/clickgui/config_assignments"));
        var runtime = new UiRuntime();
        var values = hostProps();
        values.put("rows", List.of(
                Map.of("context", "local:My World", "label", "My World", "description", "Singleplayer world"),
                Map.of("context", "local:Other World", "label", "Other World", "description", "Singleplayer world"),
                Map.of("context", "play.example.com:25565", "label", "play.example.com:25565", "description", "Server")));
        values.put("context", "local:Other World");
        values.put("value", "Other World");
        values.put("local", true);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var result = instance.render(module, new UiScriptRenderContext(1, 0, 0, 360, 422,
                    new UiProps(values)));
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            try {
                runtime.setTree(result.root());
                new ConfigBindingsView().update(runtime, values);
                runtime.layout(new MetricsFont(), 0, 0, 360, 422);
                UiNode root = runtime.root();
                UiNode first = find(root, "assignments:rows:item:local:My World");
                UiNode selected = find(root, "assignments:rows:item:local:Other World");
                UiNode server = find(root, "assignments:rows:item:play.example.com:25565");
                assertNotNull(first);
                assertNotNull(selected);
                assertNotNull(server);
                assertFalse(selected(first));
                assertTrue(selected(selected));
                assertEquals(0f, find(root, "assignments:back").bounds().x(), 0.01f);
                for (String key : List.of("assignments:back", "assignments:address", "assignments:current_world",
                        "assignments:new_server", "assignments:remove", "assignments:cancel", "assignments:save")) {
                    UiNode node = find(root, key);
                    assertNotNull(node, key);
                    assertTrue(node.bounds().x() >= -0.01f, key);
                    assertTrue(node.bounds().y() >= -0.01f, key);
                    assertTrue(node.bounds().x() + node.bounds().width() <= 360.01f, key);
                    assertTrue(node.bounds().y() + node.bounds().height() <= 422.01f, key);
                }
            } finally {
                runtime.releaseDocument();
            }
        }
    }

    private static Map<String, Object> hostProps() {
        var labels = new LinkedHashMap<String, String>();
        for (String key : List.of("back", "title", "connections", "empty_profile", "server", "local",
                "world_folder", "server_address", "world_hint", "server_hint", "current_world",
                "current_server", "new_server", "save", "remove", "cancel", "new_assignment",
                "editing_assignment", "deleting_assignment", "empty_target", "invalid_target",
                "unassigned", "assigned_other", "assigned_here", "unsaved_move", "unsaved_new",
                "unsaved_remove", "unchanged", "remove_confirm", "discard_hint")) {
            labels.put(key, key);
        }
        var rows = new ArrayList<Map<String, String>>();
        rows.add(Map.of("context", "local:My World", "label", "My World", "description", "Singleplayer world"));
        rows.add(Map.of("context", "play.example.com:25565", "label", "play.example.com:25565",
                "description", "Server"));
        var props = new LinkedHashMap<String, Object>();
        props.put("labels", labels);
        props.put("colors", Map.of());
        props.put("rows", rows);
        props.put("profileName", "Profile 0");
        props.put("context", "");
        props.put("value", "");
        props.put("fieldEditing", false);
        props.put("fieldDisabled", false);
        props.put("local", false);
        props.put("currentAvailable", false);
        props.put("currentLabel", "current_server");
        props.put("editingExisting", false);
        props.put("pendingRemoval", false);
        props.put("assignedSummary", "empty_target");
        props.put("saveLabel", "save");
        props.put("canSave", false);
        props.put("canCancel", false);
        props.put("canRemove", false);
        return props;
    }

    private static boolean selected(UiNode node) {
        return node.props().get("stateValues") instanceof Map<?, ?> state
                && Boolean.TRUE.equals(state.get("selected"));
    }

    private static UiNode find(UiNode root, String key) {
        if (root.key().equals(key)) return root;
        for (var child : root.children()) {
            UiNode found = find(child, key);
            if (found != null) return found;
        }
        return null;
    }

    private static void click(UiRuntime runtime, UiNode node) {
        float x = node.bounds().x() + node.bounds().width() / 2;
        float y = node.bounds().y() + node.bounds().height() / 2;
        runtime.input().pointerDown(runtime.root(), new UiPointerEvent(x, y, 0));
        runtime.input().pointerUp(runtime.root(), new UiPointerEvent(x, y, 0));
    }

    private static final class MetricsFont implements TextRenderer {
        private double size;
        private boolean building;
        @Override public void setAlpha(double alpha) { }
        @Override public void begin(double scale, boolean scaleOnly, boolean big) { size = scale * 10; building = true; }
        @Override public double getWidth(String text, int length, boolean shadow) { return length * size * .5; }
        @Override public double getHeight(boolean shadow) { return size; }
        @Override public double render(String text, double x, double y, RenderColor color, boolean shadow) { return x; }
        @Override public boolean isBuilding() { return building; }
        @Override public void end() { building = false; }
    }
}

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.features.gui.clickgui.layout.screen.settings.implement.config.ConfigBindingsComponent;
import combatant.client.features.gui.clickgui.layout.screen.settings.implement.config.ConfigBindingsView;
import combatant.client.input.InputKeys;
import combatant.client.input.InputModifierMask;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.input.UiKeyboardEvent;
import combatant.client.render.engine.renderer.ui.runtime.input.UiPointerEvent;
import combatant.client.render.engine.renderer.ui.runtime.input.UiScrollEvent;
import combatant.client.render.engine.renderer.ui.runtime.render.UiRenderTransform;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.util.text.SingleLineTextInput;
import net.minecraft.server.packs.resources.ResourceManager;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class ConfigAssignmentsRuntimeTest {
    @Test
    void loadsRealSpectrumImportsAndRoutesTranslatedClicksAndScroll() throws Exception {
        ResourceManager resources = (ResourceManager) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{ResourceManager.class}, (proxy, method, args) -> {
                    if (method.getName().equals("listResources")) return Map.of();
                    throw new AssertionError("Missing UI source: " + method.getName());
                });
        var module = new UiScriptModuleLoader().load(resources,
                UiScriptModuleId.of("combatant:modules/clickgui/config_assignments"));
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance(); var independent = engine.openInstance()) {
            for (boolean local : List.of(false, true)) {
                var result = instance.renderTracked(module,
                        new UiScriptRenderContext(1, 0, 0, 716, 422, new UiProps(props(local))));
                assertTrue(result.success(), () -> String.valueOf(result.error()));
                var other = independent.renderTracked(module,
                        new UiScriptRenderContext(1, 0, 0, 716, 422, new UiProps(props(local))));
                assertTrue(other.success(), () -> String.valueOf(other.error()));
                assertNotSame(result.root(), other.root());
                assertEquals(1, engine.isolateCreations());
                var runtime = new UiRuntime();
                runtime.setTree(result.root());
                new ConfigBindingsView().update(runtime, props(local));
                runtime.layout(new MetricsFont(), 0, 0, 716, 422);
                UiNode back = find(runtime.root(), "assignments:back");
                UiNode field = find(runtime.root(), "assignments:address");
                UiNode save = find(runtime.root(), "assignments:save");
                assertNotNull(back);
                assertNotNull(field);
                assertNotNull(save);
                assertNull(find(runtime.root(), "assignments:picker_list"));
                assertEquals(0f, back.bounds().x(), 0.01f);
                assertTrue(field.bounds().x() > 350, "Field must occupy the right column");
                assertTrue(save.bounds().y() > field.bounds().y() + field.bounds().height());
                assertTrue(save.bounds().x() + save.bounds().width() <= 716);
                assertTrue(save.bounds().y() + save.bounds().height() <= 422);
                for (var transform : List.of(new UiRenderTransform(500, 290, 1),
                        new UiRenderTransform(180, 100, 0.75f), new UiRenderTransform(80, 40, 1.5f))) {
                    runtime.input().setCoordinateTransform(transform);
                    AtomicInteger selected = new AtomicInteger();
                    runtime.actions().register("assignments:back", action -> { selected.incrementAndGet(); return true; });
                    float x = transform.x(back.bounds().x() + back.bounds().width() / 2);
                    float y = transform.y(back.bounds().y() + back.bounds().height() / 2);
                    runtime.input().pointerDown(runtime.root(), new UiPointerEvent(x, y, 0));
                    runtime.input().pointerUp(runtime.root(), new UiPointerEvent(x, y, 0));
                    assertEquals(1, selected.get());
                    UiNode list = find(runtime.root(), "assignments:list");
                    assertNotNull(list);
                    runtime.input().scroll(runtime.root(), new UiScrollEvent(
                            transform.x(list.bounds().x() + 20), transform.y(list.bounds().y() + 20), 0, 4));
                    assertTrue(list.state().targetScrollY() > 0, "Long lists must scroll");
                }
            }
        }
    }

    @Test
    void editsProfileScopedRetainedNodesWithoutAnotherScriptEvaluation() throws Exception {
        ResourceManager resources = (ResourceManager) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{ResourceManager.class}, (proxy, method, args) -> {
                    if (method.getName().equals("listResources")) return Map.of();
                    throw new AssertionError("Missing UI source: " + method.getName());
                });
        var module = new UiScriptModuleLoader().load(resources,
                UiScriptModuleId.of("combatant:modules/clickgui/config_assignments"));
        var runtime = new UiRuntime();
        var values = props(false);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var result = instance.render(module, new UiScriptRenderContext(1, 0, 0, 716, 422, new UiProps(values)));
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            runtime.setTree(result.root());
        }
        var view = new ConfigBindingsView();
        view.update(runtime, values);
        runtime.layout(new MetricsFont(), 0, 0, 716, 422);
        UiNode root = runtime.root();
        UiNode first = find(root, "assignments:rows:item:server0");
        UiNode second = find(root, "assignments:rows:item:server1");
        assertNotNull(first);
        assertNotNull(second);
        assertTrue(first.state().visible());
        assertTrue(second.state().visible());
        assertTrue(selected(first));
        assertFalse(selected(second));
        assertNull(find(root, "assignments:picker_list"));
        assertNull(find(root, "assignments:profile:selected"));
        assertEquals("Profile 0", find(root, "assignments:profile_name").props().string("text", ""));
        assertFalse(find(root, "assignments:empty").state().visible());
        AtomicInteger clicks = new AtomicInteger();
        runtime.actions().register("assignments:edit:server1", action -> { clicks.incrementAndGet(); return true; });
        runtime.input().pointerDown(root, new UiPointerEvent(second.bounds().x() + 20, second.bounds().y() + 20, 0));
        runtime.input().pointerUp(root, new UiPointerEvent(second.bounds().x() + 20, second.bounds().y() + 20, 0));
        assertEquals(1, clicks.get());
        values.put("context", "server1");
        values.put("value", "server1");
        values.put("editingExisting", true);
        values.put("canRemove", true);
        view.update(runtime, values);
        runtime.layout(new MetricsFont(), 0, 0, 716, 422);
        assertSame(root, runtime.root());
        assertSame(second, find(root, "assignments:rows:item:server1"));
        assertFalse(selected(first));
        assertTrue(selected(second));
        assertEquals("server1", find(root, "assignments:address:value").props().string("text", ""));
        assertEquals("editing_assignment", find(root, "assignments:edit_mode").props().string("text", ""));
        values.put("pendingRemoval", true);
        values.put("fieldDisabled", true);
        values.put("canRemove", false);
        values.put("saveLabel", "remove_confirm");
        view.update(runtime, values);
        runtime.layout(new MetricsFont(), 0, 0, 716, 422);
        assertTrue(find(root, "assignments:address").state().disabled());
        assertTrue(find(root, "assignments:remove").state().disabled());
        assertEquals("remove_confirm", find(root, "assignments:save:label").props().string("text", ""));
        assertEquals("deleting_assignment", find(root, "assignments:edit_mode").props().string("text", ""));
        assertSame(root, runtime.root());
    }

    @Test
    void initiallyDisabledAddressRecoversFocusAdmissionAndChromeWithoutRebake() throws Exception {
        ResourceManager resources = (ResourceManager) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{ResourceManager.class}, (proxy, method, args) -> {
                    if (method.getName().equals("listResources")) return Map.of();
                    throw new AssertionError("Missing UI source: " + method.getName());
                });
        var module = new UiScriptModuleLoader().load(resources,
                UiScriptModuleId.of("combatant:modules/clickgui/config_assignments"));
        var runtime = new UiRuntime();
        var values = props(false);
        values.put("colors", Map.of("field", "#FF112233", "border", "#FF334455",
                "disabledSurface", "#FF556677", "disabled", "#FF778899", "text", "#FFEEDDCC",
                "accent", "#FFABCDEF"));
        values.put("pendingRemoval", true);
        values.put("fieldDisabled", true);
        try {
            try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
                var result = instance.render(module, new UiScriptRenderContext(1, 0, 0, 716, 422, new UiProps(values)));
                assertTrue(result.success(), () -> String.valueOf(result.error()));
                runtime.setTree(result.root());
            }
            var view = new ConfigBindingsView();
            view.update(runtime, values);
            runtime.layout(new MetricsFont(), 0, 0, 716, 422);
            UiNode root = runtime.root();
            UiNode field = find(root, "assignments:address");
            UiNode background = find(root, "assignments:address:background");
            UiNode text = find(root, "assignments:address:value");
            assertEquals("assignments:address", field.events().get("click"));
            assertTrue(field.state().disabled());
            assertEquals("#FF556677", background.props().get("fill"));
            assertEquals("#FF778899", text.props().get("color"));
            AtomicInteger activations = new AtomicInteger();
            runtime.actions().register("assignments:address", event -> { activations.incrementAndGet(); return true; });
            float x = field.bounds().x() + field.bounds().width() / 2;
            float y = field.bounds().y() + field.bounds().height() / 2;
            runtime.input().pointerDown(root, new UiPointerEvent(x, y, 0));
            runtime.input().pointerUp(root, new UiPointerEvent(x, y, 0));
            assertEquals(0, activations.get());

            values.put("pendingRemoval", false);
            values.put("fieldDisabled", false);
            view.update(runtime, values);
            runtime.layout(new MetricsFont(), 0, 0, 716, 422);
            assertSame(field, find(runtime.root(), "assignments:address"));
            assertFalse(field.state().disabled());
            assertEquals("#FF112233", background.props().get("fill"));
            assertEquals("#FF334455", ((Map<?, ?>) background.props().get("strokeReactive")).get("base"));
            assertEquals("#FFEEDDCC", text.props().get("color"));
            runtime.input().pointerDown(root, new UiPointerEvent(x, y, 0));
            runtime.input().pointerUp(root, new UiPointerEvent(x, y, 0));
            assertEquals(1, activations.get());
            runtime.input().focus(field);
            assertSame(field, runtime.input().state().focusedNode());

            // Explicit field permission independently blocks an otherwise open editor.
            values.put("fieldDisabled", true);
            values.put("fieldEditing", true);
            view.update(runtime, values);
            assertTrue(field.state().disabled());
            assertNull(runtime.input().state().focusedNode());
            assertEquals("server0", text.props().get("text"));
            assertSame(root, runtime.root());
        } finally { runtime.releaseDocument(); }
    }

    @Test
    void viewRestoresNearestRowAndStableKeyAcrossListReplacement() throws Exception {
        var module = loadAssignmentsModule();
        var view = new ConfigBindingsView();
        var values = props(false);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var runtime = new UiRuntime();
            try {
                var tree = render(instance, module, values, 1);
                runtime.setTree(tree.root());
                runtime.layout(new MetricsFont(), 0, 0, 716, 422);
                view.update(runtime, values);

                UiNode row1 = require(runtime.root(), "assignments:rows:item:server1");
                runtime.input().focus(row1);
                assertSame(row1, runtime.input().state().focusedNode());
                assertTrue(row1.state().focusVisible());
                view.update(runtime, values);

                // Removing the focused middle row moves focus to the previous neighbor.
                var withoutServer1 = props(false);
                withoutServer1.put("rows", rowsExcept(withoutServer1, "server1"));
                var next = render(instance, module, withoutServer1, 2);
                runtime.setTree(next.root());
                runtime.layout(new MetricsFont(), 0, 0, 716, 422);
                assertNull(runtime.input().state().focusedNode());
                view.update(runtime, withoutServer1);
                UiNode restored = runtime.input().state().focusedNode();
                assertNotNull(restored);
                assertEquals("assignments:rows:item:server0", restored.key());
                assertTrue(restored.state().focusVisible());
                assertSame(require(runtime.root(), "assignments:rows:item:server0"), restored);

                // Stable identity wins over row position; pointer-visible flag is preserved.
                UiNode row2 = require(runtime.root(), "assignments:rows:item:server2");
                runtime.input().focus(row2);
                row2.state().setFocusVisible(false);
                view.update(runtime, withoutServer1);
                var reordered = props(false);
                reordered.put("rows", rowsInOrder(withoutServer1,
                        "server3", "server2", "server0", "server29"));
                var reorderedTree = render(instance, module, reordered, 3);
                runtime.setTree(reorderedTree.root());
                runtime.layout(new MetricsFont(), 0, 0, 716, 422);
                view.update(runtime, reordered);
                UiNode moved = runtime.input().state().focusedNode();
                assertNotNull(moved);
                assertEquals("assignments:rows:item:server2", moved.key());
                assertFalse(moved.state().focusVisible());
                assertSame(require(runtime.root(), "assignments:rows:item:server2"), moved);

                // Removing the first surviving row moves focus to the next surviving row.
                UiNode first = require(runtime.root(), "assignments:rows:item:server3");
                runtime.input().focus(first);
                view.update(runtime, reordered);
                var withoutServer3 = props(false);
                withoutServer3.put("rows", rowsExcept(reordered, "server3"));
                var firstRemoved = render(instance, module, withoutServer3, 4);
                runtime.setTree(firstRemoved.root());
                runtime.layout(new MetricsFont(), 0, 0, 716, 422);
                view.update(runtime, withoutServer3);
                UiNode nextSurvivor = runtime.input().state().focusedNode();
                assertNotNull(nextSurvivor);
                assertEquals("assignments:rows:item:server2", nextSurvivor.key());
                assertTrue(nextSurvivor.state().focusVisible());

                // A disabled address control loses focus instead of being restored.
                UiNode address = require(runtime.root(), "assignments:address");
                runtime.input().focus(address);
                view.update(runtime, withoutServer3);
                withoutServer3.put("fieldDisabled", true);
                withoutServer3.put("fieldEditing", false);
                withoutServer3.put("pendingRemoval", true);
                view.update(runtime, withoutServer3);
                assertNull(runtime.input().state().focusedNode());
                assertTrue(address.state().disabled());
            } finally {
                runtime.releaseDocument();
            }
        }
    }

    @Test
    void componentTabTraversalUsesRuntimeFocusAndRevealsScrolledRows() throws Exception {
        var module = loadAssignmentsModule();
        var values = props(false);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(render(instance, module, values, 1).root());
                runtime.layout(new MetricsFont(), 0, 0, 716, 422);
                var component = attachComponent(runtime, values);

                var seen = new ArrayList<String>();
                float revealAtLastRow = -1f;
                for (int i = 0; i < 31; i++) {
                    component.keyPressed(InputKeys.TAB, InputKeys.TAB, 0);
                    UiNode focused = runtime.input().state().focusedNode();
                    assertNotNull(focused);
                    assertTrue(focused.state().focusVisible(), focused.key());
                    seen.add(focused.key());
                    if (focused.key().equals("assignments:rows:item:server29")) {
                        revealAtLastRow = require(runtime.root(), "assignments:list").state().targetScrollY();
                    }
                }
                assertEquals(31, seen.size());
                assertEquals("assignments:back", seen.getFirst());
                assertEquals("assignments:rows:item:server29", seen.getLast());
                for (String key : List.of("assignments:rows:item:server0", "assignments:rows:item:server29")) {
                    assertTrue(seen.contains(key), () -> "Missing focus target " + key + " in " + seen);
                }
                assertTrue(revealAtLastRow > 0f, "Offscreen row must be revealed in its scroll owner");

                // Shift+Tab uses the runtime traversal in reverse order.
                UiNode row1 = require(runtime.root(), "assignments:rows:item:server1");
                runtime.input().focus(row1);
                component.keyPressed(InputKeys.TAB, InputKeys.TAB, InputModifierMask.SHIFT);
                assertEquals("assignments:rows:item:server0", runtime.input().state().focusedNode().key());
                assertTrue(runtime.input().state().focusedNode().state().focusVisible());

                // Wheel scrolling keeps focus on the current row and moves the scroll target.
                UiNode list = require(runtime.root(), "assignments:list");
                float beforeScroll = list.state().targetScrollY();
                UiNode beforeFocus = runtime.input().state().focusedNode();
                component.scroll(list.bounds().x() + 20, list.bounds().y() + 20, 4);
                assertSame(beforeFocus, runtime.input().state().focusedNode());
                assertEquals("assignments:rows:item:server0", runtime.input().state().focusedNode().key());
                assertNotEquals(beforeScroll, list.state().targetScrollY());
            } finally {
                runtime.releaseDocument();
            }
        }
    }

    @Test
    void componentActivationEscapeAndCloseFollowNativeInputRules() throws Exception {
        var module = loadAssignmentsModule();
        var values = props(false);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(render(instance, module, values, 1).root());
                runtime.layout(new MetricsFont(), 0, 0, 716, 422);
                var component = attachComponent(runtime, values);
                var activations = new AtomicInteger();
                runtime.actions().register("assignments:edit:server1", context -> {
                    activations.incrementAndGet();
                    return true;
                });
                UiNode row = require(runtime.root(), "assignments:rows:item:server1");
                runtime.input().focus(row);

                component.keyPressed(InputKeys.ENTER, InputKeys.ENTER, 0);
                assertEquals(1, activations.get());
                component.keyPressed(InputKeys.SPACE, InputKeys.SPACE, 0);
                assertEquals(2, activations.get());

                float rowX = row.bounds().x() + row.bounds().width() / 2f;
                float rowY = row.bounds().y() + row.bounds().height() / 2f;
                component.click(rowX, rowY, InputKeys.MOUSE_LEFT);
                assertEquals(2, activations.get(), "Press alone must not activate the row");
                assertNotNull(runtime.input().state().pressedNode());
                component.mouseReleased(rowX, rowY, InputKeys.MOUSE_LEFT);
                assertEquals(3, activations.get());
                component.mouseReleased(rowX, rowY, InputKeys.MOUSE_LEFT);
                assertEquals(3, activations.get());

                // Escape cancels the live pointer interaction before it can activate on release.
                component.click(rowX, rowY, InputKeys.MOUSE_LEFT);
                assertNotNull(runtime.input().state().pressedNode());
                component.keyPressed(InputKeys.ESCAPE, InputKeys.ESCAPE, 0);
                assertNull(runtime.input().state().pressedNode());
                assertTrue(component.isActive());
                component.mouseReleased(rowX, rowY, InputKeys.MOUSE_LEFT);
                assertEquals(3, activations.get());
                component.keyPressed(InputKeys.ESCAPE, InputKeys.ESCAPE, 0);
                assertFalse(component.isActive());

                // A stale release after close cannot activate anything.
                component.mouseReleased(rowX, rowY, InputKeys.MOUSE_LEFT);
                assertEquals(3, activations.get());
            } finally {
                runtime.releaseDocument();
            }
        }
    }

    @Test
    void componentCloseCancelsCapturedPressBeforeRelease() throws Exception {
        var module = loadAssignmentsModule();
        var values = props(false);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(render(instance, module, values, 1).root());
                runtime.layout(new MetricsFont(), 0, 0, 716, 422);
                var component = attachComponent(runtime, values);
                var activations = new AtomicInteger();
                runtime.actions().register("assignments:edit:server1", context -> {
                    activations.incrementAndGet();
                    return true;
                });
                UiNode row = require(runtime.root(), "assignments:rows:item:server1");
                float x = row.bounds().x() + row.bounds().width() / 2f;
                float y = row.bounds().y() + row.bounds().height() / 2f;
                component.click(x, y, InputKeys.MOUSE_LEFT);
                assertNotNull(runtime.input().state().pressedNode());
                component.close();
                assertNull(runtime.input().state().pressedNode());
                assertNull(runtime.input().state().focusedNode());
                assertFalse(component.isActive());
                component.mouseReleased(x, y, InputKeys.MOUSE_LEFT);
                assertEquals(0, activations.get());
            } finally {
                runtime.releaseDocument();
            }
        }
    }

    private static ConfigBindingsComponent attachComponent(UiRuntime runtime, Map<String, Object> props) throws Exception {
        var component = new ConfigBindingsComponent();
        setField(component, "runtime", runtime);
        setField(component, "open", true);
        setField(component, "profileId", "p1");
        setField(component, "profileName", "Profile 0");
        var assignments = new LinkedHashMap<String, String>();
        for (Object row : (List<?>) props.get("rows")) {
            assignments.put((String) ((Map<?, ?>) row).get("context"), "p1");
        }
        setField(component, "assignments", assignments);
        ((SingleLineTextInput) getField(component, "address")).setText((String) props.get("value"));
        Method register = ConfigBindingsComponent.class.getDeclaredMethod("registerActions");
        register.setAccessible(true);
        register.invoke(component);
        ((ConfigBindingsView) getField(component, "view")).update(runtime, new LinkedHashMap<>(props));
        return component;
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static Object getField(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static UiScriptModule loadAssignmentsModule() throws Exception {
        ResourceManager resources = (ResourceManager) Proxy.newProxyInstance(
                ConfigAssignmentsRuntimeTest.class.getClassLoader(), new Class<?>[]{ResourceManager.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("listResources")) return Map.of();
                    throw new AssertionError("Missing UI source: " + method.getName());
                });
        return new UiScriptModuleLoader().load(resources,
                UiScriptModuleId.of("combatant:modules/clickgui/config_assignments"));
    }

    private static UiScriptRenderResult render(UiScriptEngine.Instance instance, UiScriptModule module,
                                               Map<String, Object> props, long frame) {
        var result = instance.render(module, new UiScriptRenderContext(frame, 0, 0, 716, 422,
                new UiProps(props)));
        assertTrue(result.success(), () -> String.valueOf(result.error()));
        return result;
    }

    private static UiNode require(UiNode root, String key) {
        UiNode node = find(root, key);
        assertNotNull(node, key);
        return node;
    }

    private static List<Map<String, String>> rowsExcept(Map<String, Object> props, String omitted) {
        var rows = new ArrayList<Map<String, String>>();
        for (Object row : (List<?>) props.get("rows")) {
            Map<?, ?> entry = (Map<?, ?>) row;
            if (!omitted.equals(entry.get("context"))) {
                rows.add(Map.of("context", (String) entry.get("context"),
                        "label", (String) entry.get("label"), "description", (String) entry.get("description")));
            }
        }
        return rows;
    }

    private static List<Map<String, String>> rowsInOrder(Map<String, Object> props, String... contexts) {
        var byContext = new LinkedHashMap<String, Map<String, String>>();
        for (Object row : (List<?>) props.get("rows")) {
            Map<?, ?> entry = (Map<?, ?>) row;
            String context = (String) entry.get("context");
            byContext.put(context, Map.of("context", context, "label", (String) entry.get("label"),
                    "description", (String) entry.get("description")));
        }
        var rows = new ArrayList<Map<String, String>>();
        for (String context : contexts) {
            Map<String, String> row = byContext.get(context);
            if (row != null) rows.add(row);
        }
        for (Map.Entry<String, Map<String, String>> entry : byContext.entrySet()) {
            if (!List.of(contexts).contains(entry.getKey())) rows.add(entry.getValue());
        }
        return rows;
    }

    private static boolean selected(UiNode node) {
        return node.props().get("stateValues") instanceof Map<?, ?> state
                && Boolean.TRUE.equals(state.get("selected"));
    }

    private static Map<String, Object> props(boolean local) {
        var labels = new LinkedHashMap<String, String>();
        for (String key : List.of("back", "title", "connections", "empty_profile", "server", "local",
                "world_folder", "server_address", "world_hint", "server_hint", "current_world",
                "new_server", "current_server", "save", "remove", "cancel", "new_assignment",
                "editing_assignment", "deleting_assignment", "remove_confirm")) labels.put(key, key);
        var rows = new ArrayList<Map<String, String>>();
        for (int i = 0; i < 30; i++) {
            rows.add(Map.of("context", "server" + i, "label", "server" + i, "description", "server"));
        }
        var props = new LinkedHashMap<String, Object>();
        props.put("labels", labels);
        props.put("colors", Map.of());
        props.put("rows", rows);
        props.put("profileName", "Profile 0");
        props.put("context", "server0");
        props.put("value", local ? "world0" : "server0");
        props.put("local", local);
        props.put("fieldEditing", false);
        props.put("fieldDisabled", false);
        props.put("editingExisting", false);
        props.put("pendingRemoval", false);
        props.put("assignedSummary", "Assigned profile");
        props.put("saveLabel", "save");
        props.put("currentLabel", local ? "current_world" : "current_server");
        props.put("canSave", true);
        props.put("canCancel", true);
        props.put("canRemove", true);
        props.put("currentAvailable", true);
        return props;
    }

    private static UiNode find(UiNode root, String key) {
        if (root.key().equals(key)) return root;
        for (var child : root.children()) {
            UiNode found = find(child, key);
            if (found != null) return found;
        }
        return null;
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

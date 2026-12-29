/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.text.TextRenderer;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Real host integration check: the production ClickGui native program must travel through
 * {@link CachedUiScriptRuntime#bakeTracked} and reconcile into a live {@link UiRuntime}.
 * Stable frames must not re-enter any script renderer; prop changes must publish a new native
 * tree through the worker lane and update the retained document.
 */
final class RetainedWorkspaceRuntimeTest {
    private static final String KEY = "native-clickgui";

    @Test
    void trackedNativeWorkspaceUpdatesAndSkipsScriptOnStableFrames() throws Exception {
        UiScriptModuleHandle handle = new UiScriptModuleHandle(UiProgramCompilerTest.CLICK_GUI);
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(UiProgramCompilerTest.clickGuiSources()));
        UiScriptModule module = handle.module();
        assertNotNull(module);

        Map<String, Object> props = UiProgramCompilerTest.clickGuiProps();
        TextRenderer font = CultHaloLayoutTest.fakeFont();
        float width = 1920, height = 1080;
        CachedUiScriptRuntime cached = new CachedUiScriptRuntime(CachedUiScriptRuntime.Reporter.NOOP, true);
        try {
            UiRuntime runtime = awaitPublication(cached, handle, module, props, font, width, height,
                    null, "workspace", null);
            assertNotNull(UiRuntimeFind.find(runtime.root(), "categories"));
            UiNode combatPanel = UiRuntimeFind.find(runtime.root(), "category:combat");
            assertNotNull(combatPanel);
            assertNotNull(UiRuntimeFind.find(runtime.root(), "module:combat"));
            assertTrue(combatPanel.bounds().width() > 150, combatPanel.bounds().toString());
            assertTrue(combatPanel.bounds().height() > 150, combatPanel.bounds().toString());
            assertTrue(combatPanel.bounds().x() >= 0
                    && combatPanel.bounds().x() + combatPanel.bounds().width() <= width + 1,
                    combatPanel.bounds().toString());
            UiScriptRenderResult.Publication initial = cached.ownerProgress(KEY).acknowledged();
            assertNotNull(initial);

            // Stable frames: same props, no worker dispatch, no tree reconciliation.
            long revision = runtime.treeRevision();
            long started = System.nanoTime();
            int frames = 1000;
            for (int i = 0; i < frames; i++) {
                assertSame(runtime, cached.bakeTracked(handle, module, KEY, width, height, font,
                        0, 0, width, height, () -> props));
            }
            long stableElapsed = System.nanoTime() - started;
            assertEquals(revision, runtime.treeRevision());
            assertEquals(initial, cached.ownerProgress(KEY).acknowledged());
            System.out.printf("Tracked native workspace stable frames: %d in %.2f ms (%.3f us/frame)%n",
                    frames, stableElapsed / 1e6, stableElapsed / frames / 1e3);

            // One field changes (search text): the worker evaluates only dependent native
            // instructions and the retained runtime updates the search value/clear button.
            long updateStarted = System.nanoTime();
            props.put("search", "alpha");
            props.put("searchFocused", true);
            UiRuntime updated = awaitPublication(cached, handle, module, props, font, width, height,
                    initial, "workspace", root -> {
                        UiNode value = UiRuntimeFind.find(root, "workspace:search:value");
                        return value != null && "alpha".equals(value.props().string("text", ""))
                                && UiRuntimeFind.find(root, "workspace:search:clear") != null
                                && UiRuntimeFind.find(root, "workspace:search:caret") != null;
                    });
            long updateElapsed = System.nanoTime() - updateStarted;
            assertSame(runtime, updated);
            assertTrue(cached.ownerProgress(KEY).acknowledged().revision() > initial.revision());
            System.out.printf("Tracked native workspace field update (incl. worker round-trip): %.2f ms%n",
                    updateElapsed / 1e6);

            // A structural change (opening module settings) resolves retained conditionals
            // and nested each branches on the owner without rebuilding unchanged native specs.
            @SuppressWarnings("unchecked")
            var panels = (java.util.List<Object>) props.get("panels");
            @SuppressWarnings("unchecked")
            Map<String, Object> combat = (Map<String, Object>) panels.get(0);
            var beforeDetail = cached.ownerProgress(KEY).acknowledged();
            combat.put("moduleId", "combat");
            combat.put("title", "Combat");
            Map<String, Object> boolRow = new LinkedHashMap<>();
            boolRow.put("key", "module:combat:enabled"); boolRow.put("kind", "boolean");
            boolRow.put("label", "Enabled"); boolRow.put("value", "ON"); boolRow.put("selected", true);
            boolRow.put("editable", true);
            boolRow.put("action", "workspace:setting:toggle:module:combat:enabled");
            Map<String, Object> numberRow = new LinkedHashMap<>();
            numberRow.put("key", "module:combat:speed"); numberRow.put("kind", "number");
            numberRow.put("label", "Speed"); numberRow.put("value", "1.5"); numberRow.put("numericValue", 1.5);
            numberRow.put("min", 0.0); numberRow.put("max", 3.0); numberRow.put("editable", true);
            Map<String, Object> optionA = new LinkedHashMap<>();
            optionA.put("id", "a"); optionA.put("label", "Alpha"); optionA.put("labelWidth", 19); optionA.put("selected", false);
            optionA.put("action", "workspace:setting:choice:module:combat:mode:a");
            Map<String, Object> optionB = new LinkedHashMap<>();
            optionB.put("id", "b"); optionB.put("label", "Beta"); optionB.put("labelWidth", 19); optionB.put("selected", true);
            optionB.put("action", "workspace:setting:choice:module:combat:mode:b");
            Map<String, Object> choiceRow = new LinkedHashMap<>();
            choiceRow.put("key", "module:combat:mode"); choiceRow.put("kind", "choice");
            choiceRow.put("label", "Mode"); choiceRow.put("value", "B"); choiceRow.put("editable", true);
            choiceRow.put("options", java.util.List.of(optionA, optionB));
            combat.put("settings", java.util.List.of(boolRow, numberRow, choiceRow));
            awaitPublication(cached, handle, module, props, font, width, height, beforeDetail, "workspace",
                    root -> UiRuntimeFind.find(root, "category:combat:back") != null
                            && UiRuntimeFind.find(root, "module:combat:enabled") != null
                            && UiRuntimeFind.find(root, "module:combat:speed:number") != null
                            && UiRuntimeFind.find(root, "module:combat:mode:option:b") != null);
        } finally {
            cached.reset();
        }
    }

    private static UiRuntime awaitPublication(CachedUiScriptRuntime cached,
                                              UiScriptModuleHandle handle,
                                              UiScriptModule module,
                                              Map<String, Object> props,
                                              TextRenderer font,
                                              float width,
                                              float height,
                                              UiScriptRenderResult.Publication previous,
                                              String expectedRootKey,
                                              java.util.function.Predicate<UiNode> condition) throws Exception {
        long deadline = System.nanoTime() + 15_000_000_000L;
        do {
            UiRuntime runtime = cached.bakeTracked(handle, module, KEY, width, height, font,
                    0, 0, width, height, () -> props);
            if (runtime != null && runtime.root() != null) {
                var progress = cached.ownerProgress(KEY);
                if (progress != null && progress.applied() != null
                        && (previous == null || !progress.applied().equals(previous))
                        && progress.applied().equals(progress.acknowledged())
                        && !progress.scalarAdmissionPending()
                        && expectedRootKey.equals(runtime.root().key())
                        && (condition == null || condition.test(runtime.root()))) {
                    runtime.render(null);
                    return runtime;
                }
            }
            Thread.sleep(1);
        } while (System.nanoTime() < deadline);
        throw new AssertionError("Timed out waiting for native workspace publication; last progress="
                + cached.ownerProgress(KEY));
    }

    private static final class UiRuntimeFind {
        static UiNode find(UiNode node, String key) {
            if (node == null) return null;
            if (key.equals(node.key())) return node;
            for (UiNode child : node.children()) {
                UiNode found = find(child, key);
                if (found != null) return found;
            }
            return null;
        }
    }
}

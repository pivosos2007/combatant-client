/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiRuntimePropsViewTest {
    @Test void namedOnlyRuntimeCopySupportsMapOperationsAndFurtherCopies() {
        var props = new UiProps(Map.of("opacity", 0f)).runtimeCopy(1);
        assertTrue(props.updateRuntimeFloat("opacity", .5f));
        var view = props.values();
        view.put("nullable", null);
        assertEquals(2, view.size());
        assertTrue(view.containsKey("nullable"));
        assertNull(view.get("nullable"));
        var expected = new LinkedHashMap<String, Object>();
        expected.put("opacity", .5f);
        expected.put("nullable", null);
        assertEquals(expected, view);
        assertEquals(view, expected);
        assertEquals(expected, props.runtimeCopy(1).values());
        var patched = props.withPatch(Map.of("opacity", .75f));
        assertEquals(.75f, patched.number("opacity", -1));
        assertTrue(patched.containsKey("nullable"));
        assertEquals(.5f, props.number("opacity", -1));
        view.clear();
        assertTrue(view.isEmpty());
        assertTrue(view.entrySet().isEmpty());
    }

    @Test void retainedViewSurvivesFirstSlotBindingAndMixedWrites() {
        var props = new UiProps(Map.of("opacity", 0f, "label", "a")).runtimeCopy(2);
        var view = props.values();
        assertEquals(2, view.size());
        int slot = props.bindRuntimeSlot("opacity");
        int absent = props.bindRuntimeSlot("notWritten");
        assertNotEquals(slot, absent);
        assertEquals(2, view.size());
        assertFalse(view.containsKey("notWritten"));
        assertTrue(props.updateRuntimeFloat(slot, .25f));
        view.put("label", "b");
        assertEquals(Map.of("opacity", .25f, "label", "b"), view);
        assertEquals(2, view.entrySet().size());
        assertEquals(.25f, view.remove("opacity"));
        assertEquals(Map.of("label", "b"), view);
        view.clear();
        assertTrue(view.isEmpty());
        assertTrue(props.updateRuntimeFloat(slot, .9f));
        assertEquals(Map.of("opacity", .9f), view);
    }

    @Test void mountedNamedPatchCanBeReadBeforeTypedProgramBinds() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(new UiNodeSpec("root", UiNodeType.PANEL, new UiProps(Map.of("opacity", 0f)),
                    UiStyle.DEFAULT, "", List.of()));
            var root = runtime.root();
            assertEquals(1, runtime.patchPropsByKey(Map.of("root", Map.of("opacity", .5f))));
            var view = root.props().values();
            assertEquals(Map.of("opacity", .5f), view);
            assertEquals(1, view.size());
            var patches = new UiDynamicPatchBuffer();
            int opacity = patches.propertyHandle("root", "opacity");
            patches.beginFrame();
            patches.putFloat(opacity, .75f);
            assertEquals(1, runtime.applyDynamicProps(patches));
            assertSame(view, root.props().values());
            assertEquals(Map.of("opacity", .75f), view);
            assertFalse(runtime.lastPropPatchRequiresLayout());
        } finally { runtime.releaseDocument(); }
    }
}

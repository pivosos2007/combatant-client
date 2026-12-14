/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiDynamicWriterCoherenceTest {
    private static UiRuntime document() {
        var runtime = new UiRuntime();
        runtime.setTree(new UiNodeSpec("root", UiNodeType.SHAPE,
                new UiProps(Map.of("intrinsicWidth", 10f, "opacity", 0f, "count", 1, "disabled", false,
                        "label", "initial")), UiStyle.DEFAULT, "", List.of()));
        return runtime;
    }

    private static int width(UiRuntime runtime, UiDynamicPatchBuffer writer, int slot, float value) {
        writer.beginFrame();
        writer.putFloat(slot, value);
        return runtime.applyDynamicProps(writer);
    }

    @Test void competingBuffersReassertIdenticalInputAgainstLiveValue() {
        var runtime = document();
        try {
            var a = new UiDynamicPatchBuffer();
            var b = new UiDynamicPatchBuffer();
            int aSlot = a.propertyHandle("root", "intrinsicWidth");
            int bSlot = b.propertyHandle("root", "intrinsicWidth");
            assertEquals(1, width(runtime, a, aSlot, 20f));
            assertEquals(1, width(runtime, b, bSlot, 30f));
            var root = runtime.root();
            root.finishMeasurement();
            root.finishAssignment();
            assertEquals(1, width(runtime, a, aSlot, 20f));
            assertEquals(20f, root.props().number("intrinsicWidth", -1));
            assertTrue(root.measureDirty());
            assertTrue(runtime.lastPropPatchRequiresLayout());
            root.finishMeasurement();
            root.finishAssignment();
            assertEquals(0, width(runtime, a, aSlot, 20f));
            assertFalse(root.measureDirty());
            assertFalse(root.assignmentDirty());
            assertFalse(runtime.lastPropPatchRequiresLayout());
            assertEquals(0, a.keyLookups());
        } finally { runtime.releaseDocument(); }
    }

    @Test void directNativeAndMapWritesCannotLeaveCompiledValuesStale() {
        var runtime = document();
        try {
            var writer = new UiDynamicPatchBuffer();
            int slot = writer.propertyHandle("root", "intrinsicWidth");
            assertEquals(1, width(runtime, writer, slot, 20f));
            var root = runtime.root();
            assertTrue(root.patchFloatProp("intrinsicWidth", 25f));
            assertEquals(1, width(runtime, writer, slot, 20f));
            assertEquals(1, runtime.patchPropsByKey(Map.of("root", Map.of("intrinsicWidth", 35f))));
            assertEquals(1, width(runtime, writer, slot, 20f));
            assertEquals(20f, root.props().number("intrinsicWidth", -1));
            writer.beginFrame();
            root.patchFloatProp("intrinsicWidth", 45f);
            assertEquals(0, runtime.applyDynamicProps(writer));
            assertEquals(45f, root.props().number("intrinsicWidth", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void storageReplacementRebindsOnlyTheActiveTarget() {
        var runtime = document();
        try {
            var writer = new UiDynamicPatchBuffer();
            int width = writer.propertyHandle("root", "intrinsicWidth");
            assertEquals(1, width(runtime, writer, width, 20f));
            var root = runtime.root();
            long revision = runtime.treeRevision();
            root.setProps(new UiProps(Map.of("intrinsicWidth", 7f, "opacity", .5f)));
            int otherSlot = root.bindDynamicProperty("opacity");
            assertEquals(0, otherSlot);
            assertEquals(revision, runtime.treeRevision());
            assertEquals(1, width(runtime, writer, width, 20f));
            assertEquals(20f, root.props().number("intrinsicWidth", -1));
            assertEquals(.5f, root.props().number("opacity", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void typedAndObjectWritersCompareTheCurrentSlotWithExactWrapperSemantics() {
        var runtime = document();
        try {
            var a = new UiDynamicPatchBuffer();
            var b = new UiDynamicPatchBuffer();
            a.beginFrame();
            a.putInt("root", "count", 2);
            a.putBoolean("root", "disabled", true);
            a.put("root", "label", "a");
            a.putFloat("root", "opacity", -0f);
            assertEquals(4, runtime.applyDynamicProps(a));
            b.beginFrame();
            b.put("root", "count", 2);
            b.put("root", "disabled", true);
            b.put("root", "label", "a");
            b.put("root", "opacity", -0f);
            assertEquals(0, runtime.applyDynamicProps(b));
            b.beginFrame();
            b.putInt("root", "count", 3);
            b.putBoolean("root", "disabled", false);
            b.put("root", "label", "b");
            b.putFloat("root", "opacity", 0f);
            assertEquals(4, runtime.applyDynamicProps(b));
            assertFalse(runtime.root().state().disabled());
            assertEquals(4, runtime.applyDynamicProps(a));
            var root = runtime.root();
            assertEquals(2, root.props().get("count"));
            assertTrue(root.state().disabled());
            assertEquals("a", root.props().get("label"));
            assertEquals(Float.floatToIntBits(-0f), Float.floatToIntBits(root.props().number("opacity", 1f)));
            assertEquals(0, runtime.applyDynamicProps(a));
        } finally { runtime.releaseDocument(); }
    }
}

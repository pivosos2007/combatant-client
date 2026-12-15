/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UiRenderProgramTest {
    @Test
    void encodesNestedNodesInDrawOrderAndCanSkipEntireSubtrees() {
        UiNode root = UiNode.fromSpec(UiNodeSpec.root(
                UiNodeSpec.panel("first", UiStyle.DEFAULT,
                        UiNodeSpec.text("child", "txt", UiStyle.DEFAULT)),
                UiNodeSpec.text("second", "txt2", UiStyle.DEFAULT)));
        UiRenderProgram tape = UiRenderProgram.compile(root);
        assertNotNull(tape);
        assertEquals(8, tape.length); // 4 nodes, enter + leave
        assertEquals("root", tape.nodes[0].key());
        assertEquals("first", tape.nodes[1].key());
        assertEquals("child", tape.nodes[2].key());
        assertEquals(UiRenderProgram.LEAVE, tape.operation[3]);
        assertEquals("first", tape.nodes[4].key());
        assertEquals("second", tape.nodes[5].key());
        assertEquals(5, tape.jump[1]); // skip first and all of its descendants
        assertEquals(7, tape.jump[5]);
        assertEquals(8, tape.jump[0]);
        assertEquals(3, tape.nodeContexts.length); // max depth 2, preallocated
    }

    @Test
    void handlesNullRootAndLeaf() {
        assertNull(UiRenderProgram.compile(null));
        UiRenderProgram tape = UiRenderProgram.compile(UiNode.fromSpec(UiNodeSpec.root()));
        assertEquals(2, tape.length);
        assertEquals(2, tape.jump[0]);
        assertEquals(1, tape.childContexts.length);
    }

    @Test
    void guardedTapePublicationKeepsOldTapeOnDenialOrFailure() throws Exception {
        var renderer = new UiRenderer(new UiTextRenderer());
        var first = UiNode.fromSpec(UiNodeSpec.root());
        var second = UiNode.fromSpec(UiNodeSpec.root(UiNodeSpec.text("new", "text", UiStyle.DEFAULT)));
        renderer.compile(first);
        var original = tape(renderer);
        assertFalse(renderer.tryCompile(second, () -> false));
        assertSame(original, tape(renderer));
        assertThrows(IllegalStateException.class, () -> renderer.tryCompile(second, () -> {
            throw new IllegalStateException("admission failed");
        }));
        assertSame(original, tape(renderer));
        assertFalse(renderer.tryCompile(null, () -> false));
        assertSame(original, tape(renderer));
        assertTrue(renderer.tryCompile(second, () -> true));
        assertSame(second, tape(renderer).root);
        assertEquals(4, tape(renderer).length);
        assertTrue(renderer.tryCompile(null, () -> true));
        assertNull(tape(renderer));
    }

    @Test
    void nativeVetoRetainsTapeAndRevisionsAndChecksEvenWithoutTapeChange() throws Exception {
        var runtime = new UiRuntime();
        try {
            var first = UiNodeSpec.root(UiNodeSpec.text("first", "text", UiStyle.DEFAULT));
            var second = UiNodeSpec.root(UiNodeSpec.text("second", "text", UiStyle.DEFAULT));
            runtime.setTree(first);
            var root = runtime.root();
            var child = root.children().getFirst();
            var field = UiRuntime.class.getDeclaredField("renderer");
            field.setAccessible(true);
            var renderer = (UiRenderer) field.get(runtime);
            var original = tape(renderer);
            long tree = runtime.treeRevision(), render = runtime.renderProgramRevision();
            long layout = runtime.layoutRevision();
            var checks = new java.util.concurrent.atomic.AtomicInteger();
            assertFalse(runtime.trySetTree(second, () -> {
                checks.incrementAndGet();
                assertSame(root, runtime.root());
                assertEquals("second", root.children().getFirst().key());
                return false;
            }));
            assertSame(child, root.children().getFirst());
            assertSame(original, tape(renderer));
            assertEquals(tree, runtime.treeRevision());
            assertEquals(render, runtime.renderProgramRevision());
            assertEquals(layout, runtime.layoutRevision());
            assertFalse(runtime.trySetTree(first, () -> { checks.incrementAndGet(); return false; }));
            assertSame(original, tape(renderer));
            assertEquals(2, checks.get());
            assertTrue(runtime.trySetTree(second, () -> { checks.incrementAndGet(); return true; }));
            assertEquals(3, checks.get());
            assertNotSame(original, tape(renderer));
            assertSame(root.children().getFirst(), tape(renderer).nodes[1]);
            assertEquals(render + 1, runtime.renderProgramRevision());
        } finally { runtime.releaseDocument(); }
    }

    private static UiRenderProgram tape(UiRenderer renderer) throws ReflectiveOperationException {
        var field = UiRenderer.class.getDeclaredField("program");
        field.setAccessible(true);
        return (UiRenderProgram) field.get(renderer);
    }
}

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.renderer.ui.runtime.action.UiActionRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.error.UiErrorPolicy;
import combatant.client.render.engine.renderer.ui.runtime.style.UiInlineStyle;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class UiInputDispatcherTest {
    private static UiNodeSpec panelSpec(String key, Map<String, String> events) {
        return new UiNodeSpec(key, UiNodeType.PANEL, UiProps.EMPTY, UiStyle.DEFAULT, "",
                UiInlineStyle.EMPTY, events, Map.of(), List.of());
    }

    private static UiNode treeWith(UiNodeSpec... children) {
        UiNodeSpec rootSpec = new UiNodeSpec("root", UiNodeType.ROOT, UiProps.EMPTY, UiStyle.DEFAULT, "",
                UiInlineStyle.EMPTY, Map.of(), Map.of(), List.of(children));
        UiNode root = UiNode.fromSpec(rootSpec);
        root.setBounds(new UiBounds(0, 0, 200, 200));
        return root;
    }

    @Test
    void secondPressWhilePressedIsRejectedAndKeepsActivePress() {
        UiInputDispatcher dispatcher = new UiInputDispatcher(new UiActionRegistry());
        UiNode root = treeWith(panelSpec("a", Map.of()), panelSpec("b", Map.of()));
        UiNode nodeA = root.children().get(0);
        UiNode nodeB = root.children().get(1);
        nodeA.setBounds(new UiBounds(0, 0, 50, 50));
        nodeB.setBounds(new UiBounds(60, 0, 50, 50));

        assertTrue(dispatcher.pointerDown(root, new UiPointerEvent(10, 10, 0)));
        assertSame(nodeA, dispatcher.state().pressedNode());
        assertTrue(nodeA.state().active());

        assertFalse(dispatcher.pointerDown(root, new UiPointerEvent(70, 10, 0)));
        assertSame(nodeA, dispatcher.state().pressedNode());
        assertTrue(nodeA.state().active());
        assertFalse(nodeB.state().active());
    }

    @Test
    void mismatchedButtonReleaseDoesNotFireSecondaryClickOrDropActivePress() {
        List<String> fired = new ArrayList<>();
        UiActionRegistry actions = new UiActionRegistry();
        actions.register("primary", ctx -> fired.add("primary"));
        actions.register("secondary", ctx -> fired.add("secondary"));

        UiInputDispatcher dispatcher = new UiInputDispatcher(actions);
        UiNode root = treeWith(panelSpec("btn", Map.of("click", "primary", "secondaryClick", "secondary")));
        UiNode button = root.children().get(0);
        button.setBounds(new UiBounds(0, 0, 80, 40));

        assertTrue(dispatcher.pointerDown(root, new UiPointerEvent(20, 20, 0)));
        assertSame(button, dispatcher.state().pressedNode());
        assertEquals(0, dispatcher.state().pressedButton());

        assertFalse(dispatcher.pointerUp(root, new UiPointerEvent(20, 20, 1)));
        assertTrue(fired.isEmpty());
        assertSame(button, dispatcher.state().pressedNode());
        assertEquals(0, dispatcher.state().pressedButton());
        assertTrue(button.state().active());

        assertTrue(dispatcher.pointerUp(root, new UiPointerEvent(20, 20, 0)));
        assertEquals(List.of("primary"), fired);
        assertNull(dispatcher.state().pressedNode());
        assertEquals(-1, dispatcher.state().pressedButton());
        assertFalse(button.state().active());
    }

    @Test
    void setTreePrunesDetachedNodesFromInputStateAndPreservesMountedNodes() {
        UiRuntime runtime = new UiRuntime();
        runtime.setErrorPolicy(UiErrorPolicy.THROW);

        UiNodeSpec initialSpec = UiNodeSpec.root(
                new UiNodeSpec("kept", UiNodeType.PANEL, UiProps.EMPTY, UiStyle.DEFAULT, "", List.of()),
                new UiNodeSpec("removed", UiNodeType.SCROLL, UiProps.EMPTY, UiStyle.DEFAULT, "", List.of())
        );
        runtime.setTree(initialSpec);
        UiNode kept = runtime.root().children().get(0);
        UiNode removed = runtime.root().children().get(1);

        UiInputDispatcher dispatcher = runtime.input();
        dispatcher.focus(removed);
        removed.state().setHovered(true);
        removed.state().setActive(true);
        removed.state().setScrollbarDragging(true);
        removed.state().setScrollbarHovered(true);
        dispatcher.state().setHoveredNode(removed);
        dispatcher.state().setPressedNode(removed);
        dispatcher.state().setPressedButton(0);
        dispatcher.state().setScrollOwner(removed);
        dispatcher.state().setScrollbarHoverNode(removed);

        UiNodeSpec updatedSpec = UiNodeSpec.root(
                new UiNodeSpec("kept", UiNodeType.PANEL, UiProps.EMPTY, UiStyle.DEFAULT, "", List.of())
        );
        runtime.setTree(updatedSpec);

        assertFalse(removed.state().hovered());
        assertFalse(removed.state().active());
        assertFalse(removed.state().focused());
        assertFalse(removed.state().focusVisible());
        assertFalse(removed.state().scrollbarDragging());
        assertFalse(removed.state().scrollbarHovered());
        assertNull(dispatcher.state().hoveredNode());
        assertNull(dispatcher.state().pressedNode());
        assertEquals(-1, dispatcher.state().pressedButton());
        assertNull(dispatcher.state().focusedNode());
        assertNull(dispatcher.state().scrollOwner());
        assertNull(dispatcher.state().scrollbarHoverNode());

        // A still-mounted node remains retained across reconciliation.
        dispatcher.focus(kept);
        kept.state().setHovered(true);
        dispatcher.state().setHoveredNode(kept);
        runtime.setTree(updatedSpec);
        assertSame(kept, dispatcher.state().focusedNode());
        assertSame(kept, dispatcher.state().hoveredNode());
        assertTrue(kept.state().focused());
        assertTrue(kept.state().hovered());
    }
}

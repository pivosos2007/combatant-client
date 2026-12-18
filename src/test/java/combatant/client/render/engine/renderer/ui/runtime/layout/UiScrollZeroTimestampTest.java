/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.layout;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.reconcile.UiReconciler;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class UiScrollZeroTimestampTest {
    @Test
    void smoothScrollKeepsSecondFrameDeltaWhenFirstTickIsZero() {
        UiNode root = new UiReconciler().reconcile(null, new UiNodeSpec("root", UiNodeType.SCROLL,
                UiProps.EMPTY, UiStyle.builder().overflow(UiOverflow.SCROLL_Y).build(), "", List.of()));
        root.setBounds(new UiBounds(0, 0, 100, 100));
        root.state().setContentSize(100, 200);
        root.state().setTargetScroll(0, 50);
        assertFalse(UiScrollRuntime.tick(root, 0L));
        assertEquals(0f, root.state().scrollY());
        assertTrue(UiScrollRuntime.tick(root, 16_000_000L));
        assertTrue(root.state().scrollY() > 0f);
    }
}

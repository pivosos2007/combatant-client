/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.preview;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class VisualPreviewDataTest {

    @AfterEach
    void clearActivePreview() {
        VisualPreviewData active = VisualPreviewData.active();
        if (active != null) active.deactivate();
    }

    @Test
    void noOpenGuiHasNoActivePreviewAndSubjectScopeRestoresAfterExceptions() {
        assertFalse(VisualPreviewData.isRenderingSubject());
        assertFalse(VisualPreviewData.isPreviewingModule("viewmodel"));
        assertFalse(VisualPreviewRuntime.isActive());
        assertNull(VisualPreviewRuntime.activeScreen());

        try (VisualPreviewData.Scope outer = VisualPreviewData.enterSubjectRender()) {
            assertTrue(VisualPreviewData.isRenderingSubject());
            try (VisualPreviewData.Scope inner = VisualPreviewData.enterSubjectRender()) {
                assertTrue(VisualPreviewRuntime.isRenderingSubject());
            }
            assertTrue(VisualPreviewData.isRenderingSubject());
        }
        assertFalse(VisualPreviewData.isRenderingSubject());

        try (VisualPreviewData.Scope failing = VisualPreviewData.enterSubjectRender()) {
            assertTrue(VisualPreviewData.isRenderingSubject());
            throw new IllegalStateException("expected");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("expected"));
        }
        assertFalse(VisualPreviewData.isRenderingSubject());

        VisualPreviewData.Scope once = VisualPreviewData.enterSubjectRender();
        once.close();
        once.close();
        assertFalse(VisualPreviewData.isRenderingSubject());
    }

    @Test
    void safeAndWorldRequiredPreviewDataStayDistinctAndOwnedByIdentity() {
        VisualPreviewData safe = new VisualPreviewData("item:minecraft:stone", false);
        safe.activate();
        assertTrue(safe.isActive());
        assertFalse(safe.requiresWorld());
        assertFalse(VisualPreviewData.isPreviewingModule("viewmodel"));
        assertFalse(VisualPreviewData.isPreviewingModule("chams"));
        safe.deactivate();
        assertFalse(safe.isActive());
        assertNull(VisualPreviewData.active());

        VisualPreviewData hand = new VisualPreviewData("hands:viewmodel", true);
        hand.activate();
        assertTrue(hand.requiresWorld());
        assertTrue(VisualPreviewData.isPreviewingModule("viewmodel"));
        assertTrue(VisualPreviewData.isPreviewingModule(" VIEWMODEL "));
        assertFalse(VisualPreviewData.isPreviewingModule("chams"));
        assertSame(hand, VisualPreviewData.active());

        // Activating a replacement makes the previous descriptor inert; stale screens cannot clear the new one.
        VisualPreviewData replacement = new VisualPreviewData("hands:chams", false);
        replacement.activate();
        assertTrue(VisualPreviewData.isPreviewingModule("chams"));
        assertFalse(VisualPreviewData.isPreviewingModule("viewmodel"));
        hand.deactivate();
        assertSame(replacement, VisualPreviewData.active());
        replacement.deactivate();
        assertNull(VisualPreviewData.active());
        assertFalse(VisualPreviewData.isPreviewingModule("chams"));
    }

    @Test
    void runtimeScreenFacadeDoesNotReportActiveWithoutOpenScreen() {
        VisualPreviewData data = new VisualPreviewData("hands:viewmodel", true);
        data.activate();
        assertFalse(VisualPreviewRuntime.isActive());
        assertNull(VisualPreviewRuntime.activeScreen());
        assertFalse(VisualPreviewRuntime.isPreviewingModule("viewmodel"));
        assertTrue(VisualPreviewData.isPreviewingModule("viewmodel"));
        data.deactivate();
    }
}

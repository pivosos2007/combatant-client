/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.gui.clickgui.sections.dev;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class GalleryNotificationStackTest {
    private static final long SECOND = 1_000_000_000L;

    private static List<Long> ids(UiLabNotificationStack toasts) {
        return toasts.models().stream().map(model -> (Long) model.get("id")).toList();
    }

    private static List<Integer> progress(UiLabNotificationStack toasts) {
        return toasts.models().stream().map(model -> (Integer) model.get("progress")).toList();
    }

    @Test
    void collectorOrdersPublishesAndEvictsOldestWhileEachEntryEntersOnNextFrame() {
        UiLabNotificationStack toasts = new UiLabNotificationStack();
        long t = 10L * SECOND;
        toasts.push("default");
        toasts.push("close");
        toasts.push("success");
        toasts.sync(t, false);
        assertEquals(List.of(1L, 2L, 3L), ids(toasts), "collector insertion order is presentation order");
        assertEquals(List.of(0, 0, 0), progress(toasts), "new entries start hidden for enter motion");
        assertEquals(List.of(false, true, true), toasts.models().stream()
                .map(model -> (Boolean) model.get("closeButton")).toList(), "close metadata preserved");
        assertEquals("success", toasts.models().get(2).get("rim"), "success severity maps to success rim");
        assertEquals("Saved to workspace", toasts.models().get(2).get("title"), "title parsed from notification");
        assertEquals("Your changes are synced. You can continue editing or invite collaborators.",
                toasts.models().get(2).get("description"), "description parsed from notification");

        t += SECOND / 60;
        toasts.sync(t, false);
        assertEquals(List.of(1, 1, 1), progress(toasts), "second frame targets visible enter progress");

        toasts.push("error");
        toasts.push("default");
        t += SECOND / 60;
        toasts.sync(t, false);
        assertEquals(List.of(1L, 2L, 3L, 4L, 5L), ids(toasts),
                "capacity eviction keeps a retiring oldest entry behind the retained batch");
        assertEquals(List.of(0, 1, 1, 0, 0), progress(toasts),
                "evicted entry exits, new entry enters, undisturbed entries stay visible");
        assertEquals("Copied to clipboard", toasts.models().get(1).get("title"), "retained order follows collector");
        assertEquals("Saved to workspace", toasts.models().get(2).get("title"), "success entry keeps its position");
    }

    @Test
    void hoverPausesTimersAndOnlyFrontEntryCountsDownWhileCollapsed() {
        UiLabNotificationStack toasts = new UiLabNotificationStack();
        long t = 20L * SECOND;
        toasts.push("default");
        toasts.push("default");
        toasts.sync(t, false);
        t += SECOND / 60;
        toasts.sync(t, false);
        assertEquals(List.of(1, 1), progress(toasts));

        toasts.sync(t + 3L * SECOND, true);
        long leave = t + 30L * SECOND;
        toasts.sync(leave, true);
        assertEquals(List.of(1, 1), progress(toasts), "hovered stack never expires");
        assertTrue(toasts.expanded(), "multi-entry hover requests native expansion");
        toasts.sync(leave, false);
        assertFalse(toasts.expanded(), "leaving hover requests native collapse");
        assertEquals(List.of(1, 1), progress(toasts));

        long frontExpire = leave + 4_100_000_000L;
        toasts.sync(frontExpire, false);
        assertEquals(List.of(1, 0), progress(toasts),
                "only the visible front entry times out; the hidden older entry keeps its full lifetime");
        long exitEnd = frontExpire + 200_000_000L;
        toasts.sync(exitEnd, false);
        assertEquals(List.of(1L), ids(toasts), "captured older entry promotes after the exit transition");
        assertEquals(List.of(1), progress(toasts), "promoted entry remains visible");

        long oldExpire = exitEnd + 3_900_000_000L;
        toasts.sync(oldExpire, false);
        assertEquals(List.of(0), progress(toasts), "promoted entry receives its own countdown");
        toasts.sync(oldExpire + 200_000_000L, false);
        assertEquals(List.of(), ids(toasts), "exiting entries remove only after transition completes");
    }

    @Test
    void pausedHiddenEntryKeepsItsRemainingLifetimeWhenPromoted() {
        UiLabNotificationStack toasts = new UiLabNotificationStack();
        long t = 30L * SECOND;
        toasts.push("default");
        toasts.push("default");
        toasts.sync(t, false);
        t += SECOND / 60;
        toasts.sync(t, false);
        // Two seconds pass with the second entry in front.
        toasts.sync(t + 2L * SECOND, false);
        assertEquals(List.of(1, 1), progress(toasts), "older entry is paused while hidden");
        // Front expires after its remaining two seconds, then exits.
        long frontExpire = t + 4_100_000_000L;
        toasts.sync(frontExpire, false);
        assertEquals(List.of(1, 0), progress(toasts));
        long promoted = frontExpire + 200_000_000L;
        toasts.sync(promoted, false);
        assertEquals(List.of(1L), ids(toasts));
        // The older entry still has roughly its original four seconds minus only the
        // brief shared exit frame, not the time it spent hidden behind the front.
        toasts.sync(promoted + 3_500_000_000L, false);
        assertEquals(List.of(1), progress(toasts), "promoted entry is still alive after 3.5s");
        toasts.sync(promoted + 4_200_000_000L, false);
        assertEquals(List.of(0), progress(toasts), "promoted entry expires on its own full countdown");
    }

    @Test
    void explicitDismissAndClearUseCollectorAndRetireAfterExit() {
        UiLabNotificationStack toasts = new UiLabNotificationStack();
        long t = 40L * SECOND;
        toasts.push("success");
        toasts.push("error");
        toasts.push("close");
        toasts.sync(t, false);
        t += SECOND / 60;
        toasts.sync(t, false);
        assertEquals(List.of(1L, 2L, 3L), ids(toasts));

        toasts.dismiss(2, t + 10);
        assertEquals(List.of(1, 0, 1), progress(toasts), "dismissed entry starts exit immediately");
        t += SECOND / 60;
        toasts.sync(t, false);
        assertEquals(List.of(1, 0, 1), progress(toasts), "collector entry no longer presents new target");

        toasts.clear(t + 5);
        assertTrue(toasts.models().stream().allMatch(model -> (Integer) model.get("progress") == 0),
                "clear exits every presented entry");
        long end = t + 5 + 200_000_000L;
        toasts.sync(end, false);
        assertFalse(toasts.hasViews(), "all presentations retire after exit duration");
    }
}

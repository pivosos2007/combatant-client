/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.inventory;

import combatant.client.render.engine.animation.AnimationUtility;

/** Per-screen opening state; input uses the last offset submitted by extraction, in logical GUI pixels. */
public final class VanillaContainerMotion {
    private static final long DURATION_MS = 350L;
    private static final int START_OFFSET = -50;
    private static final ThreadLocal<Integer> EXTRACTION_OFFSET = new ThreadLocal<>();

    private boolean started;
    private boolean settled;
    private long openedAt;
    private int offset;

    public int beginFrame(long now, boolean enabled) {
        if (!started) {
            started = true;
            openedAt = now;
        }
        if (!enabled || now < openedAt || now - openedAt >= DURATION_MS) settled = true;
        offset = settled ? 0 : offsetAt(now - openedAt);
        return offset;
    }

    public boolean isSettled() {
        return settled;
    }

    public int offset() {
        return offset;
    }

    public void layoutChanged() {
        if (started) settled = true;
        offset = 0;
    }

    public void reset() {
        started = false;
        settled = false;
        openedAt = 0L;
        offset = 0;
    }

    public static int offsetAt(long elapsedMs) {
        if (elapsedMs <= 0L) return START_OFFSET;
        if (elapsedMs >= DURATION_MS) return 0;
        return Math.round(START_OFFSET * (1f - AnimationUtility.easeOutBack(elapsedMs / (float) DURATION_MS)));
    }

    public static int displayedOffset(Object screen) {
        return screen instanceof Host host ? host.combatant$containerMotion().offset() : 0;
    }

    public static double localY(Object screen, double screenY) {
        return screenY - displayedOffset(screen);
    }

    /** Nonzero only within a translated container extraction; deferred overlays use screen coordinates. */
    public static int extractionOffset() {
        Integer offset = EXTRACTION_OFFSET.get();
        return offset == null ? 0 : offset;
    }

    public static void withExtractionOffset(int offset, Runnable task) {
        Integer previous = EXTRACTION_OFFSET.get();
        try {
            if (offset == 0) EXTRACTION_OFFSET.remove();
            else EXTRACTION_OFFSET.set(offset);
            task.run();
        } finally {
            if (previous == null) EXTRACTION_OFFSET.remove();
            else EXTRACTION_OFFSET.set(previous);
        }
    }

    public interface Host {
        VanillaContainerMotion combatant$containerMotion();
    }

}

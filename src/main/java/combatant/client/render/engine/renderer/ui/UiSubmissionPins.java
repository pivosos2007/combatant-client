/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import combatant.client.util.logging.DebugLog;

import java.util.ArrayDeque;
import java.util.Objects;

/**
 * Render-thread pins owned by an ordered recording until compilation or discard.
 * Transfer uses the submission backend's existing frame retirement queue, never the
 * extraction frame's fence. A successful transfer removes each pin from CPU ownership.
 */
final class UiSubmissionPins {
    private final ArrayDeque<AutoCloseable> pending = new ArrayDeque<>();
    private RenderResourceManager owner;

    boolean isEmpty() {
        return pending.isEmpty();
    }

    void retain(RenderResourceManager resources, AutoCloseable borrow) {
        Objects.requireNonNull(resources, "resources");
        Objects.requireNonNull(borrow, "borrow");
        if (owner != null && owner != resources) {
            throw new IllegalArgumentException("UI recording cannot mix resource managers");
        }
        pending.addLast(borrow);
        owner = resources;
    }

    /** On mismatch, ownership remains with the recording and the caller must discard it. */
    boolean transferTo(RenderResourceManager resources) {
        if (pending.isEmpty()) return true;
        if (owner != resources) return false;
        while (!pending.isEmpty()) {
            resources.retainFrameBorrow(pending.getFirst());
            pending.removeFirst();
        }
        owner = null;
        return true;
    }

    void discard() {
        Error failure = null;
        while (!pending.isEmpty()) {
            try {
                pending.removeFirst().close();
            } catch (Exception exception) {
                DebugLog.warnOnce("ui.submission.pin.close",
                        "[UI] Unsubmitted resource pin release failed: %s", exception.getClass().getName());
            } catch (Error error) {
                if (failure == null) failure = error;
                else if (failure != error) failure.addSuppressed(error);
            }
        }
        owner = null;
        if (failure != null) throw failure;
    }
}

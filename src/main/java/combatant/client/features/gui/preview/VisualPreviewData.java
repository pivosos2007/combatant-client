/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.preview;

import java.util.Locale;

/**
 * Preview data independent of any screen: the active provider descriptor and the
 * thread-local subject-render scope. The screen owns activation/deactivation.
 */
public final class VisualPreviewData {
    private static final ThreadLocal<Integer> SUBJECT_RENDER_DEPTH = ThreadLocal.withInitial(() -> 0);
    private static volatile VisualPreviewData active;

    private final String providerId;
    private final boolean requiresWorld;

    public VisualPreviewData(String providerId, boolean requiresWorld) {
        this.providerId = providerId == null ? "" : providerId;
        this.requiresWorld = requiresWorld;
    }

    public String providerId() {
        return providerId;
    }

    public boolean requiresWorld() {
        return requiresWorld;
    }

    public void activate() {
        active = this;
    }

    public void deactivate() {
        if (active == this) active = null;
    }

    public boolean isActive() {
        return active == this;
    }

    public static VisualPreviewData active() {
        return active;
    }

    public static boolean isPreviewingModule(String moduleId) {
        VisualPreviewData current = active;
        if (current == null || moduleId == null) return false;
        return ("hands:" + moduleId.trim().toLowerCase(Locale.ROOT)).equals(current.providerId);
    }

    public static boolean isRenderingSubject() {
        return SUBJECT_RENDER_DEPTH.get() > 0;
    }

    public static Scope enterSubjectRender() {
        SUBJECT_RENDER_DEPTH.set(SUBJECT_RENDER_DEPTH.get() + 1);
        return new Scope();
    }

    public static final class Scope implements AutoCloseable {
        private boolean closed;

        private Scope() {
        }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            int next = Math.max(0, SUBJECT_RENDER_DEPTH.get() - 1);
            if (next == 0) SUBJECT_RENDER_DEPTH.remove();
            else SUBJECT_RENDER_DEPTH.set(next);
        }
    }
}

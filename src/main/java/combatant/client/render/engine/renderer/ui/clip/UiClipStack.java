/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.clip;

import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** Renderer-owned logical shape-clip stack behind the {@code ClipFunction} facade. */
public final class UiClipStack {
    private final Deque<UiClipSnapshot> layers = new ArrayDeque<>();
    private long nextSnapshotId = 1L;

    public boolean canPushAnalytic(UiShape shape) {
        return UiClipGeometry.lower(shape) != null;
    }

    public UiClipSnapshot push(UiShape shape) {
        return push(shape, false, () -> {});
    }

    /** Validate and lower before flushing; rejected clips do not mutate the stack. */
    public UiClipSnapshot push(UiShape shape, boolean allowBoundsFallback, Runnable beforePush) {
        UiShape primitive = UiClipGeometry.lower(shape, allowBoundsFallback);
        if (primitive == null) return null;
        beforePush.run();
        UiClipSnapshot parent = current();
        List<UiShape> primitives = new ArrayList<>(parent.primitives().size() + 1);
        primitives.addAll(parent.primitives());
        primitives.add(primitive);
        UiRect bounds = parent.active() ? intersect(parent.logicalBounds(), primitive.bounds()) : primitive.bounds();
        UiClipSnapshot snapshot = new UiClipSnapshot(allocateSnapshotId(), bounds, primitives);
        layers.push(snapshot);
        return snapshot;
    }

    public UiClipSnapshot pop() {
        return layers.poll();
    }

    public UiClipSnapshot current() {
        UiClipSnapshot snapshot = layers.peek();
        return snapshot != null ? snapshot : UiClipSnapshot.NONE;
    }

    public int depth() {
        return layers.size();
    }

    /** Drop abandoned shape clips between frames, without changing snapshot IDs. */
    public void clear() {
        layers.clear();
    }

    private long allocateSnapshotId() {
        long id = nextSnapshotId++;
        if (id == 0L) id = nextSnapshotId++;
        return id;
    }

    private static UiRect intersect(UiRect a, UiRect b) {
        float x1 = Math.max(a.x(), b.x());
        float y1 = Math.max(a.y(), b.y());
        float x2 = Math.min(a.x() + a.width(), b.x() + b.width());
        float y2 = Math.min(a.y() + a.height(), b.y() + b.height());
        return new UiRect(x1, y1, Math.max(0f, x2 - x1), Math.max(0f, y2 - y1));
    }

}

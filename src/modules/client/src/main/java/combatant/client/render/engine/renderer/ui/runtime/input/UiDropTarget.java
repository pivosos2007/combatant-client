/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;

/** Exact native drop zone inside the captured origin's subtree. No second registration, target
 * action dispatch or independent transaction. The route retains this token only for its
 * current candidate and checks it again at final commit. */
public final class UiDropTarget {
    private final UiNode root, origin, target;
    private final UiBounds targetBounds;
    private final UiHitTester hitTester = new UiHitTester();

    private UiDropTarget(UiNode root, UiNode origin, UiNode target) {
        this.root = root; this.origin = origin; this.target = target;
        this.targetBounds = target.bounds();
    }

    /** Capture identity while the target belongs to the source subtree. Cross-container drops
     * need explicit scope-aware arbitration; do not broaden a captured focus scope implicitly. */
    public static UiDropTarget capture(UiRuntime runtime, UiNode origin, UiNode target) {
        if (runtime == null || origin == null || target == null) return null;
        var root = runtime.root();
        return root != null && runtime.input().hasCommittedRoot(root)
                && origin.isInputEligible(root) && target.isInputEligible(root) && inside(target, origin)
                && UiDragGeometry.valid(target.bounds()) && target.bounds().width() > 0 && target.bounds().height() > 0
                ? new UiDropTarget(root, origin, target) : null;
    }

    /** Read-only check suitable for the binding's final setter fence. Uses release coordinates,
     * not the possibly stale hovered node; disabled topmost hits cannot be passed through. */
    public boolean accepts(UiRuntime runtime, UiNode capturedOrigin, UiControlledDrag.Frame frame) {
        if (runtime == null || capturedOrigin != origin || frame == null || !Float.isFinite(frame.x())
                || !Float.isFinite(frame.y()) || !isCurrent(runtime, capturedOrigin)) return false;
        var cursor = hitTester.cursorHitTest(root, frame.x(), frame.y()).node();
        if (cursor == null || !cursor.isInputEligible(root) || !inside(cursor, target)) return false;
        var hit = hitTester.hitTest(root, frame.x(), frame.y()).node();
        return hit != null && hit.isInputEligible(root) && inside(hit, target) && isCurrent(runtime, capturedOrigin);
    }

    boolean isCurrent(UiRuntime runtime, UiNode capturedOrigin) {
        return runtime != null && capturedOrigin == origin && runtime.root() == root && runtime.input().hasCommittedRoot(root)
                && origin.isInputEligible(root) && target.isInputEligible(root) && inside(target, origin)
                && targetBounds.equals(target.bounds());
    }

    private static boolean inside(UiNode node, UiNode ancestor) {
        for (var current = node; current != null; current = current.parent()) {
            if (current == ancestor) return true;
        }
        return false;
    }
}

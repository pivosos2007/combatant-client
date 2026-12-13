/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

/** A revision-fenced writer lease for one existing primitive property slot. */
final class UiAnimatedFloatTarget {
    private final UiRuntime runtime;
    private final UiNode node;
    private final UiProps props;
    private final int slot;
    private final long revision;
    private final float baseValue;

    UiAnimatedFloatTarget(UiRuntime runtime, UiNode node, UiProps props, int slot, long revision, float baseValue) {
        this.runtime = runtime;
        this.node = node;
        this.props = props;
        this.slot = slot;
        this.revision = revision;
        this.baseValue = baseValue;
    }

    boolean matches(UiRuntime runtime, UiNode node, UiProps props, int slot) {
        return this.runtime == runtime && this.node == node && this.props == props && this.slot == slot
                && revision == runtime.treeRevision();
    }

    boolean isCurrent(Object lease) {
        return revision == runtime.treeRevision() && node.props() == props
                && props.animationOwner(slot) == lease;
    }

    boolean reducedMotion() { return node.environment(UiEnvironment.REDUCED_MOTION); }

    boolean restoreBase(Object lease) { return publish(lease, baseValue); }

    boolean publish(Object lease, float value) {
        if (!isCurrent(lease)) return false;
        if (!Float.isFinite(value)) throw new IllegalArgumentException("Non-finite animated output");
        if (node.patchAnimatedFloat(props, slot, lease, value)) runtime.animatedPropChanged();
        return true;
    }

    void release(Object lease) { props.releaseAnimation(slot, lease); }
}

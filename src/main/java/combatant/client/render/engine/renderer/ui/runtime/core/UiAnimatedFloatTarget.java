/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

/**
 * Revision-fenced writer for an existing primitive property slot, confined to the UI owner thread.
 * Captures the runtime, node, property storage, slot and tree revision at admission. It borrows
 * those objects and does not acquire a new slot or extend the node's lifetime. Publication and
 * base restoration require the original writer token to remain installed in that storage.
 */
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

    /** Checks target identity and revision, independently of the currently installed writer token. */
    boolean matches(UiRuntime runtime, UiNode node, UiProps props, int slot) {
        return this.runtime == runtime && this.node == node && this.props == props && this.slot == slot
                && revision == runtime.treeRevision();
    }

    /**
     * @param lease admitted writer token, compared by identity
     * @return whether the captured revision, property storage and writer token still match;
     *         not a general node-liveness check
     */
    boolean isCurrent(Object lease) {
        return revision == runtime.treeRevision() && node.props() == props
                && props.animationOwner(slot) == lease;
    }

    /** Reads the node's current effective reduced-motion policy, not the admission-time policy. */
    boolean reducedMotion() { return node.environment(UiEnvironment.REDUCED_MOTION); }

    /** Restores the admission value only if the writer is still current. */
    boolean restoreBase(Object lease) { return publish(lease, baseValue); }

    /**
     * Publishes through the native animated-property mutation path, including its layout invalidation.
     * A stale writer returns false before validating or writing the value.
     *
     * @param lease admitted writer token
     * @param value finite binary32 property value in the property's canonical units
     * @return whether publication was admitted, not whether the value changed
     * @throws IllegalArgumentException if a current writer supplies a non-finite value
     */
    boolean publish(Object lease, float value) {
        if (!isCurrent(lease)) return false;
        if (!Float.isFinite(value)) throw new IllegalArgumentException("Non-finite animated output");
        node.patchAnimatedFloat(props, slot, lease, value);
        return true;
    }

    /** Releases the token from the captured property storage; does not restore the base value. */
    void release(Object lease) { props.releaseAnimation(slot, lease); }
}

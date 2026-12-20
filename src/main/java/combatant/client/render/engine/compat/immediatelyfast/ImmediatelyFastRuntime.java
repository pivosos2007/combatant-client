/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.compat.immediatelyfast;

import combatant.client.compat.OptionalMod;

public enum ImmediatelyFastRuntime {
    ;

    public static ImmediatelyFastRuntimeSnapshot snapshot() {
        if (!OptionalMod.IMMEDIATELY_FAST.isLoaded()) {
            return ImmediatelyFastRuntimeSnapshot.UNLOADED;
        }

        String version = OptionalMod.IMMEDIATELY_FAST.version();
        try {
            return ImmediatelyFastBridge.snapshot(version);
        } catch (LinkageError | RuntimeException t) {
            OptionalMod.IMMEDIATELY_FAST.reportFailureOnce("runtime probe", t);
            return ImmediatelyFastBridge.defaults(version, t.getClass().getSimpleName());
        }
    }

    public static boolean isModLoaded() {
        return OptionalMod.IMMEDIATELY_FAST.isLoaded();
    }

    public static boolean framebufferPassesModified() {
        return snapshot().framebufferPassesModified();
    }

    public static boolean guiBatchingModified() {
        return snapshot().guiBatchingModified();
    }

    public static boolean textRenderingModified() {
        return snapshot().textRenderingModified();
    }

    public static boolean transientBufferHandlingModified() {
        return snapshot().transientBufferHandlingModified();
    }
}

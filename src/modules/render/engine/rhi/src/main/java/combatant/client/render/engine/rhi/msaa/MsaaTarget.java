/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.msaa;

/**
 * Backend-owned multisampled render target seen by the frame pool.
 * The pool owns deferred lifetime and accounting; implementations provide only their actual
 * sample count and native buffer destruction. The returned sample count is the allocated count,
 * not the requested value; destruction is not a GPU completion wait.
 */
public interface MsaaTarget {
    /** Returns the actual allocated color sample count, greater than one for a live target. */
    int getSamples();

    /** Detaches and destroys native attachment buffers under the owning lifetime. */
    void destroyBuffers();
}

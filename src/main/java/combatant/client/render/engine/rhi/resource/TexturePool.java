/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.renderpearl.api.textures.GpuTexture;
import combatant.client.util.logging.DebugLog;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/** Tracks texture disposal through the owning backend's shared retirement queue. */
public final class TexturePool {
    private final Set<GpuTexture> retired = Collections.newSetFromMap(new IdentityHashMap<>());
    private final ResourceLeakTracker leakTracker;
    private final FrameResourceRetirementQueue retirement;
    private long retirements;
    private long closes;

    TexturePool(ResourceLeakTracker leakTracker, FrameResourceRetirementQueue retirement) {
        this.leakTracker = leakTracker;
        this.retirement = retirement;
    }

    public void register(GpuTexture texture) {
        if (texture != null) leakTracker.register(texture);
    }

    /** Ownership ends here; physical destruction waits for the shared frame fence. */
    public void retire(GpuTexture texture) {
        if (texture == null || !retired.add(texture)) return;
        retirement.retire(() -> {
            try {
                if (!texture.isClosed()) texture.close();
            } finally {
                leakTracker.release(texture);
                retired.remove(texture);
                closes++;
            }
        });
        retirements++;
    }

    public long retirements() {
        return retirements;
    }

    public long closes() {
        return closes;
    }

    public int backlog() {
        return retired.size();
    }
}

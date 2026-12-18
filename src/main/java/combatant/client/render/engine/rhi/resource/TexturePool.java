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

/**
 * Render-thread tracker of texture disposal through the owning backend's retirement queue.
 * This class does not allocate or lend textures. Registration is diagnostic; retirement transfers
 * a cleanup obligation and suppresses duplicate entries by identity until the cleanup is attempted.
 */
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

    /**
     * Records a texture identity for ownership diagnostics without changing its lifetime.
     * @param texture the texture to track; null is ignored
     */
    public void register(GpuTexture texture) {
        if (texture != null) leakTracker.register(texture);
    }

    /**
     * Transfers responsibility for closing the texture to the retirement queue. The caller must
     * cease submitting work with the texture. A duplicate pending identity or null is ignored.
     * The cleanup skips already closed textures and removes tracking even if native closure throws.
     * @param texture the texture to retire on the owning backend
     */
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

    /** Returns the cumulative number of accepted retirement entries. */
    public long retirements() {
        return retirements;
    }

    /** Returns the cumulative number of processed retirement entries, including skipped or failed closes. */
    public long closes() {
        return closes;
    }

    /** Returns the number of texture identities awaiting a cleanup attempt. */
    public int backlog() {
        return retired.size();
    }
}

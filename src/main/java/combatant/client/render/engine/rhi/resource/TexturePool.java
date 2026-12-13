/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.renderpearl.api.textures.GpuTexture;
import combatant.client.util.logging.DebugLog;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Queue;
import java.util.Set;

/**
 * Tracks GPU textures awaiting deferred disposal.
 * Retiring a texture queues it for release; {@link #drain(int)} and {@link #close()} perform the actual close.
 */
public final class TexturePool implements AutoCloseable {
    private final Queue<GpuTexture> retired = new ArrayDeque<>();
    private final Set<GpuTexture> pendingSet = Collections.newSetFromMap(new IdentityHashMap<>());
    private final ResourceLeakTracker leakTracker;
    private long retirements;
    private long closes;

    public TexturePool(ResourceLeakTracker leakTracker) {
        this.leakTracker = leakTracker;
    }

    public void register(GpuTexture texture) {
        if (texture != null) leakTracker.register(texture);
    }

    /** Queues a texture for disposal without closing it immediately. */
    public void retire(GpuTexture texture) {
        if (texture == null) return;
        if (!pendingSet.add(texture)) return;
        retired.add(texture);
        retirements++;
    }

    /** Closes at most {@code budget} queued textures and releases their tracking entries. */
    public void drain(int budget) {
        if (budget <= 0) return;
        while (budget-- > 0 && !retired.isEmpty()) {
            GpuTexture texture = retired.poll();
            pendingSet.remove(texture);
            leakTracker.release(texture);
            try {
                if (!texture.isClosed()) {
                    texture.close();
                }
                closes++;
            } catch (RuntimeException t) {
                DebugLog.warnOnChange(
                        "combatant.rhi.texturepool.close.failed",
                        t.getClass().getSimpleName() + "|" + t.getMessage(),
                        "[CombatantRHI] failed to close retired texture: {}: {}",
                        t.getClass().getSimpleName(),
                        t.getMessage()
                );
            }
        }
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

    @Override
    public void close() {
        drain(Integer.MAX_VALUE);
    }
}

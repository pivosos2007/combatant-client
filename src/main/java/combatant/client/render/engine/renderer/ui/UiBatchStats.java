/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.renderer.ui.context.UiFlushReason;
import combatant.client.config.MainConfig;
import combatant.client.util.logging.DebugMode;

/** Runtime diagnostics for the ordered UI batcher. */
public class UiBatchStats {
    private boolean enabled;
    private volatile boolean active;
    private volatile int lastOrder;
    private volatile int lastDraws;
    private volatile int lastVertices;
    private volatile int lastIndices;
    private volatile int poolTotal;
    private volatile int frameBatches;
    private volatile int frameDraws;
    private volatile int frameVertices;
    private volatile int frameIndices;
    private volatile String lastError = "";
    private volatile UiFlushReason lastFlushReason = UiFlushReason.UNKNOWN;

    public void update(boolean active, int order, int draws, int vertices, int indices, int poolTotal) {
        if (!enabled) return;
        this.active = active;
        this.lastOrder = order;
        this.lastDraws = draws;
        this.lastVertices = vertices;
        this.lastIndices = indices;
        this.poolTotal = poolTotal;
        this.lastError = "";
    }

    public void noteEmpty(boolean active, int poolTotal) {
        if (!enabled) return;
        this.active = active;
        this.poolTotal = poolTotal;
    }

    public void noteFailure(String reason) {
        if (!enabled) return;
        this.lastError = reason != null ? reason : "";
    }

    public void noteFlushReason(UiFlushReason reason) {
        if (!enabled) return;
        lastFlushReason = reason != null ? reason : UiFlushReason.UNKNOWN;
    }

    public void addFrame(int order, int draws, int vertices, int indices) {
        if (!enabled) return;
        frameBatches += order;
        frameDraws += draws;
        frameVertices += vertices;
        frameIndices += indices;
    }

    public void onFrameStart() {
        DebugMode mode = MainConfig.get().getDebugMode();
        enabled = mode == DebugMode.ALL || mode == DebugMode.RENDER_THREAD;
        frameBatches = 0;
        frameDraws = 0;
        frameVertices = 0;
        frameIndices = 0;
        lastFlushReason = UiFlushReason.UNKNOWN;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public int getLastOrder() {
        return lastOrder;
    }

    public int getLastDraws() {
        return lastDraws;
    }

    public int getLastVertices() {
        return lastVertices;
    }

    public int getLastIndices() {
        return lastIndices;
    }

    public int getPoolTotal() {
        return poolTotal;
    }

    public int getFrameBatches() {
        return frameBatches;
    }

    public int getFrameDraws() {
        return frameDraws;
    }

    public int getFrameVertices() {
        return frameVertices;
    }

    public int getFrameIndices() {
        return frameIndices;
    }

    public String getLastError() {
        return lastError;
    }

    public UiFlushReason getLastFlushReason() {
        return lastFlushReason;
    }

}

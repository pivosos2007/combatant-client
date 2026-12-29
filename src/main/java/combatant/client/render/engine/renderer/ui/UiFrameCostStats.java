/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.rhi.shader.MeshPipelineDescriptor;

import java.util.HashSet;
import java.util.Set;

/** Frame-scoped UI cost counters used for reproducible menu, Modules and replay comparisons. */
public final class UiFrameCostStats {
    public record Snapshot(long frameId, int recordedCommands, int transportCommands,
                           int tableUploads, int distinctTransportDescriptors,
                           int nonemptyFlushes, int emptyClipSkips) {}

    private long frameId;
    private int recordedCommands;
    private int transportCommands;
    private int tableUploads;
    private final Set<MeshPipelineDescriptor> transportDescriptors = new HashSet<>();
    private int nonemptyFlushes;
    private int emptyClipSkips;

    public void beginFrame(long nextFrameId) {
        if (frameId == nextFrameId) return;
        frameId = nextFrameId;
        recordedCommands = 0;
        transportCommands = 0;
        tableUploads = 0;
        transportDescriptors.clear();
        nonemptyFlushes = 0;
        emptyClipSkips = 0;
    }

    public void recordCommand() {
        recordedCommands++;
    }

    public void recordTransportCommand(int count) {
        if (count > 0) transportCommands += count;
    }

    public void recordTableUpload() {
        tableUploads++;
    }

    public void recordTransportDescriptor(MeshPipelineDescriptor descriptor) {
        if (descriptor != null) transportDescriptors.add(descriptor);
    }

    public void recordNonemptyFlush() {
        nonemptyFlushes++;
    }

    public void recordEmptyClipSkip() {
        emptyClipSkips++;
    }

    public Snapshot snapshot() {
        return new Snapshot(frameId, recordedCommands, transportCommands, tableUploads,
                transportDescriptors.size(), nonemptyFlushes, emptyClipSkips);
    }
}

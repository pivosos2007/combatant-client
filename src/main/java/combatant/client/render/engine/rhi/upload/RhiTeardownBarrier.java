/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.upload;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.device.GpuDevice;

import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Terminal, render-thread-only synchronization for one RHI backend generation.
 * This covers prior work ordered by the Blaze3D frame-fence contract, not arbitrary
 * external queues. A replacement device's fence cannot certify the old device.
 * After successful preparation callers may release resources, but must not submit more work.
 */
public final class RhiTeardownBarrier {
    private static final long WAIT_NANOS = TimeUnit.SECONDS.toNanos(5);
    private final Supplier<GpuDevice> currentDevice;
    private final Consumer<GpuDevice> waitForSubmissions;
    private GpuDevice owner;
    private boolean prepared;

    public RhiTeardownBarrier() {
        this(RenderSystem::tryGetDevice, RhiTeardownBarrier::awaitPriorWork);
    }

    RhiTeardownBarrier(Supplier<GpuDevice> currentDevice, Consumer<GpuDevice> waitForSubmissions) {
        this.currentDevice = Objects.requireNonNull(currentDevice);
        this.waitForSubmissions = Objects.requireNonNull(waitForSubmissions);
        owner = currentDevice.get();
    }

    /** Handles RHI initialization before Minecraft publishes a real GPU device. */
    public void observeIfUnbound() {
        if (owner == null && !prepared) owner = currentDevice.get();
    }

    public void beginFrame() {
        if (prepared) throw new IllegalStateException("RHI backend has entered terminal teardown");
        GpuDevice current = currentDevice.get();
        if (current == null) throw new IllegalStateException("No GPU device for RHI frame");
        requireOwner(current);
        owner = current;
    }

    /** A failed or timed-out wait never authorizes destruction. A later call can retry. */
    public void prepare() {
        GpuDevice current = currentDevice.get();
        requireOwner(current);
        if (prepared) return;
        if (owner == null) owner = current;
        if (owner != null) waitForSubmissions.accept(owner);
        prepared = true;
    }

    private void requireOwner(GpuDevice current) {
        if (owner != null && owner != current) {
            throw new IllegalStateException("RHI device changed or disappeared before teardown; "
                    + "the owning device must be quiesced before replacement");
        }
    }

    private static void awaitPriorWork(GpuDevice device) {
        RenderSystem.assertOnRenderThread();
        DynamicMeshWrites.flushPending();
        // Use the owning frontend's encoder, not a newly looked-up device or a raw GL/VK wait.
        var fence = device.createCommandEncoder().createFence();
        try {
            if (!fence.awaitCompletion(WAIT_NANOS)) {
                throw new IllegalStateException("Timed out waiting for the RHI teardown fence");
            }
        } finally {
            fence.close();
        }
    }
}

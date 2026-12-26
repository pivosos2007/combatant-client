/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.upload;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.CommandEncoder;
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

    /** Captures the current render device, if available, for terminal synchronization on the render thread. */
    public RhiTeardownBarrier() {
        this(RenderSystem::tryGetDevice, RhiTeardownBarrier::awaitPriorWork);
    }

    /**
     * Creates a barrier with an injectable device lookup and synchronization operation.
     * @param currentDevice the non-null supplier of the active device, which may return null
     * @param waitForSubmissions the non-null operation that must complete prior ordered GPU work
     * @throws NullPointerException if either callback is null
     */
    RhiTeardownBarrier(Supplier<GpuDevice> currentDevice, Consumer<GpuDevice> waitForSubmissions) {
        this.currentDevice = Objects.requireNonNull(currentDevice);
        this.waitForSubmissions = Objects.requireNonNull(waitForSubmissions);
        owner = currentDevice.get();
    }

    /** Binds an unprepared, unbound barrier to the current device if one has been published. */
    public void observeIfUnbound() {
        if (owner == null && !prepared) owner = currentDevice.get();
    }

    /**
     * Binds the first available device or verifies the identity of the already bound device.
     * @throws IllegalStateException if terminal preparation has completed, no device is available,
     *                               or the active device differs from the owner
     */
    public void beginFrame() {
        if (prepared) throw new IllegalStateException("RHI backend has entered terminal teardown");
        GpuDevice current = currentDevice.get();
        if (current == null) throw new IllegalStateException("No GPU device for RHI frame");
        requireOwner(current);
        owner = current;
    }

    /**
     * Enters terminal teardown after waiting for prior ordered GPU work on the owning device.
     * An unbound barrier with no current device is marked prepared without a wait. Once bound,
     * device identity is checked even on repeated calls. A failed wait leaves preparation incomplete
     * and may be retried while the same device remains current.
     * @throws IllegalStateException if the owner has changed or disappeared, a render pass is active,
     *                               submission fails, or the default fence wait times out
     */
    public void prepare() {
        GpuDevice current = currentDevice.get();
        requireOwner(current);
        if (prepared) return;
        if (owner == null) owner = current;
        if (owner != null) waitForSubmissions.accept(owner);
        prepared = true;
    }

    /** Rejects a different or absent device once ownership has been established by identity. */
    private void requireOwner(GpuDevice current) {
        if (owner != null && owner != current) {
            throw new IllegalStateException("RHI device changed or disappeared before teardown; "
                    + "the owning device must be quiesced before replacement");
        }
    }

    /**
     * Flushes pending mesh writes and submits the current encoder batch on the owning device
     * before waiting for its fence. This is a terminal submission, not a presentation.
     * The fence wait requests five seconds; the encoder submission can itself wait for older work.
     * @param device the device that owns the backend being torn down
     * @throws IllegalStateException if a render pass is active, submission fails, or the fence
     *                               reports incomplete work after the wait
     */
    private static void awaitPriorWork(GpuDevice device) {
        RenderSystem.assertOnRenderThread();
        DynamicMeshWrites.flushPending();
        // Use the owning frontend's encoder, not a newly looked-up device or a raw GL/VK wait.
        submitAndAwait(device.createCommandEncoder());
    }

    /**
     * Captures the current submission index before submitting it. RenderPearl GL and Vulkan
     * reject a blocking wait for an unsubmitted current index. The fence is released on every
     * exit, including submission failure and timeout; an unsuccessful wait never permits teardown.
     * @param encoder the owning device encoder, with no active render pass
     */
    static void submitAndAwait(CommandEncoder encoder) {
        try (var fence = encoder.createFence()) {
            encoder.submit();
            if (!fence.awaitCompletion(WAIT_NANOS)) {
                throw new IllegalStateException("Timed out waiting for the RHI teardown fence");
            }
        }
    }
}

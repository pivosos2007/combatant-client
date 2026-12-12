/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.upload;

import com.mojang.renderpearl.api.device.GpuDevice;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

final class RhiTeardownBarrierTest {
    @Test
    void successfulPreparationIsTerminalAndDoesNotWaitTwice() {
        GpuDevice device = device();
        AtomicInteger waits = new AtomicInteger();
        RhiTeardownBarrier barrier = new RhiTeardownBarrier(() -> device, owner -> {
            assertSame(device, owner);
            waits.incrementAndGet();
        });
        barrier.beginFrame();
        barrier.prepare();
        barrier.prepare();
        assertEquals(1, waits.get());
        assertThrows(IllegalStateException.class, barrier::beginFrame);
    }

    @Test
    void replacementOrMissingDeviceCannotAuthorizeOldResourceDestruction() {
        GpuDevice original = device();
        var current = new AtomicReference<>(original);
        AtomicInteger waits = new AtomicInteger();
        RhiTeardownBarrier barrier = new RhiTeardownBarrier(current::get, owner -> waits.incrementAndGet());
        current.set(device());
        assertThrows(IllegalStateException.class, barrier::prepare);
        assertThrows(IllegalStateException.class, barrier::beginFrame);
        current.set(null);
        assertThrows(IllegalStateException.class, barrier::prepare);
        assertEquals(0, waits.get());
        current.set(original);
        barrier.prepare();
        assertEquals(1, waits.get());
    }

    @Test
    void failedWaitDoesNotAuthorizeDestructionAndCanBeRetried() {
        GpuDevice device = device();
        AtomicInteger waits = new AtomicInteger();
        RhiTeardownBarrier barrier = new RhiTeardownBarrier(() -> device, owner -> {
            if (waits.incrementAndGet() == 1) throw new IllegalStateException("injected wait failure");
        });
        assertThrows(IllegalStateException.class, barrier::prepare);
        barrier.prepare();
        barrier.prepare();
        assertEquals(2, waits.get());
    }

    @Test
    void earlyInitializationBindsFirstObservedDevice() {
        AtomicReference<GpuDevice> current = new AtomicReference<>();
        GpuDevice device = device();
        AtomicInteger waits = new AtomicInteger();
        RhiTeardownBarrier barrier = new RhiTeardownBarrier(current::get, owner -> {
            assertSame(device, owner);
            waits.incrementAndGet();
        });
        current.set(device);
        barrier.observeIfUnbound();
        current.set(device());
        assertThrows(IllegalStateException.class, barrier::prepare);
        current.set(device);
        barrier.prepare();
        assertEquals(1, waits.get());
    }

    private static GpuDevice device() {
        return (GpuDevice) Proxy.newProxyInstance(GpuDevice.class.getClassLoader(),
                new Class<?>[]{GpuDevice.class}, (proxy, method, args) -> {
                    throw new AssertionError("Unexpected device call: " + method.getName());
                });
    }
}

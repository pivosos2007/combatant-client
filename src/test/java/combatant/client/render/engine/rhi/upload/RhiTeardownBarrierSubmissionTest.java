/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.upload;

import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.GpuFence;
import com.mojang.renderpearl.api.device.GpuDevice;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

final class RhiTeardownBarrierSubmissionTest {
    @Test
    void capturesCurrentIndexBeforeSubmissionAndWaitsAfterward() {
        var encoder = new TestEncoder();
        RhiTeardownBarrier.submitAndAwait(encoder.proxy());
        assertEquals(List.of("fence", "submit", "wait", "close"), encoder.calls);
    }

    @Test
    void timeoutLeavesBarrierUnpreparedAndRetrySubmitsAgain() {
        var encoder = new TestEncoder();
        encoder.completed = false;
        GpuDevice device = (GpuDevice) Proxy.newProxyInstance(GpuDevice.class.getClassLoader(),
                new Class<?>[]{GpuDevice.class}, (proxy, method, args) -> {
                    throw new AssertionError(method);
                });
        var barrier = new RhiTeardownBarrier(() -> device,
                ignored -> RhiTeardownBarrier.submitAndAwait(encoder.proxy()));
        assertThrows(IllegalStateException.class, barrier::prepare);
        assertEquals(List.of("fence", "submit", "wait", "close"), encoder.calls);
        barrier.beginFrame();
        encoder.completed = true;
        barrier.prepare();
        barrier.prepare();
        assertThrows(IllegalStateException.class, barrier::beginFrame);
        assertEquals(List.of("fence", "submit", "wait", "close", "fence", "submit", "wait", "close"), encoder.calls);
    }

    @Test
    void submitFailureClosesFenceWithoutWaitingAndPreservesCause() {
        var encoder = new TestEncoder();
        encoder.submitFailure = new IllegalStateException("injected submit failure");
        encoder.closeFailure = new IllegalStateException("injected close failure");
        var failure = assertThrows(IllegalStateException.class,
                () -> RhiTeardownBarrier.submitAndAwait(encoder.proxy()));
        assertSame(encoder.submitFailure, failure);
        assertArrayEquals(new Throwable[]{encoder.closeFailure}, failure.getSuppressed());
        assertEquals(List.of("fence", "submit", "close"), encoder.calls);
    }

    /** Models the current-index fence contract of both RenderPearl backends. */
    private static final class TestEncoder {
        final List<String> calls = new ArrayList<>();
        long currentIndex;
        boolean completed = true;
        RuntimeException submitFailure;
        RuntimeException closeFailure;

        CommandEncoder proxy() {
            return (CommandEncoder) Proxy.newProxyInstance(CommandEncoder.class.getClassLoader(),
                    new Class<?>[]{CommandEncoder.class}, (proxy, method, args) -> switch (method.getName()) {
                        case "createFence" -> {
                            calls.add("fence");
                            long captured = currentIndex;
                            yield new GpuFence() {
                                @Override public boolean awaitCompletion(long timeout) {
                                    calls.add("wait");
                                    assertEquals(TimeUnit.SECONDS.toNanos(5), timeout);
                                    assertEquals(currentIndex - 1, captured);
                                    return completed;
                                }
                                @Override public void close() {
                                    calls.add("close");
                                    if (closeFailure != null) throw closeFailure;
                                }
                            };
                        }
                        case "submit" -> {
                            calls.add("submit");
                            if (submitFailure != null) throw submitFailure;
                            currentIndex++;
                            yield null;
                        }
                        default -> throw new AssertionError(method);
                    });
        }
    }
}

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

final class ClientRuntimeTest {

    @BeforeEach
    void setUp() {
        ClientRuntime.resetForTest();
    }

    @AfterEach
    void tearDown() {
        ClientRuntime.resetForTest();
    }

    @Test
    void failedDeviceWaitGatesCallbacksButDoesNotReleaseServices() {
        AtomicInteger stops = new AtomicInteger();
        ClientRuntime.setServiceHooksForTest(() -> {}, stops::incrementAndGet);
        ClientRuntime.markActive("test");
        assertThrows(IllegalStateException.class, () -> ClientRuntime.beginShutdown("crash", () -> {
            assertFalse(RuntimeGate.canRunClientLogic());
            throw new IllegalStateException("device lost");
        }));
        assertEquals(ClientRuntimeState.SHUTDOWN_PENDING, ClientRuntime.state());
        assertEquals(0, stops.get());
        ClientRuntime.beginShutdown("retry", () -> {});
        assertEquals(1, stops.get());
    }

    @Test
    void softPanicEnterAndExitPreserveOrderingAndStateVisibility() {
        List<String> events = new ArrayList<>();
        AtomicReference<ClientRuntimeState> stateDuringStart = new AtomicReference<>();
        AtomicReference<ClientRuntimeState> stateDuringResume = new AtomicReference<>();

        ClientRuntime.setServiceHooksForTest(
                () -> {
                    stateDuringStart.set(ClientRuntime.state());
                    events.add("services.start");
                },
                () -> events.add("services.stop")
        );
        ClientRuntime.registerParticipant(new RuntimeShutdownParticipant() {
            @Override public String id() { return "p1"; }
            @Override public void shutdown(RuntimeShutdownContext context) { events.add("shutdown.p1"); }
        });
        ClientRuntime.registerResumeParticipant(new RuntimeResumeParticipant() {
            @Override public String id() { return "r1"; }
            @Override public void resume(String reason) {
                stateDuringResume.set(ClientRuntime.state());
                events.add("resume.r1");
            }
        });

        ClientRuntime.markActive("init");
        assertEquals(ClientRuntimeState.ACTIVE, ClientRuntime.state());

        assertTrue(ClientRuntime.enterSoftPanic("panic"));
        assertEquals(ClientRuntimeState.SOFT_PANIC, ClientRuntime.state());
        assertFalse(ClientRuntime.enterSoftPanic("duplicate"));

        assertTrue(ClientRuntime.exitSoftPanic("resume"));
        assertEquals(ClientRuntimeState.ACTIVE, ClientRuntime.state());
        assertEquals(ClientRuntimeState.SOFT_PANIC, stateDuringStart.get(),
                "Services must start before state flips to ACTIVE");
        assertEquals(ClientRuntimeState.ACTIVE, stateDuringResume.get(),
                "Resume participants must observe ACTIVE state");
        assertEquals(List.of("services.stop", "shutdown.p1", "services.start", "resume.r1"), events);
    }

    @Test
    void failedServiceStartKeepsSoftPanicWithoutRunningResumeParticipants() {
        AtomicInteger resumeCalls = new AtomicInteger();
        ClientRuntime.setServiceHooksForTest(
                () -> { throw new IllegalStateException("service start failed"); },
                () -> { }
        );
        ClientRuntime.registerResumeParticipant(new RuntimeResumeParticipant() {
            @Override public String id() { return "r1"; }
            @Override public void resume(String reason) { resumeCalls.incrementAndGet(); }
        });

        ClientRuntime.markActive("init");
        assertTrue(ClientRuntime.enterSoftPanic("panic"));

        assertThrows(IllegalStateException.class, () -> ClientRuntime.exitSoftPanic("retry"));
        assertEquals(ClientRuntimeState.SOFT_PANIC, ClientRuntime.state());
        assertEquals(0, resumeCalls.get());
    }

    @Test
    void terminalStatesCannotRevertAndMarkDeadStopsServices() {
        AtomicInteger stopCalls = new AtomicInteger();
        ClientRuntime.setServiceHooksForTest(() -> { }, stopCalls::incrementAndGet);

        // JAR_REPLACEMENT_PANIC is terminal.
        ClientRuntime.markActive("init");
        assertTrue(ClientRuntime.prepareJarReplacement("replace"));
        assertEquals(ClientRuntimeState.JAR_REPLACEMENT_PANIC, ClientRuntime.state());
        ClientRuntime.markActive("attempt");
        assertEquals(ClientRuntimeState.JAR_REPLACEMENT_PANIC, ClientRuntime.state());
        assertFalse(ClientRuntime.enterSoftPanic("attempt"));
        assertFalse(ClientRuntime.exitSoftPanic("attempt"));
        assertFalse(ClientRuntime.toggleSoftPanic("attempt"));
        assertFalse(ClientRuntime.prepareJarReplacement("duplicate"));

        // SHUTDOWN_PENDING is terminal (cannot return to ACTIVE or SOFT_PANIC or JAR_REPLACEMENT_PANIC).
        ClientRuntime.resetForTest();
        ClientRuntime.setServiceHooksForTest(() -> { }, stopCalls::incrementAndGet);
        ClientRuntime.markActive("init");
        ClientRuntime.beginShutdown("closing");
        assertEquals(ClientRuntimeState.SHUTDOWN_PENDING, ClientRuntime.state());
        ClientRuntime.markActive("attempt");
        assertEquals(ClientRuntimeState.SHUTDOWN_PENDING, ClientRuntime.state());
        assertFalse(ClientRuntime.prepareJarReplacement("attempt"));

        // markDead transitions to DEAD and stops services.
        int stopsBeforeDead = stopCalls.get();
        ClientRuntime.markDead("stopped");
        assertEquals(ClientRuntimeState.DEAD, ClientRuntime.state());
        assertTrue(ClientRuntime.diagnostics().lines().contains("Restart required: true"));
        assertEquals(stopsBeforeDead + 1, stopCalls.get());
        ClientRuntime.markActive("attempt");
        assertEquals(ClientRuntimeState.DEAD, ClientRuntime.state());
        assertFalse(ClientRuntime.exitSoftPanic("attempt"));
    }

    @Test
    void concurrentPanicResumeAndShutdownTransitionsSerializeCleanly() throws Exception {
        AtomicInteger activeInTransition = new AtomicInteger();
        AtomicInteger maxConcurrent = new AtomicInteger();
        List<String> errors = Collections.synchronizedList(new ArrayList<>());

        Runnable trackEnterExit = () -> {
            int inFlight = activeInTransition.incrementAndGet();
            maxConcurrent.accumulateAndGet(inFlight, Math::max);
            try {
                Thread.yield();
            } finally {
                activeInTransition.decrementAndGet();
            }
        };

        ClientRuntime.setServiceHooksForTest(trackEnterExit, trackEnterExit);
        ClientRuntime.markActive("init");

        CountDownLatch ready = new CountDownLatch(3);
        CountDownLatch go = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(3)) {
            Future<?> toggler = executor.submit(() -> {
                ready.countDown();
                try {
                    go.await(5, TimeUnit.SECONDS);
                    for (int i = 0; i < 40; i++) {
                        ClientRuntime.toggleSoftPanic("toggle-" + i);
                    }
                } catch (Throwable t) {
                    errors.add(t.toString());
                }
            });
            Future<?> resumer = executor.submit(() -> {
                ready.countDown();
                try {
                    go.await(5, TimeUnit.SECONDS);
                    for (int i = 0; i < 40; i++) {
                        ClientRuntime.resumeSoftPanic("resume-" + i);
                    }
                } catch (Throwable t) {
                    errors.add(t.toString());
                }
            });
            Future<?> stopper = executor.submit(() -> {
                ready.countDown();
                try {
                    go.await(5, TimeUnit.SECONDS);
                    Thread.sleep(5);
                    ClientRuntime.beginShutdown("concurrent-stop");
                } catch (Throwable t) {
                    errors.add(t.toString());
                }
            });

            assertTrue(ready.await(5, TimeUnit.SECONDS));
            go.countDown();
            toggler.get(5, TimeUnit.SECONDS);
            resumer.get(5, TimeUnit.SECONDS);
            stopper.get(5, TimeUnit.SECONDS);
        }

        assertTrue(errors.isEmpty(), "Unexpected errors: " + errors);
        assertEquals(1, maxConcurrent.get(), "Service start/stop hooks must never overlap concurrently");
        assertEquals(ClientRuntimeState.SHUTDOWN_PENDING, ClientRuntime.state());
    }

    @Test
    void participantRegistrationIgnoresNullBlankAndDuplicateIds() {
        AtomicInteger shutdownRuns = new AtomicInteger();
        AtomicInteger resumeRuns = new AtomicInteger();
        ClientRuntime.setServiceHooksForTest(() -> { }, () -> { });

        ClientRuntime.registerParticipant(null);
        ClientRuntime.registerParticipant(new RuntimeShutdownParticipant() {
            @Override public String id() { return null; }
            @Override public void shutdown(RuntimeShutdownContext context) { shutdownRuns.incrementAndGet(); }
        });
        ClientRuntime.registerParticipant(new RuntimeShutdownParticipant() {
            @Override public String id() { return "   "; }
            @Override public void shutdown(RuntimeShutdownContext context) { shutdownRuns.incrementAndGet(); }
        });
        ClientRuntime.registerParticipant(new RuntimeShutdownParticipant() {
            @Override public String id() { return "dup"; }
            @Override public void shutdown(RuntimeShutdownContext context) { shutdownRuns.incrementAndGet(); }
        });
        ClientRuntime.registerParticipant(new RuntimeShutdownParticipant() {
            @Override public String id() { return "dup"; }
            @Override public void shutdown(RuntimeShutdownContext context) { shutdownRuns.incrementAndGet(); }
        });

        ClientRuntime.registerResumeParticipant(null);
        ClientRuntime.registerResumeParticipant(new RuntimeResumeParticipant() {
            @Override public String id() { return null; }
            @Override public void resume(String reason) { resumeRuns.incrementAndGet(); }
        });
        ClientRuntime.registerResumeParticipant(new RuntimeResumeParticipant() {
            @Override public String id() { return " "; }
            @Override public void resume(String reason) { resumeRuns.incrementAndGet(); }
        });
        ClientRuntime.registerResumeParticipant(new RuntimeResumeParticipant() {
            @Override public String id() { return "dup-resume"; }
            @Override public void resume(String reason) { resumeRuns.incrementAndGet(); }
        });
        ClientRuntime.registerResumeParticipant(new RuntimeResumeParticipant() {
            @Override public String id() { return "dup-resume"; }
            @Override public void resume(String reason) { resumeRuns.incrementAndGet(); }
        });

        ClientRuntime.markActive("init");
        assertTrue(ClientRuntime.enterSoftPanic("panic"));
        assertTrue(ClientRuntime.exitSoftPanic("resume"));

        assertEquals(1, shutdownRuns.get());
        assertEquals(1, resumeRuns.get());
    }
}

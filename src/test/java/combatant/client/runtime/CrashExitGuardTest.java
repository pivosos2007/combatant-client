/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.io.File;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

final class CrashExitGuardTest {
    @Test
    @EnabledOnOs(OS.WINDOWS)
    void externalGuardRejectsWrongParentAndReusedPid() {
        ProcessHandle process = ProcessHandle.current();
        var started = process.info().startInstant().orElseThrow();
        assertTrue(CrashExitGuard.matchesParent(process, process.pid(), started));
        assertFalse(CrashExitGuard.matchesParent(process, process.pid() + 1, started));
        assertFalse(CrashExitGuard.matchesParent(process, process.pid(), started.minusSeconds(1)));
    }

    @Test
    void failingCleanupRunsOnlyOnceAndPreservesVanillaStatusAndHooks() throws Exception {
        runProbe("crash", 41, "hook");
    }

    @Test
    void stuckShutdownHookCannotHoldJvm() throws Exception {
        runProbe("hook", 42, "blocked");
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void externalGuardCanEndItsStuckParentWithoutJvmCooperation() throws Exception {
        runProbe("windows", 1, "waiting");
    }

    private static void runProbe(String mode, int status, String message) throws Exception {
        String classpath = Path.of(Probe.class.getProtectionDomain().getCodeSource().getLocation().toURI())
                + File.pathSeparator + Path.of(CrashExitGuard.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        var process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", classpath, Probe.class.getName(), mode).redirectErrorStream(true).start();
        try {
            assertTrue(process.waitFor(10, TimeUnit.SECONDS), "Stuck probe: " + mode);
            String output = new String(process.getInputStream().readAllBytes());
            assertEquals(status, process.exitValue(), output);
            assertTrue(output.contains(message), output);
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }

    public static final class Probe {
        public static void main(String[] args) throws Exception {
            switch (args[0]) {
                case "crash" -> {
                    AtomicInteger calls = new AtomicInteger();
                    CrashExitGuard.registerCleanup(() -> {
                        calls.incrementAndGet();
                        throw new LinkageError();
                    });
                    Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("hook")));
                    int code = CrashExitGuard.beforeExit(41);
                    int duplicate = CrashExitGuard.beforeExit(47);
                    System.exit(calls.get() == 1 && duplicate == 47 ? code : 99);
                }
                case "hook" -> {
                    Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                        System.out.println("blocked");
                        CrashExitGuard.startTimer(42, Duration.ofMillis(300));
                        try {
                            new CountDownLatch(1).await();
                        } catch (InterruptedException ignored) {}
                    }));
                    System.exit(99);
                }
                case "windows" -> {
                    Process guard = CrashExitGuard.startWindowsGuard(Duration.ofMillis(500));
                    System.out.println("waiting");
                    guard.waitFor();
                    System.exit(99);
                }
                default -> throw new IllegalArgumentException(args[0]);
            }
        }
    }
}

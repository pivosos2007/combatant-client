/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime;

import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

/** Armed only at Minecraft's final crash exit, after report and emergency save. */
public final class CrashExitGuard {
    private static final Duration GRACE = Duration.ofSeconds(25);
    private static final AtomicBoolean ARMED = new AtomicBoolean();
    private static volatile Runnable cleanup;

    private CrashExitGuard() {}

    public static void registerCleanup(Runnable action) {
        cleanup = action;
    }

    public static int beforeExit(int status) {
        if (!ARMED.compareAndSet(false, true)) return status;
        try {
            startTimer(status, GRACE);
        } catch (Throwable failure) {
            reportFailure("JVM timer", failure);
        }
        try {
            if (File.separatorChar == '\\') startWindowsGuard(GRACE.plusSeconds(5));
        } catch (Throwable failure) {
            reportFailure("Windows guard", failure);
        }
        try {
            Runnable action = cleanup;
            if (action != null) action.run();
        } catch (Throwable failure) {
            reportFailure("cleanup", failure);
        }
        return status;
    }

    private static void reportFailure(String stage, Throwable failure) {
        try {
            System.err.println("[Combatant] Crash exit " + stage + " failed: " + failure.getClass().getName());
        } catch (Throwable ignored) {
            // The crash reporter may have already closed the console.
        }
    }

    static void startTimer(int status, Duration grace) {
        Thread.ofPlatform().daemon().name("Combatant crash exit").start(() -> {
            long deadline = System.nanoTime() + grace.toNanos();
            long remaining;
            while ((remaining = deadline - System.nanoTime()) > 0) {
                try {
                    TimeUnit.NANOSECONDS.sleep(remaining);
                } catch (InterruptedException ignored) {
                    // Interrupting daemon threads during shutdown must not shorten the grace period.
                }
            }
            Runtime.getRuntime().halt(status);
        });
    }

    // Windows can stop all other threads before a DLL deadlocks in process detach.
    static Process startWindowsGuard(Duration grace) throws IOException, URISyntaxException {
        ProcessHandle self = ProcessHandle.current();
        var source = CrashExitGuard.class.getProtectionDomain().getCodeSource();
        var builder = new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java.exe").toString(),
                "-Xms8m", "-Xmx32m", "-XX:+UseSerialGC", "-cp", Path.of(source.getLocation().toURI()).toString(),
                CrashExitGuard.class.getName(), Long.toString(self.pid()),
                self.info().startInstant().orElseThrow().toString(), Long.toString(grace.toMillis()));
        builder.environment().remove("JAVA_TOOL_OPTIONS");
        builder.environment().remove("_JAVA_OPTIONS");
        builder.environment().remove("JDK_JAVA_OPTIONS");
        return builder.redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
    }

    /** Standalone JVM, with no Minecraft or mod dependencies. */
    public static void main(String[] args) throws Exception {
        if (args.length != 3 || File.separatorChar != '\\') return;
        ProcessHandle parent = ProcessHandle.current().parent().orElse(null);
        long pid = Long.parseLong(args[0]);
        Instant started = Instant.parse(args[1]);
        if (parent == null || !matchesParent(parent, pid, started)) return;
        long timeout = Long.parseLong(args[2]);
        if (timeout <= 0) return;
        try {
            parent.onExit().get(timeout, TimeUnit.MILLISECONDS);
        } catch (TimeoutException expired) {
            if (parent.isAlive() && matchesParent(parent, pid, started)) parent.destroyForcibly();
        }
    }

    static boolean matchesParent(ProcessHandle parent, long pid, Instant started) {
        return parent.pid() == pid && started.equals(parent.info().startInstant().orElse(null));
    }
}

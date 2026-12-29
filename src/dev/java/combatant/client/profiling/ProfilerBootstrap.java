/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.profiling;

import combatant.profiling.agent.TraceBridge;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;

public final class ProfilerBootstrap implements PreLaunchEntrypoint {
    private static final String AGENT = "/META-INF/jars/combatant-profiler-agent.jar";
    private static boolean unavailable;

    public static boolean unavailable() {
        return unavailable;
    }

    @Override public void onPreLaunch() {
        try {
            if (!installed()) attach();
            TraceBridge.controller();
        } catch (Exception | LinkageError failure) {
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            unavailable = true;
            System.err.println("Combatant profiler unavailable: " + failure);
        }
    }

    private static boolean installed() {
        try {
            Class.forName("combatant.profiling.agent.TraceBridge", false, null);
            return true;
        } catch (ClassNotFoundException missing) {
            return false;
        }
    }

    private static void attach() throws IOException, InterruptedException {
        // Windows keeps loaded JARs locked through JVM shutdown, including deleteOnExit.
        Path cache = Files.createDirectories(Path.of(".fabric", "combatant", "profiler"));
        Path agent = cache.resolve("combatant-profiler-agent.jar").toAbsolutePath();
        try (var input = ProfilerBootstrap.class.getResourceAsStream(AGENT)) {
            if (input == null) throw new IOException("Missing embedded " + AGENT);
            byte[] embedded = input.readAllBytes();
            if (!Files.isRegularFile(agent) || Files.size(agent) != embedded.length
                    || !Arrays.equals(embedded, Files.readAllBytes(agent))) {
                Path pending = Files.createTempFile(cache, "agent-", ".tmp");
                try {
                    Files.write(pending, embedded);
                    Files.move(pending, agent, StandardCopyOption.REPLACE_EXISTING);
                } finally {
                    Files.deleteIfExists(pending);
                }
            }
        }
        String executable = java.io.File.separatorChar == '\\' ? "javaw.exe" : "java";
        Path java = Path.of(System.getProperty("java.home"), "bin", executable);
        Process helper = new ProcessBuilder(java.toString(), "--add-modules=jdk.attach", "-jar", agent.toString())
                .inheritIO().start();
        try {
            if (!helper.waitFor(15, TimeUnit.SECONDS)) throw new IOException("Profiler attach timed out");
            if (helper.exitValue() != 0) throw new IOException("Profiler attach exited with " + helper.exitValue());
        } finally {
            if (helper.isAlive()) helper.destroyForcibly();
        }
    }
}

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.profiling.agent;

import java.lang.instrument.Instrumentation;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.ServiceLoader;
import java.util.jar.JarFile;

public final class ProfilerAgent {
    private static JarFile bootstrap;
    private static URLClassLoader isolated;
    private ProfilerAgent() {}

    public static void premain(String arguments, Instrumentation instrumentation) {
        try {
            agentmain(arguments, instrumentation);
        } catch (Exception | LinkageError failure) {
            System.err.println("Combatant profiler agent unavailable: " + failure);
        }
    }

    public static void agentmain(String arguments, Instrumentation instrumentation) throws Exception {
        Path self = Path.of(ProfilerAgent.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Path libraries = Files.createDirectories(self.resolveSibling("agent-libs"));
        var urls = new ArrayList<URL>();
        urls.add(self.toUri().toURL());
        try (JarFile jar = new JarFile(self.toFile())) {
            var entries = jar.entries();
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                if (!entry.getName().startsWith("agent-libs/") || !entry.getName().endsWith(".jar")) continue;
                Path target = libraries.resolve(Path.of(entry.getName()).getFileName());
                try (var in = jar.getInputStream(entry)) {
                    byte[] content = in.readAllBytes();
                    if (!Files.isRegularFile(target) || Files.size(target) != content.length
                            || !Arrays.equals(content, Files.readAllBytes(target))) {
                        Files.deleteIfExists(target);
                        Files.write(target, content, java.nio.file.StandardOpenOption.CREATE_NEW);
                    }
                }
                if (target.getFileName().toString().equals("trace-bootstrap.jar")) {
                    bootstrap = new JarFile(target.toFile());
                    instrumentation.appendToBootstrapClassLoaderSearch(bootstrap);
                } else urls.add(target.toUri().toURL());
            }
        }
        if (bootstrap == null) throw new IllegalStateException("Missing bootstrap bridge");
        isolated = new URLClassLoader(urls.toArray(URL[]::new), ClassLoader.getPlatformClassLoader());
        start(instrumentation);
    }

    private static void start(Instrumentation instrumentation) {
        ServiceLoader.load(TraceBridge.Installer.class, isolated).findFirst()
                .orElseThrow(() -> new IllegalStateException("Profiler agent installer missing from JAR"))
                .install(instrumentation);
    }
}

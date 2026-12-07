/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.config.ConfigPaths;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

/** Publishes a detached source generation; V8 resolves imports on its owning lane. */
public final class UiScriptModuleLoader {
    static final UiScriptModuleId API = UiScriptModuleId.of("combatant:api/ui.js");
    static final UiScriptModuleId TRACKER = UiScriptModuleId.of("combatant:api/dependency_tracking.js");
    private static final Path DEVELOPMENT_ROOT = Path.of("src", "main", "resources");
    private static final AtomicLong NEXT_GENERATION = new AtomicLong();
    private java.lang.ref.WeakReference<ResourceManager> cachedManager = new java.lang.ref.WeakReference<>(null);
    private SourceSet cachedSources;

    synchronized SourceSet sources(ResourceManager manager) throws IOException {
        if (manager == null) throw new IOException("ResourceManager is null.");
        return cachedSources != null && manager == cachedManager.get() ? cachedSources : refresh(manager);
    }

    synchronized SourceSet refresh(ResourceManager manager) throws IOException {
        if (manager == null) throw new IOException("ResourceManager is null.");
        Map<Identifier, Resource> resources = manager.listResources("ui", id -> isSource(id.getPath()));
        Map<UiScriptModuleId, Resource> packaged = new HashMap<>();
        Set<String> namespaces = new HashSet<>();
        namespaces.add("combatant");
        for (var entry : resources.entrySet()) {
            Identifier id = entry.getKey();
            if (!id.getPath().startsWith("ui/")) continue;
            UiScriptModuleId module = new UiScriptModuleId(id.getNamespace(), id.getPath().substring(3));
            packaged.put(module, entry.getValue());
            namespaces.add(module.namespace());
        }
        Set<UiScriptModuleId> ids = new HashSet<>(packaged.keySet());
        ids.add(API);
        ids.add(TRACKER);
        Set<Path> roots = overrideRoots();
        for (Path root : roots) discoverOverrides(root, namespaces, ids);

        Map<UiScriptModuleId, String> sources = new HashMap<>();
        Map<UiScriptModuleId, String> failures = new HashMap<>();
        for (UiScriptModuleId id : ids) {
            try {
                String source = loadOverride(roots, id);
                Resource resource = packaged.get(id);
                if (source == null && resource != null) {
                    try (var stream = resource.open()) {
                        source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
                    }
                }
                if (source == null) continue;
                // Share unchanged source strings between generations still held by workers.
                String previous = cachedSources == null ? null : cachedSources.code(id);
                sources.put(id, source.equals(previous) ? previous : source);
            } catch (IOException failure) {
                failures.put(id, failure.toString());
            }
        }
        SourceSet next = new SourceSet(sources, failures);
        if (cachedSources != null) next.reuseBytecode(cachedSources);
        if (cachedSources != null && cachedSources.sameContent(next)) next = cachedSources;
        cachedManager = new java.lang.ref.WeakReference<>(manager);
        cachedSources = next;
        return next;
    }

    public UiScriptModule load(ResourceManager manager, UiScriptModuleId id) throws IOException {
        return load(sources(manager), id);
    }

    static UiScriptModule load(SourceSet sources, UiScriptModuleId requested) throws IOException {
        UiScriptModuleId id = sources.resolve(requested != null ? requested : UiScriptModuleId.of("combatant:main"));
        if (id == null) throw new IOException("UI script not found: " + requested);
        if (sources.failure(id) != null) throw new IOException(id + ": " + sources.failure(id));
        if (UiScriptSourceKind.fromPath(id.path()) == UiScriptSourceKind.TYPESCRIPT) {
            throw new IOException("TypeScript requires compilation to JavaScript: " + id);
        }
        return new UiScriptModule(id, sources,
                new UiProps(Map.of("resource", id.namespace() + ":" + id.resourceManagerPath())));
    }

    private static boolean isSource(String path) {
        return path.endsWith(".js") || path.endsWith(".mjs") || (path.endsWith(".ts") && !path.endsWith(".d.ts"));
    }

    private static String loadOverride(Set<Path> roots, UiScriptModuleId id) throws IOException {
        for (Path root : roots) {
            for (Path candidate : overrideCandidates(root, id)) {
                if (!Files.isRegularFile(candidate)) continue;
                if (!candidate.toRealPath().startsWith(root.toRealPath())) {
                    throw new IOException("UI script override escapes its root: " + candidate);
                }
                return Files.readString(candidate, StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    private static Set<Path> overrideRoots() {
        LinkedHashSet<Path> roots = new LinkedHashSet<>();
        String legacyNamespace = ConfigPaths.legacyNamespaceName();
        addConfiguredRoots(roots, System.getProperty(legacyNamespace + ".ui.path"));
        addConfiguredRoots(roots, System.getenv((legacyNamespace + "_UI_PATH").toUpperCase(Locale.ROOT)));
        try {
            Path gameDir = FabricLoader.getInstance().getGameDir();
            roots.add(gameDir.resolve(ConfigPaths.root()).resolve("ui"));
            roots.add(gameDir.resolve(legacyNamespace + "-ui"));
            roots.add(gameDir.resolve(legacyNamespace).resolve("ui"));
        } catch (Throwable ignored) {
        }
        roots.add(DEVELOPMENT_ROOT);
        return roots;
    }

    private static void addConfiguredRoots(Set<Path> roots, String raw) {
        if (raw == null || raw.isBlank()) return;
        for (String part : raw.split("[;|]")) {
            if (!part.isBlank()) roots.add(Path.of(part.trim()));
        }
    }

    private static Set<Path> overrideCandidates(Path root, UiScriptModuleId id) {
        LinkedHashSet<Path> candidates = new LinkedHashSet<>();
        candidates.add(root.resolve(id.resourcePath()));
        candidates.add(root.resolve(id.namespace()).resolve(id.path()));
        candidates.add(root.resolve(id.resourceManagerPath()));
        candidates.add(root.resolve(id.path()));
        return candidates;
    }

    private static void discoverOverrides(Path root, Set<String> namespaces, Set<UiScriptModuleId> ids) throws IOException {
        if (!Files.isDirectory(root)) return;
        // New namespaced modules can be supplied under assets/<namespace>/ui/.
        Path assets = root.resolve("assets");
        if (Files.isDirectory(assets)) {
            try (Stream<Path> children = Files.list(assets)) {
                for (Path child : children.toList()) {
                    String namespace = child.getFileName().toString();
                    if (!Identifier.isValidNamespace(namespace)) continue;
                    discoverTree(child.resolve("ui"), namespace, ids);
                }
            }
        }
        if (root.toAbsolutePath().normalize().equals(DEVELOPMENT_ROOT.toAbsolutePath().normalize())) return;
        for (String namespace : namespaces) discoverTree(root.resolve(namespace), namespace, ids);
        discoverTree(root.resolve("ui"), "combatant", ids);
        try (Stream<Path> children = Files.list(root)) {
            for (Path child : children.toList()) {
                String name = child.getFileName().toString();
                if (name.equals("assets") || name.equals("ui") || namespaces.contains(name)) continue;
                if (Files.isDirectory(child) && !Files.isSymbolicLink(child)) {
                    discoverTree(child, "combatant", ids, name + "/");
                } else if (Files.isRegularFile(child) && isSource(name)) {
                    addDiscovered("combatant", name, ids);
                }
            }
        }
    }

    private static void discoverTree(Path root, String namespace, Set<UiScriptModuleId> ids) throws IOException {
        discoverTree(root, namespace, ids, "");
    }

    private static void discoverTree(Path root, String namespace, Set<UiScriptModuleId> ids, String prefix) throws IOException {
        if (!Files.isDirectory(root) || Files.isSymbolicLink(root)) return;
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : (Iterable<Path>) files::iterator) {
                if (Files.isRegularFile(file) && isSource(file.toString())) {
                    addDiscovered(namespace, prefix + root.relativize(file).toString().replace('\\', '/'), ids);
                }
            }
        }
    }

    private static void addDiscovered(String namespace, String path, Set<UiScriptModuleId> ids) {
        if (Identifier.isValidPath(path) && !path.isBlank()) ids.add(new UiScriptModuleId(namespace, path));
    }

    static final class SourceSet {
        private final long generation = NEXT_GENERATION.incrementAndGet();
        private final Map<UiScriptModuleId, String> sources;
        private final Map<UiScriptModuleId, String> failures;
        private final java.util.concurrent.ConcurrentMap<UiScriptModuleId, byte[]> bytecode = new java.util.concurrent.ConcurrentHashMap<>();

        SourceSet(Map<UiScriptModuleId, String> sources) {
            this(sources, Map.of());
        }

        SourceSet(Map<UiScriptModuleId, String> sources, Map<UiScriptModuleId, String> failures) {
            Map<UiScriptModuleId, String> copy = new HashMap<>(sources);
            if (!failures.containsKey(API)) copy.putIfAbsent(API, UiScriptHostApiSource.moduleSource());
            if (!failures.containsKey(TRACKER)) copy.putIfAbsent(TRACKER, UiScriptHostApiSource.dependencyTrackingSource());
            this.sources = Map.copyOf(copy);
            this.failures = Map.copyOf(failures);
        }

        long generation() { return generation; }
        byte[] bytecode(UiScriptModuleId id) { return bytecode.get(id); }
        void cacheBytecode(UiScriptModuleId id, byte[] bytes) {
            if (bytes != null && bytes.length > 0) bytecode.putIfAbsent(id, bytes);
        }
        private void reuseBytecode(SourceSet previous) {
            for (var entry : previous.bytecode.entrySet()) {
                if (Objects.equals(code(entry.getKey()), previous.code(entry.getKey()))) {
                    bytecode.put(entry.getKey(), entry.getValue());
                }
            }
        }
        String code(UiScriptModuleId id) { return sources.get(id); }
        String failure(UiScriptModuleId id) { return failures.get(id); }
        boolean sameContent(SourceSet other) { return sources.equals(other.sources) && failures.equals(other.failures); }
        private boolean contains(UiScriptModuleId id) { return sources.containsKey(id) || failures.containsKey(id); }

        UiScriptModuleId resolve(UiScriptModuleId requested) {
            if (requested.hasExtension()) return contains(requested) ? requested : null;
            for (String extension : List.of("js", "mjs", "ts")) {
                UiScriptModuleId candidate = requested.withExtension(extension);
                if (contains(candidate)) return candidate;
            }
            return null;
        }
    }
}

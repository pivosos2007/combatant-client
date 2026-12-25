/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.discovery;

import combatant.client.util.logging.DebugLog;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.JarURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/** Runtime view of the component indexes emitted by the annotation processor. */
public enum CombatantIndex {
    ;

    private static final String INDEX_ROOT = "META-INF/combatant/index/";
    private static final String INDEX_MANIFEST = INDEX_ROOT + "indexes.list";
    private static final Pattern INDEX_NAME = Pattern.compile("[A-Za-z0-9_.-]+");
    private static final Map<String, Kind> KINDS_BY_NAME = buildKindsByName();
    private static volatile Map<Kind, List<String>> entries;

    private static Map<String, Kind> buildKindsByName() {
        Map<String, Kind> map = new HashMap<>();
        for (Kind kind : Kind.values()) {
            map.put(kind.name(), kind);
        }
        return Map.copyOf(map);
    }

    public static List<String> entries(Kind kind) {
        return load().getOrDefault(kind, List.of());
    }

    public static List<String> entries(Kind kind, String basePackage) {
        List<String> names = entries(kind);
        if (basePackage == null || basePackage.isBlank()) return names;
        String prefix = basePackage.endsWith(".") ? basePackage : basePackage + ".";
        ArrayList<String> filtered = new ArrayList<>();
        for (String name : names) {
            if (name.equals(basePackage) || name.startsWith(prefix)) filtered.add(name);
        }
        return List.copyOf(filtered);
    }

    public static List<String> classNames(Kind kind) {
        return entries(kind);
    }

    public static List<String> classNames(Kind kind, String basePackage) {
        return entries(kind, basePackage);
    }

    private static Map<Kind, List<String>> load() {
        Map<Kind, List<String>> snapshot = entries;
        if (snapshot != null) return snapshot;
        synchronized (CombatantIndex.class) {
            snapshot = entries;
            if (snapshot != null) return snapshot;
            entries = Collections.unmodifiableMap(loadFrom(CombatantIndex.class.getClassLoader()));
            return entries;
        }
    }

    static Map<Kind, List<String>> loadFrom(ClassLoader loader) {
        EnumMap<Kind, Set<String>> collected = new EnumMap<>(Kind.class);
        for (String name : readIndexNames(loader)) {
            readResources(loader, INDEX_ROOT + name + ".idx", collected);
        }

        EnumMap<Kind, List<String>> frozen = new EnumMap<>(Kind.class);
        for (Map.Entry<Kind, Set<String>> entry : collected.entrySet()) {
            ArrayList<String> names = new ArrayList<>(entry.getValue());
            names.sort(String.CASE_INSENSITIVE_ORDER);
            frozen.put(entry.getKey(), List.copyOf(names));
        }
        return frozen;
    }

    static List<String> readIndexNames(ClassLoader loader) {
        Set<String> names = new TreeSet<>();
        Enumeration<URL> resources;
        try {
            resources = loader.getResources(INDEX_MANIFEST);
        } catch (IOException | RuntimeException error) {
            DebugLog.error("Failed to locate component index manifest", error);
            return List.of();
        }
        while (resources.hasMoreElements()) {
            URL resource = resources.nextElement();
            try {
                withResource(resource, reader -> {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        String trimmed = line.trim();
                        if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
                        if (!INDEX_NAME.matcher(trimmed).matches()) {
                            DebugLog.warn("Ignoring invalid component index name '%s' in %s", trimmed, resource);
                            continue;
                        }
                        names.add(trimmed);
                    }
                });
            } catch (IOException | RuntimeException error) {
                DebugLog.error("Failed to read component index manifest (%s)", error, resource);
            }
        }
        return List.copyOf(names);
    }

    @FunctionalInterface
    private interface ResourceReader {
        void read(BufferedReader reader) throws IOException;
    }

    private static void withResource(URL resource, ResourceReader action) throws IOException {
        // JarURLConnection caches JarFiles by default; disable caching and close the
        // connection's own JarFile so Windows build daemons release the archive.
        URLConnection connection = resource.openConnection();
        connection.setUseCaches(false);
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                connection.getInputStream(), StandardCharsets.UTF_8))) {
            action.read(reader);
        } finally {
            if (connection instanceof JarURLConnection jarConnection) {
                try {
                    jarConnection.getJarFile().close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static void readResources(ClassLoader loader,
                                      String resourceName,
                                      EnumMap<Kind, Set<String>> collected) {
        Enumeration<URL> resources;
        try {
            resources = loader.getResources(resourceName);
        } catch (IOException | RuntimeException error) {
            DebugLog.error("Failed to locate generated component index %s", error, resourceName);
            return;
        }

        while (resources.hasMoreElements()) {
            URL resource = resources.nextElement();
            try {
                withResource(resource, reader -> parseIndex(reader, collected, resource.toString()));
            } catch (IOException | RuntimeException error) {
                DebugLog.error("Failed to read generated component index %s (%s)", error, resourceName, resource);
            }
        }
    }

    static void parseIndex(BufferedReader reader,
                           EnumMap<Kind, Set<String>> collected,
                           String source) throws IOException {
        String line;
        int lineNumber = 0;
        while ((line = reader.readLine()) != null) {
            lineNumber++;
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
            int split = line.indexOf('\t');
            if (split <= 0 || split == line.length() - 1) continue;
            String kindToken = line.substring(0, split).trim();
            Kind kind = KINDS_BY_NAME.get(kindToken);
            if (kind == null) {
                DebugLog.warn("Ignoring unknown component index kind '%s' in %s:%d", kindToken, source, lineNumber);
                continue;
            }
            String value = line.substring(split + 1).trim();
            if (value.isEmpty()) continue;
            collected.computeIfAbsent(kind, ignored -> new LinkedHashSet<>()).add(value);
        }
    }

    public enum Kind {
        MODULE,
        MODULE_LIST_INFO_PROVIDER,
        HUD,
        COMMAND,
        CLICK_GUI,
        SOUND,
        ASSET_HOOK,
        TEXTURE_CATALOG,
        FONT_CATALOG,
        SCRIPT_CATALOG,
        RESOURCE_CATALOG,
        UI_SCRIPT,
        PIPELINE,
        POST_PROCESS,
        CONFIG
    }
}

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;

/**
 * Resolves configuration paths under the active storage root.
 *
 * <p>The root manager is initialized on first use and processes pending migrations
 * before publishing the root. Paths are derived without creating their target files.
 * Failure to open the configured storage prevents initialization rather than selecting
 * a fallback root.
 */
public enum ConfigPaths {
    ;

    // The root is fixed for this process; pending migrations run before any caller can cache a path.
    private static final class Storage {
        private static final ConfigurationRootManager MANAGER = open();

        private static ConfigurationRootManager open() {
            try {
                // OS process teardown releases the locks after all concurrent writer shutdown hooks finish.
                return ConfigurationRootManager.open(FabricLoader.getInstance().getGameDir());
            } catch (java.io.IOException e) {
                throw new IllegalStateException("Combatant configuration storage unavailable; recover the bootstrap metadata before restarting", e);
            }
        }
    }

    /**
     * Returns the process-owned root manager, opening storage on first use.
     * Callers must not close this shared manager while configuration I/O is active.
     * @return the shared root manager
     * @throws ExceptionInInitializerError if opening storage throws an exception during first access
     * @throws NoClassDefFoundError if the storage holder previously failed to initialize
     */
    public static ConfigurationRootManager manager() {
        return Storage.MANAGER;
    }

    private static volatile Path testRoot;

    /** Package-private test seam: redirects storage paths without opening the live root or acquiring its leases. */
    static AutoCloseable useRootForTests(Path root) {
        Objects.requireNonNull(root, "root");
        Path previous = testRoot;
        testRoot = root;
        return () -> testRoot = previous;
    }

    /** Returns the active root selected by the bootstrap metadata, not necessarily the default root. */
    public static Path root() {
        Path override = testRoot;
        return override != null ? override : manager().root();
    }

    public static Path profilesRoot() {
        return root().resolve("profiles");
    }

    public static Path subsystemsRoot() {
        return root().resolve("subsystems");
    }

    /**
     * Resolves a subsystem path below the active subsystem root. Both slash styles
     * are separators; empty segments are skipped and dot segments become {@code config}.
     * Segments are lowercased and unsupported characters become underscores. Distinct
     * inputs can resolve to the same path. No filesystem link check is performed here.
     * @param relativePath the logical subsystem path; null, blank or separator-only input selects {@code config}
     * @return the derived path, without creating it
     */
    public static Path subsystem(String relativePath) {
        Path out = subsystemsRoot();
        if (relativePath == null || relativePath.isBlank()) return out.resolve("config");

        String normalized = relativePath.trim().replace('\\', '/');
        for (String rawSegment : normalized.split("/+")) {
            if (rawSegment == null || rawSegment.isBlank()) continue;
            out = out.resolve(sanitizeSegment(rawSegment));
        }
        return out.equals(subsystemsRoot()) ? out.resolve("config") : out;
    }

    /**
     * Appends a normalized extension to the last component of the subsystem path.
     * An existing suffix is not removed or deduplicated.
     * @param relativePath the logical subsystem path
     * @param extension the suffix, with or without a leading dot; null or blank adds nothing
     * @return the derived file path
     */
    public static Path subsystemFile(String relativePath, String extension) {
        String ext = normalizeExtension(extension);
        Path path = subsystem(relativePath);
        Path fileName = path.getFileName();
        if (fileName == null) return path.resolve("config" + ext);
        return path.resolveSibling(fileName + ext);
    }

    public static String legacyNamespaceName() {
        return new String(new char[]{'c', 'o', 'm', 'b', 'a', 't', 'a', 'n', 't'});
    }

    /**
     * Maps a segment to lowercase ASCII letters, digits, underscores, hyphens and dots.
     * Empty and traversal segments map to {@code config}; the mapping is not injective.
     */
    private static String sanitizeSegment(String value) {
        String source = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        if (source.isEmpty() || source.equals(".") || source.equals("..")) return "config";

        StringBuilder out = new StringBuilder(source.length());
        for (int i = 0; i < source.length(); i++) {
            char c = source.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.') {
                out.append(c);
            } else {
                out.append('_');
            }
        }

        String result = out.toString();
        if (result.isEmpty() || result.equals(".") || result.equals("..")) return "config";
        int dot = result.indexOf('.');
        String stem = dot >= 0 ? result.substring(0, dot) : result;
        if (isWindowsReservedDevice(stem)) {
            result = "_" + result;
        }
        return result;
    }

    private static boolean isWindowsReservedDevice(String stem) {
        return switch (stem) {
            case "con", "prn", "aux", "nul",
                 "com1", "com2", "com3", "com4", "com5", "com6", "com7", "com8", "com9",
                 "lpt1", "lpt2", "lpt3", "lpt4", "lpt5", "lpt6", "lpt7", "lpt8", "lpt9" -> true;
            default -> false;
        };
    }

    /** Returns an empty suffix or a lowercased, sanitized suffix beginning with a dot. */
    private static String normalizeExtension(String extension) {
        if (extension == null || extension.isBlank()) return "";
        String ext = extension.trim().toLowerCase(Locale.ROOT);
        if (!ext.startsWith(".")) ext = "." + ext;
        return ext.replaceAll("[^a-z0-9._-]", "_");
    }
}

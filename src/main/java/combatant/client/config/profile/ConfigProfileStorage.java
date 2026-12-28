/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.profile;

import combatant.client.config.ConfigPaths;
import combatant.client.config.persist.AtomicFileStore;
import combatant.client.util.logging.DebugLog;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.LongSupplier;

public final class ConfigProfileStorage {
    public static final String EXTENSION = ".cbcfg";
    private static final long REFRESH_INTERVAL_MS = 1600L;

    private final Path rootOverride;
    private final LongSupplier clock;
    private final ConfigProfileBinaryCodec codec = new ConfigProfileBinaryCodec();
    private final Map<ConfigProfileType, List<ConfigProfileMeta>> cached = new EnumMap<>(ConfigProfileType.class);
    private final Map<ConfigProfileType, Long> refreshedAt = new EnumMap<>(ConfigProfileType.class);
    private long lastLooseScanMs;

    public ConfigProfileStorage() {
        this(null);
    }

    ConfigProfileStorage(Path rootOverride) {
        this(rootOverride, System::currentTimeMillis);
    }

    ConfigProfileStorage(Path rootOverride, LongSupplier clock) {
        this.rootOverride = rootOverride;
        this.clock = clock != null ? clock : System::currentTimeMillis;
    }

    public synchronized void invalidate() {
        cached.clear();
        refreshedAt.clear();
        lastLooseScanMs = 0L;
    }

    public static String sanitizeFileName(String name) {
        if (name == null) return "config";
        String base = name.trim().toLowerCase(Locale.ROOT);
        if (base.endsWith(EXTENSION)) base = base.substring(0, base.length() - EXTENSION.length());
        if (base.isEmpty()) return "config";
        StringBuilder out = new StringBuilder(base.length());
        for (int i = 0; i < base.length(); i++) {
            char c = base.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-') {
                out.append(c);
            } else if (c == '.') {
                if (!out.isEmpty() && out.charAt(out.length() - 1) != '.') {
                    out.append('.');
                }
            } else {
                out.append('_');
            }
        }
        int end = out.length();
        while (end > 0 && out.charAt(end - 1) == '.') {
            end--;
        }
        int start = 0;
        while (start < end && out.charAt(start) == '.') {
            start++;
        }
        String sanitized = start < end ? out.substring(start, end) : "";
        if (sanitized.isEmpty()) return "config";
        int dot = sanitized.indexOf('.');
        String stem = dot >= 0 ? sanitized.substring(0, dot) : sanitized;
        if (isWindowsReservedDevice(stem)) {
            sanitized = "_" + sanitized;
        }
        return sanitized;
    }

    private static boolean isWindowsReservedDevice(String stem) {
        return switch (stem) {
            case "con", "prn", "aux", "nul",
                 "com1", "com2", "com3", "com4", "com5", "com6", "com7", "com8", "com9",
                 "lpt1", "lpt2", "lpt3", "lpt4", "lpt5", "lpt6", "lpt7", "lpt8", "lpt9" -> true;
            default -> false;
        };
    }

    public Path root() {
        return rootOverride != null ? rootOverride : ConfigPaths.profilesRoot();
    }

    public Path directory(ConfigProfileType type) {
        return root().resolve(type.folderName());
    }

    public synchronized List<ConfigProfileMeta> list(ConfigProfileType type) {
        long now = clock.getAsLong();
        if (lastLooseScanMs == 0L || now - lastLooseScanMs >= REFRESH_INTERVAL_MS) {
            boolean movedLoose = normalizeLooseProfiles();
            lastLooseScanMs = now;
            if (movedLoose) {
                // A newly normalized profile must be visible on this very call, not after cache expiry.
                cached.clear();
                refreshedAt.clear();
            }
        }
        List<ConfigProfileMeta> existing = cached.get(type);
        if (existing != null && now - refreshedAt.getOrDefault(type, 0L) < REFRESH_INTERVAL_MS) return existing;
        List<ConfigProfileMeta> out = new ArrayList<>();
        Path dir = directory(type);
        if (!Files.isDirectory(dir)) {
            cached.put(type, List.of());
            refreshedAt.put(type, now);
            return List.of();
        }
        try (var stream = Files.list(dir)) {
            stream.filter(Files::isRegularFile)
                    .map(ConfigProfileStorage::primaryPath)
                    .filter(path -> path.getFileName().toString().endsWith(EXTENSION))
                    .distinct()
                    .forEach(path -> {
                        try {
                            // Listing validates only the container (header, payload bounds, CRC) so
                            // metadata refreshes do not inflate and parse every stored profile payload.
                            ConfigProfileMeta meta = readValidated(path, codec::readMeta);
                            if (meta != null) out.add(meta);
                        } catch (Exception e) {
                            DebugLog.error("Failed to read profile meta %s", e, path.toAbsolutePath());
                        }
                    });
        } catch (IOException e) {
            DebugLog.error("Failed to list profiles %s", e, dir.toAbsolutePath());
        }
        out.sort(Comparator.comparingLong(ConfigProfileMeta::updatedAt).reversed());
        List<ConfigProfileMeta> result = List.copyOf(out);
        cached.put(type, result);
        refreshedAt.put(type, now);
        return result;
    }

    public synchronized ImportResult importProfileFile(Path source, boolean moveSource) throws IOException {
        if (source == null) throw new IllegalArgumentException("profile path is null");
        if (!Files.isRegularFile(source)) throw new IOException("profile is not a regular file: " + source);
        String fileName = source.getFileName() == null ? "" : source.getFileName().toString();
        if (!fileName.toLowerCase(Locale.ROOT).endsWith(EXTENSION)) {
            throw new IOException("not a " + EXTENSION + " profile: " + source);
        }

        byte[] bytes = Files.readAllBytes(source);
        ConfigProfileSnapshot decoded = codec.read(bytes);
        ConfigProfileMeta meta = normalizeMeta(decoded.meta());
        if (!meta.equals(decoded.meta())) {
            bytes = codec.write(new ConfigProfileSnapshot(meta, decoded.entries()));
        }
        Path dest = file(meta.type(), meta.getId());
        Files.createDirectories(dest.getParent());

        Path sourceAbs = source.toAbsolutePath().normalize();
        Path destAbs = dest.toAbsolutePath().normalize();
        if (!sourceAbs.equals(destAbs) || !meta.equals(decoded.meta())) {
            writeValidated(dest, bytes);
            if (moveSource && !sourceAbs.equals(destAbs)) Files.delete(source);
        }
        invalidate();
        return new ImportResult(meta, dest);
    }

    public ConfigProfileSnapshot read(ConfigProfileType type, String idOrName) throws IOException {
        Path path = file(type, idOrName);
        // Loading keeps full payload validation so malformed payloads still recover from .bak.
        ConfigProfileSnapshot snapshot = readValidated(path, codec::read);
        if (snapshot == null) throw new IOException("profile or valid backup not found: " + path);
        return snapshot;
    }

    public ConfigProfileSnapshot read(ConfigProfileMeta meta) throws IOException {
        if (meta == null) throw new IllegalArgumentException("profile meta is null");
        return read(meta.type(), meta.getId());
    }

    public synchronized void save(ConfigProfileSnapshot snapshot) throws IOException {
        if (snapshot == null) throw new IllegalArgumentException("snapshot is null");
        ConfigProfileMeta meta = normalizeMeta(snapshot.meta()).withCombatantVersion(currentCombatantVersion());
        Files.createDirectories(directory(meta.type()));
        Path path = file(meta.type(), meta.getId());
        writeValidated(path, codec.write(new ConfigProfileSnapshot(meta, snapshot.entries())));
        invalidate();
        DebugLog.config("Config profile saved: %s", path.toAbsolutePath());
    }

    private static ConfigProfileMeta normalizeMeta(ConfigProfileMeta meta) {
        String id = sanitizeFileName(meta.getId());
        if (id.equals(meta.getId())) return meta;
        return new ConfigProfileMeta(id, meta.name(), meta.type(), meta.author(), meta.createdAt(),
                meta.updatedAt(), meta.version(), meta.combatantVersion());
    }

    @FunctionalInterface
    private interface Decoder<T> {
        T decode(byte[] bytes) throws IOException;
    }

    /** Keep validation local to this read. Backup restoration can validate another file before returning. */
    private static <T> T readValidated(Path path, Decoder<T> decoder) throws IOException {
        class Reader implements AtomicFileStore.Validator {
            byte[] validated;
            T decoded;

            @Override
            public boolean isValid(byte[] bytes) {
                try {
                    decoded = decoder.decode(bytes);
                    validated = bytes;
                    return true;
                } catch (IOException | RuntimeException invalid) {
                    return false;
                }
            }
        }
        Reader reader = new Reader();
        AtomicFileStore.ReadResult result = AtomicFileStore.readRecovering(path, reader);
        if (!result.found()) return null;
        return result.bytes() == reader.validated ? reader.decoded : decoder.decode(result.bytes());
    }

    /** Full decode validation used when rotating backups. */
    private boolean validProfileBytes(byte[] bytes) {
        try {
            codec.read(bytes);
            return true;
        } catch (IOException | RuntimeException invalid) {
            return false;
        }
    }

    /** Atomic write that only rotates a decodable existing profile into {@code .bak}. */
    void writeValidated(Path path, byte[] bytes) throws IOException {
        AtomicFileStore.write(path, bytes, this::validProfileBytes);
    }

    private static String currentCombatantVersion() {
        try {
            return combatant.client.runtime.CombatantBuild.version();
        } catch (Throwable t) {
            return "";
        }
    }

    public synchronized boolean delete(ConfigProfileType type, String idOrName) throws IOException {
        Path path = file(type, idOrName);
        // Backup first: a failed backup removal must not delete the primary and leave a backup recovery would restore.
        boolean deletedBackup = Files.deleteIfExists(AtomicFileStore.backupOf(path));
        boolean deletedPrimary = Files.deleteIfExists(path);
        if (deletedPrimary || deletedBackup) {
            invalidate();
        }
        return deletedPrimary || deletedBackup;
    }

    public synchronized ConfigProfileSnapshot rename(ConfigProfileType type, String idOrName, String newName) throws IOException {
        if (newName == null || newName.isBlank()) throw new IllegalArgumentException("profile name is blank");
        String oldId = sanitizeFileName(idOrName);
        ConfigProfileSnapshot old = read(type, oldId);
        ConfigProfileMeta oldMeta = old.meta();
        ConfigProfileMeta newMeta = oldMeta.withName(newName.trim(), System.currentTimeMillis());
        Path oldPath = file(type, oldId);
        Path newPath = file(type, newMeta.getId());
        if (!oldPath.equals(newPath) && profileFilesExist(newPath)) {
            throw new IOException("profile already exists: " + newMeta.name());
        }
        ConfigProfileSnapshot renamed = new ConfigProfileSnapshot(newMeta, old.entries());
        save(renamed);
        if (!oldPath.equals(newPath)) {
            Path oldBackup = AtomicFileStore.backupOf(oldPath);
            Path stagedOld = null;
            boolean movedOld = false;
            try {
                if (Files.exists(oldPath)) {
                    stagedOld = Files.createTempFile(oldPath.getParent(), oldPath.getFileName().toString() + ".", ".rename-old.tmp");
                    Files.move(oldPath, stagedOld, StandardCopyOption.REPLACE_EXISTING);
                    movedOld = true;
                }
                Files.deleteIfExists(oldBackup);
                if (stagedOld != null) {
                    Files.deleteIfExists(stagedOld);
                }
            } catch (IOException cleanupFailure) {
                if (movedOld) {
                    try {
                        Files.move(stagedOld, oldPath, StandardCopyOption.REPLACE_EXISTING);
                    } catch (IOException restoreFailure) {
                        cleanupFailure.addSuppressed(restoreFailure);
                    }
                } else if (stagedOld != null) {
                    try {
                        Files.deleteIfExists(stagedOld);
                    } catch (IOException tempCleanupFailure) {
                        cleanupFailure.addSuppressed(tempCleanupFailure);
                    }
                }
                try {
                    Files.deleteIfExists(newPath);
                } catch (IOException rollbackFailure) {
                    cleanupFailure.addSuppressed(rollbackFailure);
                }
                invalidate();
                throw cleanupFailure;
            }
        }
        invalidate();
        return renamed;
    }

    public boolean hasBackup(ConfigProfileType type, String idOrName) {
        return Files.isRegularFile(AtomicFileStore.backupOf(file(type, idOrName)));
    }

    /** Validates and restores a .cbcfg backup without overwriting the backup itself. */
    public synchronized void restoreBackup(ConfigProfileType type, String idOrName) throws IOException {
        Path target = file(type, idOrName);
        Path backup = AtomicFileStore.backupOf(target);
        byte[] bytes = Files.readAllBytes(backup);
        ConfigProfileSnapshot recovered = codec.read(bytes);
        if (recovered.meta().type() != type || !recovered.meta().getId().equals(sanitizeFileName(idOrName)))
            throw new IOException("backup belongs to another profile");
        Path preserve = target.resolveSibling(target.getFileName() + ".before-restore");
        if (Files.isRegularFile(target)) Files.copy(target, preserve, StandardCopyOption.REPLACE_EXISTING);
        // Keep the recovered .bak intact; the pre-restore primary is saved separately.
        AtomicFileStore.write(target, bytes, existing -> false);
        invalidate();
    }

    public boolean exists(ConfigProfileType type, String idOrName) {
        return profileFilesExist(file(type, idOrName));
    }

    private static boolean profileFilesExist(Path path) {
        return Files.exists(path) || Files.isRegularFile(AtomicFileStore.backupOf(path));
    }

    private static Path primaryPath(Path path) {
        String name = path.getFileName().toString();
        if (!name.endsWith(EXTENSION + AtomicFileStore.BACKUP_SUFFIX)) return path;
        return path.resolveSibling(name.substring(0, name.length() - AtomicFileStore.BACKUP_SUFFIX.length()));
    }

    public Path file(ConfigProfileType type, String idOrName) {
        String id = sanitizeFileName(idOrName);
        if (!id.endsWith(EXTENSION)) id += EXTENSION;
        return directory(type).resolve(id);
    }

    private boolean normalizeLooseProfiles() {
        if (!Files.isDirectory(root())) return false;
        List<Path> candidates = new ArrayList<>();
        try (var stream = Files.walk(root())) {
            stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(EXTENSION))
                    .forEach(candidates::add);
        } catch (IOException e) {
            DebugLog.error("Failed to scan loose config profiles %s", e, root().toAbsolutePath());
            return false;
        }

        boolean movedAny = false;
        for (Path candidate : candidates) {
            try {
                // Header/CRC metadata is enough to locate the destination; payload decoding is deferred to load.
                ConfigProfileMeta meta = codec.readMeta(Files.readAllBytes(candidate));
                Path dest = file(meta.type(), meta.getId());
                Path candidateAbs = candidate.toAbsolutePath().normalize();
                Path destAbs = dest.toAbsolutePath().normalize();
                if (candidateAbs.equals(destAbs)) continue;
                if (profileFilesExist(dest)) {
                    DebugLog.warn("Skipping loose config profile %s; target already exists at %s", candidateAbs, destAbs);
                    continue;
                }
                Files.createDirectories(dest.getParent());
                try {
                    Files.move(candidate, dest);
                    movedAny = true;
                    DebugLog.config("Moved config profile %s -> %s", candidateAbs, destAbs);
                } catch (FileAlreadyExistsException exists) {
                    DebugLog.warn("Skipping loose config profile %s; target already exists at %s", candidateAbs, destAbs);
                }
            } catch (Exception e) {
                DebugLog.error("Failed to normalize config profile %s", e, candidate.toAbsolutePath());
            }
        }
        return movedAny;
    }

    public record ImportResult(ConfigProfileMeta meta, Path path) {
    }
}

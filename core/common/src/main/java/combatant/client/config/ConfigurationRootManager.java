/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import combatant.client.config.storage.StorageFiles;

import java.io.IOException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/**
 * Owns the active configuration root and the filesystem leases acquired at startup.
 *
 * <p>The bootstrap properties file is located under the game directory, independently
 * of the active root. Pending migrations are recovered before {@link #open(Path)} returns;
 * an unavailable configured root is an error, not a reason to select the default root.
 * Scheduling a migration does not switch the root of an already opened manager.
 * The caller must retain the manager while its storage is in use and release it only
 * after writers have stopped. Package-private migration operations run during startup,
 * before the manager is published.
 */
public final class ConfigurationRootManager implements AutoCloseable {
    /** Root-local lease filename, excluded from migration snapshots. */
    static final String LOCK_FILE = ".combatant-root.lock";
    private final Path defaultRoot;
    private final Path bootstrap;
    private final List<StorageFiles.Lease> leases = new ArrayList<>();
    private Properties metadata;
    private Path root;
    private boolean closed;

    private ConfigurationRootManager(Path gameDirectory) throws IOException {
        Path config = StorageFiles.checked(gameDirectory).resolve("config");
        StorageFiles.checked(config);
        Files.createDirectories(config);
        defaultRoot = config.resolve("combatant");
        bootstrap = config.resolve("combatant-storage.properties");
    }

    /**
     * Opens the bootstrap and active-root leases and recovers any pending transfer.
     *
     * <p>On first use the default directory is created and the initial metadata is
     * held in memory. An existing bootstrap must have schema 1 and an active path.
     * Acquired leases are closed on an I/O or runtime exception during startup.
     *
     * @param gameDirectory the game instance directory containing the config directory
     * @return the initialized manager, owning its acquired leases
     * @throws IOException if a lease, configured root, metadata or migration cannot be opened
     */
    public static ConfigurationRootManager open(Path gameDirectory) throws IOException {
        ConfigurationRootManager manager = new ConfigurationRootManager(gameDirectory);
        try {
            manager.start();
            return manager;
        } catch (IOException | RuntimeException e) {
            try { manager.close(); } catch (IOException close) { e.addSuppressed(close); }
            throw e;
        }
    }

    /** Initializes storage under the bootstrap lease before publishing this manager. */
    private void start() throws IOException {
        leases.add(StorageFiles.lock(bootstrap.resolveSibling("combatant-storage.lock")));
        boolean existing = StorageFiles.exists(bootstrap);
        metadata = StorageFiles.read(bootstrap);
        if (existing && (!"1".equals(metadata.getProperty("schema")) || metadata.getProperty("active") == null)) {
            throw new IOException("Unsupported or corrupt bootstrap metadata: " + bootstrap);
        }
        root = existing ? absoluteMetadataPath("active") : defaultRoot;
        if (!existing) {
            StorageFiles.checked(root);
            Files.createDirectories(root);
            metadata.setProperty("schema", "1");
            metadata.setProperty("active", root.toString());
            metadata.setProperty("state", "IDLE");
        }
        requireRoot(root);
        leases.add(StorageFiles.lock(root.resolve(LOCK_FILE)));
        String state = metadata.getProperty("state", "IDLE");
        if (!state.equals("IDLE") && !state.equals("COMMITTED")) {
            try {
                new ConfigurationMigrationService().recover(this);
            } catch (IOException e) {
                metadata.setProperty("lastError", e.toString());
                try { StorageFiles.write(bootstrap, metadata); }
                catch (IOException journalError) { e.addSuppressed(journalError); }
                throw new IOException("Configuration migration stopped; source preserved. Recovery metadata: " + bootstrap, e);
            }
        }
    }

    /**
     * Returns the active root selected at startup, including completed migration recovery.
     * The path remains available after close, but no lease is then guaranteed.
     */
    public Path root() { return root; }
    /** Returns the instance-local default root, whether or not it currently exists. */
    public Path defaultRoot() { return defaultRoot; }
    /** Returns the location of the root-selection and migration properties file. */
    public Path bootstrapFile() { return bootstrap; }
    /**
     * Returns the in-memory journal state, defaulting to {@code IDLE} for a missing key.
     * This does not reread or validate the on-disk journal.
     */
    public synchronized String migrationState() { return metadata.getProperty("state", "IDLE"); }
    /**
     * Returns the recorded destination for a non-idle, non-committed migration.
     *
     * @return the stored path without filesystem validation, or {@code null} if there
     *         is no pending destination or the destination property is absent
     * @throws InvalidPathException if the recorded destination cannot be parsed
     */
    public synchronized Path pendingDestination() {
        if (List.of("IDLE", "COMMITTED").contains(migrationState())) return null;
        String destination = metadata.getProperty("destination");
        return destination == null ? null : Path.of(destination);
    }

    /**
     * Derives a candidate root under the selected parent without creating it.
     *
     * @param selectedParent the directory chosen for the new configuration root
     * @return the checked absolute parent with {@code combatant} appended
     * @throws IOException if checking the parent path fails
     */
    public Path destinationUnder(Path selectedParent) throws IOException {
        return StorageFiles.checked(selectedParent).resolve("combatant");
    }

    /**
     * Records a migration request for startup recovery without copying data or changing the active root.
     *
     * <p>The destination is rechecked and must not exist or overlap the source.
     * The journal is published before the in-memory metadata reference is replaced.
     * An I/O failure during publication does not establish that the on-disk request was unchanged.
     *
     * @param destination the proposed root itself, not its parent
     * @throws IOException if closed, a migration is already pending, validation fails,
     *         or writing the bootstrap fails
     */
    public synchronized void schedule(Path destination) throws IOException {
        if (closed) throw new IOException("Storage manager is closed");
        if (!List.of("IDLE", "COMMITTED").contains(migrationState())) {
            throw new IOException("A configuration migration is already scheduled");
        }
        Path target = ConfigurationMigrationService.preflight(root, destination);
        Properties next = new Properties();
        next.setProperty("schema", "1");
        next.setProperty("active", root.toString());
        next.setProperty("source", root.toString());
        next.setProperty("destination", target.toString());
        next.setProperty("state", "PREPARING");
        StorageFiles.write(bootstrap, next);
        metadata = next;
    }

    /**
     * Schedules a migration to the default root using the same constraints as {@link #schedule(Path)}.
     * A preserved directory from an earlier migration must not occupy the destination.
     *
     * @throws IOException if the migration cannot be scheduled, including an occupied default root
     */
    public synchronized void restoreDefault() throws IOException { schedule(defaultRoot); }

    /**
     * Replaces a {@code PREPARING} journal with an idle journal pointing to the current root.
     * Does not remove transfer files. An I/O failure can occur after journal publication.
     *
     * @throws IOException if closed, the state is not {@code PREPARING}, or publication fails
     */
    public synchronized void cancelScheduled() throws IOException {
        if (closed) throw new IOException("Storage manager is closed");
        if (!migrationState().equals("PREPARING")) throw new IOException("No cancellable scheduled migration");
        Properties next = new Properties();
        next.setProperty("schema", "1");
        next.setProperty("active", root.toString());
        next.setProperty("state", "IDLE");
        StorageFiles.write(bootstrap, next);
        metadata = next;
    }

    /**
     * Cancels an unactivated migration while the instance is offline.
     * Acquires the bootstrap and source-root leases, requires a pending state and
     * an active path matching the recorded source, and writes an idle journal.
     * Transfer directories and manifest files are not deleted.
     *
     * @param gameDirectory the instance directory owning the bootstrap
     * @throws IOException if storage is locked, the journal is invalid or no longer
     *         pending, the source is unavailable, or journal publication or lease closure fails
     */
    public static void cancelPendingMigration(Path gameDirectory) throws IOException {
        try (var manager = new ConfigurationRootManager(gameDirectory)) {
            manager.leases.add(StorageFiles.lock(manager.bootstrap.resolveSibling("combatant-storage.lock")));
            manager.metadata = StorageFiles.read(manager.bootstrap);
            if (!"1".equals(manager.metadata.getProperty("schema"))) throw new IOException("Invalid bootstrap schema");
            String state = manager.migrationState();
            if (!List.of("PREPARING", "COPYING", "VERIFYING", "COMMITTING").contains(state)) {
                throw new IOException("No pending migration to cancel");
            }
            Path source = manager.absoluteMetadataPath("source");
            if (!source.equals(manager.absoluteMetadataPath("active"))) throw new IOException("Migration already activated");
            requireRoot(source);
            manager.leases.add(StorageFiles.lock(source.resolve(LOCK_FILE)));
            Properties idle = new Properties();
            idle.setProperty("schema", "1");
            idle.setProperty("active", source.toString());
            idle.setProperty("state", "IDLE");
            StorageFiles.write(manager.bootstrap, idle);
        }
    }

    /** Returns the mutable journal owned by this manager for startup migration operations. */
    Properties metadata() { return metadata; }
    /**
     * Sets the in-memory journal state before publishing it. On failure the in-memory
     * state is not rolled back; the caller must not infer the disk state from the exception.
     */
    void persist(String state) throws IOException {
        metadata.setProperty("state", state);
        StorageFiles.write(bootstrap, metadata);
    }

    /** Resolves a required absolute journal path and checks its existing filesystem components. */
    Path absoluteMetadataPath(String key) throws IOException {
        try {
            Path path = Path.of(metadata.getProperty(key, ""));
            if (!path.isAbsolute()) throw new IOException("Missing/relative metadata path: " + key);
            return StorageFiles.checked(path);
        } catch (InvalidPathException e) {
            throw new IOException("Invalid metadata path: " + key, e);
        }
    }

    /** Retains an additional lease on the destination until this manager is closed. */
    void lockDestination(Path destination) throws IOException {
        requireRoot(destination);
        leases.add(StorageFiles.lock(destination.resolve(LOCK_FILE)));
    }

    /**
     * Publishes the committed journal and then switches the in-memory root.
     * The caller must already hold the destination lease and have verified its contents.
     * A publication failure can leave the journal and root field out of agreement.
     */
    void activate(Path destination) throws IOException {
        metadata.remove("lastError");
        metadata.setProperty("active", destination.toString());
        persist("COMMITTED");
        root = destination;
    }

    /** Rejects unavailable roots without creating directories or falling back to another location. */
    private static void requireRoot(Path path) throws IOException {
        StorageFiles.checked(path);
        if (!Files.isDirectory(path, NOFOLLOW_LINKS) || !Files.isReadable(path) || !Files.isWritable(path)) {
            throw new IOException("Configured directory unavailable; no fallback was activated: " + path);
        }
    }

    /**
     * Marks this manager closed and attempts to release every lease in reverse acquisition order.
     * The lease list is cleared even if an individual close fails. Does not flush config writers.
     *
     * @throws IOException the last I/O failure encountered while closing the leases, if any
     */
    @Override public synchronized void close() throws IOException {
        closed = true;
        IOException failure = null;
        for (StorageFiles.Lease lease : leases.reversed()) {
            try { lease.close(); } catch (IOException e) { failure = e; }
        }
        leases.clear();
        if (failure != null) throw failure;
    }
}

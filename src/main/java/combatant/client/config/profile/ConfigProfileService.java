/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.profile;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;
import combatant.client.features.module.Module;

/**
 * Coordinates stored profiles with live configuration and server-profile tracking.
 *
 * <p>Capture and application access the current configuration owners directly;
 * callers must arrange access in the appropriate client context. Storage operations
 * perform synchronous I/O. There is no service-wide transaction spanning storage,
 * live settings and binding updates.
 */
public final class ConfigProfileService {
    public static final ConfigProfileService INSTANCE = new ConfigProfileService();

    private final ConfigProfileStorage storage = new ConfigProfileStorage();
    private final ConfigProfileCollector collector = new ConfigProfileCollector();
    private final ConfigProfileApplier applier = new ConfigProfileApplier();
    private final ConfigProfileDiffEngine diffEngine = new ConfigProfileDiffEngine();
    private final ConfigShareCodec shareCodec = new ConfigShareCodec();

    private ConfigProfileService() {
    }

    /**
     * Returns the storage instance used by this service.
     * @return the shared storage; direct operations bypass this service's binding updates
     */
    public ConfigProfileStorage storage() {
        return storage;
    }

    /**
     * Lists stored profile metadata, newest update first.
     * The storage may serve a cached result or recover files during a scan.
     * @param type the profile category
     * @return an unmodifiable list; unreadable entries may be omitted
     */
    public List<ConfigProfileMeta> list(ConfigProfileType type) {
        return storage.list(type);
    }

    /**
     * Captures and saves the live configuration in the specified category.
     * If a profile is found by its normalized name, retains its identity, name,
     * creation time and author while replacing its entries and update time.
     * Updates dirty tracking if the saved profile is active.
     * @param type the profile category
     * @param name the requested name; capture supplies a default for null or blank names
     * @return the captured snapshot, before storage stamps the saving client version
     * @throws IOException if the profile cannot be saved
     */
    public ConfigProfileSnapshot saveCurrent(ConfigProfileType type, String name) throws IOException {
        ConfigProfileMeta old = find(type, name);
        ConfigProfileSnapshot snapshot = collector.collect(type, name);
        if (old != null) {
            ConfigProfileMeta meta = new ConfigProfileMeta(
                    old.getId(),
                    old.name(),
                    old.type(),
                    old.author(),
                    old.createdAt(),
                    System.currentTimeMillis(),
                    ConfigProfileBinaryCodec.VERSION
            );
            snapshot = collector.collectWithMeta(meta);
        }
        storage.save(snapshot);
        ConfigServerBindings.INSTANCE.saved(type, snapshot.meta().getId(), snapshot.entries());
        return snapshot;
    }

    /**
     * Captures live settings using the supplied profile identity and a new update time.
     * Does not require that the target already exist. Updates the matching active
     * profile's dirty-tracking baseline after saving.
     * @param target metadata identifying the category and destination
     * @return the captured snapshot, before storage stamps the saving client version
     * @throws IllegalArgumentException if target is null
     * @throws IOException if saving fails
     */
    public ConfigProfileSnapshot overwriteCurrent(ConfigProfileMeta target) throws IOException {
        if (target == null) throw new IllegalArgumentException("profile meta is null");
        ConfigProfileMeta meta = target.withUpdatedAt(System.currentTimeMillis());
        ConfigProfileSnapshot snapshot = collector.collectWithMeta(meta);
        storage.save(snapshot);
        ConfigServerBindings.INSTANCE.saved(target.type(), target.getId(), snapshot.entries());
        return snapshot;
    }

    /**
     * Checks whether a regular backup file is present.
     * @param type the profile category
     * @param idOrName the profile identity or name, normalized by storage
     * @return true if the backup is a regular file, without validating its contents
     */
    public boolean backupExists(ConfigProfileType type, String idOrName) {
        return storage.hasBackup(type, idOrName);
    }

    /**
     * Restores a validated backup to the primary profile file.
     * If that identity is active, also reapplies the restored configuration to live
     * owners. Failure during application does not undo the preceding disk restore.
     * @param type the profile category
     * @param idOrName the profile identity or name, normalized by storage
     * @throws IOException if the backup is unavailable, invalid, belongs to another
     *         profile, or storage or the subsequent application I/O fails
     */
    public void restoreBackup(ConfigProfileType type, String idOrName) throws IOException {
        storage.restoreBackup(type, idOrName);
        String id = ConfigProfileStorage.sanitizeFileName(idOrName);
        // Replace live values before auto-save can write the pre-restore state back to disk.
        if (id.equals(ConfigServerBindings.INSTANCE.activeProfile(type))) apply(type, id);
    }

    /**
     * Reads a stored snapshot without applying it to live owners.
     * Storage may recover the primary from its backup or quarantine an unusable file.
     * @param type the profile category
     * @param idOrName the profile identity or name, normalized by storage
     * @return the decoded snapshot
     * @throws IOException if neither primary nor backup yields a readable profile
     */
    public ConfigProfileSnapshot read(ConfigProfileType type, String idOrName) throws IOException {
        return storage.read(type, idOrName);
    }

    /**
     * Reads and applies a stored profile, then records it as active.
     * Before applying a different identity, pending edits to the previous active
     * profile are saved. The new tracking baseline is collected from live settings
     * rather than copied from the file. Application may be partial; the result is
     * not a transaction commit indicator and no rollback is performed here.
     * @param type the profile category
     * @param idOrName the profile identity or name, normalized by storage
     * @return counts of applied owners, missing owners and missing or failed values
     * @throws IOException if reading or saving the previous active profile fails
     */
    public ConfigProfileApplier.ApplyResult apply(ConfigProfileType type, String idOrName) throws IOException {
        ConfigProfileSnapshot snapshot = storage.read(type, idOrName);
        ConfigServerBindings.INSTANCE.beforeApply(type, snapshot.meta().getId());
        ConfigProfileApplier.ApplyResult result = applier.apply(snapshot);
        ConfigServerBindings.INSTANCE.applied(type, snapshot);
        return result;
    }

    /**
     * Compares a stored profile against a fresh capture of live settings.
     * Does not apply the selected values; reading may perform storage recovery.
     * @param type the profile category
     * @param idOrName the selected profile identity or name
     * @return changes from current values to selected values
     * @throws IOException if the selected profile cannot be read
     */
    public ConfigProfileDiff diffWithCurrent(ConfigProfileType type, String idOrName) throws IOException {
        ConfigProfileSnapshot selected = storage.read(type, idOrName);
        ConfigProfileSnapshot current = collector.collectWithMeta(new ConfigProfileMeta(
                "__current__",
                "Current",
                type,
                "Runtime",
                System.currentTimeMillis(),
                System.currentTimeMillis(),
                ConfigProfileBinaryCodec.VERSION
        ));
        return diffEngine.compare(current, selected);
    }

    /**
     * Renames a stored profile and updates matching server bindings and active identity.
     * The storage writes the renamed snapshot before removing the old file when
     * its path changes. File and binding changes do not form one atomic operation.
     * @param type the profile category
     * @param idOrName the existing identity or name
     * @param newName the requested nonblank name
     * @return the renamed snapshot, before the storage version stamp
     * @throws IllegalArgumentException if newName is null or blank
     * @throws IOException if the original cannot be read, the new identity conflicts,
     *         or the file operations fail
     */
    public ConfigProfileSnapshot rename(ConfigProfileType type, String idOrName, String newName) throws IOException {
        ConfigProfileSnapshot renamed = storage.rename(type, idOrName, newName);
        ConfigServerBindings.INSTANCE.renamed(type, ConfigProfileStorage.sanitizeFileName(idOrName), renamed.meta().getId());
        return renamed;
    }

    /**
     * Deletes the primary profile and, if removed, its backup and associated bindings.
     * @param type the profile category
     * @param idOrName the profile identity or name
     * @return true if the primary was deleted; false if absent, in which case
     *         backup and binding cleanup are not performed
     * @throws IOException if a file deletion fails; the primary may already be gone
     */
    public boolean delete(ConfigProfileType type, String idOrName) throws IOException {
        boolean deleted = storage.delete(type, idOrName);
        if (deleted) ConfigServerBindings.INSTANCE.removed(type, ConfigProfileStorage.sanitizeFileName(idOrName));
        return deleted;
    }

    /**
     * Imports a decoded profile file to the destination selected by its metadata.
     * An existing profile at that destination may be replaced. If requested, the
     * source is deleted after writing a distinct destination. No live application
     * or binding update is performed here.
     * @param source the regular .cbcfg file to import
     * @param moveSource whether to delete the source after a distinct destination is written
     * @return the decoded metadata and destination path
     * @throws IllegalArgumentException if source is null
     * @throws IOException if reading, decoding, writing or source deletion fails
     */
    public ConfigProfileStorage.ImportResult importProfileFile(Path source, boolean moveSource) throws IOException {
        return storage.importProfileFile(source, moveSource);
    }

    /** String boundary overload for callers that do not own filesystem path types. */
    public ConfigProfileStorage.ImportResult importProfileFile(String source, boolean moveSource) throws IOException {
        return importProfileFile(Path.of(source), moveSource);
    }


    /**
     * Encodes the stored snapshot as a profile share code without applying it.
     * @param type the profile category
     * @param idOrName the profile identity or name
     * @return the textual profile code
     * @throws IOException if storage reading or encoding fails
     */
    public String profileCode(ConfigProfileType type, String idOrName) throws IOException {
        return shareCodec.encodeProfile(storage.read(type, idOrName));
    }

    /**
     * Captures one module's non-sensitive settings and encodes a module share code.
     * @param module the live module to capture
     * @return the textual single-module code
     * @throws IllegalArgumentException if module is null
     * @throws IOException if encoding fails
     */
    public String moduleCode(Module module) throws IOException {
        return shareCodec.encodeModule(collector.collectModule(module), collector.authorName());
    }

    /**
     * Decodes a share code without saving or applying its snapshot.
     * @param text the pasted code, possibly containing whitespace
     * @return the decoded kind and snapshot
     * @throws ConfigShareCodec.ShareCodeException if the code is unrecognized,
     *         unsupported, corrupt or empty
     */
    public ConfigShareCodec.Decoded decodeShareCode(String text) throws ConfigShareCodec.ShareCodeException {
        return shareCodec.decode(text);
    }

    /**
     * Counts recognized and unrecognized owners and value keys without applying settings.
     * Recognition is not proof that each value will be accepted by its setter.
     * @param snapshot the candidate snapshot, or null for zero counts
     * @return the inspection counts
     */
    public ConfigProfileApplier.Inspection inspect(ConfigProfileSnapshot snapshot) {
        return applier.inspect(snapshot);
    }

    /**
     * Applies a supplied snapshot directly to live owners without the stored-profile
     * binding transition performed by {@link #apply(ConfigProfileType, String)}.
     * The applier may save affected owners' configuration; the snapshot itself is
     * not stored as a named profile by this method.
     * @param snapshot the candidate snapshot, or null for a no-op
     * @return counts of applied owners, missing owners and missing or failed values
     */
    public ConfigProfileApplier.ApplyResult applySnapshot(ConfigProfileSnapshot snapshot) {
        return applier.apply(snapshot);
    }

    /**
     * Saves a supplied snapshot under an available name in its category.
     * Existing names detected by storage are skipped using numbered suffixes.
     * The existence check and write are separate operations, not a reservation.
     * Does not apply the snapshot to live owners.
     * @param snapshot the non-null snapshot to import
     * @return the new metadata, before the storage version stamp
     * @throws IOException if no candidate through suffix 999 is available or saving fails
     */
    public ConfigProfileMeta importSnapshot(ConfigProfileSnapshot snapshot) throws IOException {
        ConfigProfileType type = snapshot.meta().type();
        String baseName = snapshot.meta().name();
        String name = baseName;
        for (int n = 2; storage.exists(type, name); n++) {
            if (n > 999) throw new IOException("too many profiles named " + baseName);
            name = baseName + " (" + n + ")";
        }
        long now = System.currentTimeMillis();
        ConfigProfileMeta old = snapshot.meta();
        ConfigProfileMeta meta = new ConfigProfileMeta(ConfigProfileStorage.sanitizeFileName(name), name, type,
                old.author(), old.createdAt(), now, ConfigProfileBinaryCodec.VERSION, old.combatantVersion());
        ConfigProfileSnapshot saved = new ConfigProfileSnapshot(meta, snapshot.entries());
        storage.save(saved);
        return saved.meta();
    }

    /**
     * Copies the primary profile file without decoding or backup recovery.
     * Adds the {@code .cbcfg} extension if absent and replaces an existing destination.
     * @param type the profile category
     * @param idOrName the stored identity or name
     * @param destination the requested output path
     * @return the actual destination path including the extension
     * @throws IllegalArgumentException if destination is null
     * @throws IOException if the primary is not a regular file or copying fails
     */
    public Path exportProfileFile(ConfigProfileType type, String idOrName, Path destination) throws IOException {
        if (destination == null) throw new IllegalArgumentException("destination is null");
        Path source = storage.file(type, idOrName);
        if (!Files.isRegularFile(source)) throw new IOException("profile does not exist: " + idOrName);
        String fileName = destination.getFileName() == null ? "" : destination.getFileName().toString();
        Path target = fileName.toLowerCase(java.util.Locale.ROOT).endsWith(ConfigProfileStorage.EXTENSION)
                ? destination
                : destination.resolveSibling(fileName + ConfigProfileStorage.EXTENSION);
        Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        return target;
    }

    /**
     * Looks up a normalized profile identity in the storage listing, which may be cached.
     * Returns null when no listed metadata matches; this is not an existence reservation.
     */
    private ConfigProfileMeta find(ConfigProfileType type, String name) {
        String id = ConfigProfileStorage.sanitizeFileName(name);
        for (ConfigProfileMeta meta : storage.list(type)) {
            if (meta.getId().equals(id)) return meta;
        }
        return null;
    }
}

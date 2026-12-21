/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.profile;

/**
 * Metadata for a stored or in-memory configuration profile.
 *
 * <p>The profile type and ID identify a storage entry. A missing or blank ID is
 * derived from the supplied name; an explicitly supplied ID is retained as-is.
 * A blank name falls back to the ID. Timestamps are retained without range or
 * chronological validation. Copy operations do not write to storage.
 *
 * @param id the profile identity, or null or blank to derive it from {@code name}
 * @param name the display name, or null or blank to use the resolved ID
 * @param type the profile category; null defaults to {@link ConfigProfileType#MODULES}
 * @param author the recorded author; null or blank becomes {@code Unknown}
 * @param createdAt the creation time in milliseconds since the Unix epoch
 * @param updatedAt the last recorded update time in milliseconds since the Unix epoch
 * @param version the binary format revision; nonpositive values use the current codec revision
 * @param combatantVersion the recorded Combatant build version; null becomes empty, as for legacy files without a version trailer
 */
public record ConfigProfileMeta(
        String id,
        String name,
        ConfigProfileType type,
        String author,
        long createdAt,
        long updatedAt,
        int version,
        String combatantVersion
) {
    public ConfigProfileMeta {
        if (id == null || id.isBlank()) id = ConfigProfileStorage.sanitizeFileName(name);
        if (name == null || name.isBlank()) name = id;
        if (type == null) type = ConfigProfileType.MODULES;
        if (author == null || author.isBlank()) author = "Unknown";
        if (version <= 0) version = ConfigProfileBinaryCodec.VERSION;
        if (combatantVersion == null) combatantVersion = "";
    }

    /**
     * Creates metadata without a recorded Combatant build version.
     * @param id the profile identity, or null or blank to derive it from the name
     * @param name the display name
     * @param type the profile category
     * @param author the recorded author
     * @param createdAt creation time in epoch milliseconds
     * @param updatedAt update time in epoch milliseconds
     * @param version the binary format revision
     */
    public ConfigProfileMeta(String id, String name, ConfigProfileType type, String author,
                             long createdAt, long updatedAt, int version) {
        this(id, name, type, author, createdAt, updatedAt, version, "");
    }

    /**
     * Returns metadata with a replacement update timestamp, preserving the identity and creation time.
     * @param timestamp the update time in epoch milliseconds
     * @return the new metadata
     */
    public ConfigProfileMeta withUpdatedAt(long timestamp) {
        return new ConfigProfileMeta(id, name, type, author, createdAt, timestamp, version, combatantVersion);
    }

    /**
     * Replaces the recorded writer version without changing the binary format revision.
     * @param nextCombatantVersion the Combatant version, or null to clear it
     * @return the new metadata
     */
    public ConfigProfileMeta withCombatantVersion(String nextCombatantVersion) {
        return new ConfigProfileMeta(id, name, type, author, createdAt, updatedAt, version, nextCombatantVersion);
    }

    public String getId() {
        return id;
    }

    /**
     * Derives a new storage identity from the supplied name and replaces the update time.
     * This operation neither checks for identity collisions nor renames a stored file.
     * @param nextName the proposed display name
     * @param timestamp the update time in epoch milliseconds
     * @return the new metadata with the original creation time, author and format revision
     */
    public ConfigProfileMeta withName(String nextName, long timestamp) {
        String nextId = ConfigProfileStorage.sanitizeFileName(nextName);
        return new ConfigProfileMeta(nextId, nextName, type, author, createdAt, timestamp, version, combatantVersion);
    }
}

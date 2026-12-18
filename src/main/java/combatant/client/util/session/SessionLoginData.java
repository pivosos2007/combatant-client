/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.session;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Session identity and credentials supplied to the session replacement service.
 *
 * <p>Construction normalizes absent values but does not authenticate the profile or verify the token.
 * The token remains accessible through the record accessor and must not be included in diagnostic output.
 *
 * @param name profile name; null becomes empty and surrounding whitespace is removed with {@link String#trim()}
 * @param uuid profile identifier; null selects the deterministic offline identifier for the normalized name
 * @param accessToken credential passed to the replacement service; null becomes empty, other values are preserved
 * @param online whether to select the online session service, not proof of successful authentication
 */
public record SessionLoginData(String name, UUID uuid, String accessToken, boolean online) {

    public SessionLoginData {
        name = name == null ? "" : name.trim();
        uuid = uuid == null ? offlineUuid(name) : uuid;
        accessToken = accessToken == null ? "" : accessToken;
    }

    /**
     * Creates an offline identity with the local offline token marker.
     * @param name profile name, normalized as in the canonical constructor
     * @return session data with a name-derived UUID and the online flag disabled
     */
    public static SessionLoginData offline(String name) {
        return new SessionLoginData(name, null, "combatant:offline", false);
    }

    /**
     * Derives the offline profile UUID from the UTF-8 bytes of the offline-player prefix and normalized name.
     * @param name case-sensitive profile name; null is treated as empty and {@link String#trim()} is applied
     * @return deterministic name-based UUID, independent of any authentication service
     */
    public static UUID offlineUuid(String name) {
        String cleanName = name == null ? "" : name.trim();
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + cleanName).getBytes(StandardCharsets.UTF_8));
    }

    /** Returns the diagnostic identity with the access token replaced by a fixed marker. */
    @Override
    public String toString() {
        return "SessionLoginData{" +
                "name='" + name + '\'' +
                ", uuid=" + uuid +
                ", token=[TOKEN]" +
                ", online=" + online +
                '}';
    }
}

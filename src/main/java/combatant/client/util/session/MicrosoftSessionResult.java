/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.session;

import java.util.UUID;

/**
 * Profile identity and credentials returned by the Microsoft session flow.
 *
 * <p>This record is a transport value, not a token validator. Both credentials remain accessible through
 * their accessors; the diagnostic string masks them but other forms of serialization may expose them.
 *
 * @param name profile name; null becomes empty and surrounding whitespace is removed with {@link String#trim()}
 * @param uuid profile identifier, which may be null
 * @param accessToken access credential; null becomes empty, otherwise preserved verbatim
 * @param refreshToken refresh credential; null becomes empty, otherwise preserved verbatim
 */
public record MicrosoftSessionResult(String name, UUID uuid, String accessToken, String refreshToken) {

    public MicrosoftSessionResult {
        name = name == null ? "" : name.trim();
        accessToken = accessToken == null ? "" : accessToken;
        refreshToken = refreshToken == null ? "" : refreshToken;
    }

    /**
     * Converts the profile to the session replacement input without carrying the refresh token.
     * @return online session data; a missing UUID is resolved by the offline UUID rule of {@link SessionLoginData}
     */
    public SessionLoginData toLoginData() {
        return new SessionLoginData(name, uuid, accessToken, true);
    }

    /** Returns the diagnostic identity with both credentials replaced by fixed markers. */
    @Override
    public String toString() {
        return "MicrosoftSessionResult{" +
                "name='" + name + '\'' +
                ", uuid=" + uuid +
                ", accessToken=[TOKEN]" +
                ", refreshToken=[TOKEN]" +
                '}';
    }
}

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.session;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SessionLoginDataTest {
    @Test
    void offlineFactoryUsesCanonicalNameAndIdentityRules() {
        for (String name : new String[]{null, "", "  Player  ", "player", "\tÅlex\n"}) {
            String normalized = name == null ? "" : name.trim();
            UUID expected = UUID.nameUUIDFromBytes(("OfflinePlayer:" + normalized).getBytes(StandardCharsets.UTF_8));
            SessionLoginData data = SessionLoginData.offline(name);
            assertEquals(normalized, data.name());
            assertEquals(expected, data.uuid());
            assertEquals(new SessionLoginData(name, null, "combatant:offline", false), data);
            assertEquals("combatant:offline", data.accessToken());
            assertFalse(data.online());
        }
        assertNotEquals(SessionLoginData.offline("Player").uuid(), SessionLoginData.offline("player").uuid());
    }

    @Test
    void microsoftConversionPreservesIdentityAndDoesNotExposeTokensInDiagnosticStrings() {
        UUID uuid = UUID.fromString("12345678-1234-1234-1234-123456789abc");
        MicrosoftSessionResult result = new MicrosoftSessionResult(" Player ", uuid, "access-secret", "refresh-secret");
        SessionLoginData data = result.toLoginData();
        assertEquals("Player", data.name());
        assertEquals(uuid, data.uuid());
        assertEquals("access-secret", data.accessToken());
        assertTrue(data.online());
        assertFalse(result.toString().contains("access-secret"));
        assertFalse(result.toString().contains("refresh-secret"));
        assertFalse(data.toString().contains("access-secret"));
    }
}

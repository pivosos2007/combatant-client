/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.proxy;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProxyEntryTest {

    @Test
    void extractsHostAndPortFromTheSameNormalizedText() {
        // Gson assigns fields directly, bypassing the constructor's string normalization.
        ProxyEntry entry = new Gson().fromJson("{\"address\":\"  [::1]:1080  \"}", ProxyEntry.class);
        assertTrue(entry.isConfigured());
        assertEquals("::1", entry.host());
        assertEquals(1080, entry.port());
        assertEquals("  [::1]:1080  ", entry.ipPort());
        entry.normalize();
        assertEquals("[::1]:1080", entry.ipPort());
        assertEquals("::1", entry.host());
        assertEquals(1080, entry.port());
    }

    @Test
    void preservesPortSyntaxAndRange() {
        for (String value : new String[]{"host:1", "host:65535", "host: +1080", "[::1]:1080", "::1:1080"}) {
            ProxyEntry entry = new ProxyEntry(ProxyType.SOCKS5, value, null, null);
            assertTrue(entry.isConfigured(), value);
            assertTrue(entry.port() > 0, value);
        }
        for (String value : new String[]{"host", "host:", "host:0", "host:-1", "host:65536", "host:2147483648", "host:x", "[::1] :1080"}) {
            ProxyEntry entry = new ProxyEntry(ProxyType.SOCKS5, value, null, null);
            assertFalse(entry.isConfigured(), value);
            assertEquals(0, entry.port(), value);
        }
    }

    @Test
    void componentExtractionDoesNotRequireTheOtherComponentToBeValid() {
        ProxyEntry entry = new ProxyEntry(ProxyType.SOCKS5, "host:bad", null, null);
        assertEquals("host", entry.host());
        assertEquals(0, entry.port());
        entry.ipPort(":1080");
        assertEquals("", entry.host());
        assertEquals(1080, entry.port());
        assertFalse(entry.isConfigured());
    }
}

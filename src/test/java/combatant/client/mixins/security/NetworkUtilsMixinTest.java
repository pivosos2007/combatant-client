/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins.security;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.ProtocolException;
import java.net.URI;
import java.net.URL;

import static org.junit.jupiter.api.Assertions.*;

final class NetworkUtilsMixinTest {

    @Test
    void resolveAndValidateRedirectAllowsHttpAndHttpsAndRelativePaths() throws IOException {
        URL base = URI.create("https://cdn.example.com/packs/v1/pack.zip").toURL();

        assertEquals("https://other.example.org/new.zip",
                NetworkUtilsMixin.resolveAndValidateRedirect(base, "https://other.example.org/new.zip").toString());
        assertEquals("http://cdn.example.com/root-pack.zip",
                NetworkUtilsMixin.resolveAndValidateRedirect(base, "HTTP://cdn.example.com/root-pack.zip").toString()
                        .toLowerCase(java.util.Locale.ROOT));
        assertEquals("https://cdn.example.com/pack.zip",
                NetworkUtilsMixin.resolveAndValidateRedirect(base, "/pack.zip").toString());
        assertEquals("https://cdn.example.com/packs/other.zip",
                NetworkUtilsMixin.resolveAndValidateRedirect(base, "../other.zip").toString());
    }

    @Test
    void resolveAndValidateRedirectRejectsNonHttpSchemesBlankAndMalformedLocations() throws IOException {
        URL base = URI.create("https://cdn.example.com/packs/v1/pack.zip").toURL();

        assertThrows(ProtocolException.class,
                () -> NetworkUtilsMixin.resolveAndValidateRedirect(base, "file:///etc/passwd"));
        assertThrows(ProtocolException.class,
                () -> NetworkUtilsMixin.resolveAndValidateRedirect(base, "ftp://example.com/a.zip"));
        assertThrows(ProtocolException.class,
                () -> NetworkUtilsMixin.resolveAndValidateRedirect(base, "jar:http://example.com/a.jar!/x"));
        assertThrows(ProtocolException.class,
                () -> NetworkUtilsMixin.resolveAndValidateRedirect(base, null));
        assertThrows(ProtocolException.class,
                () -> NetworkUtilsMixin.resolveAndValidateRedirect(base, "   "));
        assertThrows(ProtocolException.class,
                () -> NetworkUtilsMixin.resolveAndValidateRedirect(base, "http://[::1"));
        assertThrows(ProtocolException.class,
                () -> NetworkUtilsMixin.resolveAndValidateRedirect(null, "https://example.com/a.zip"));
    }
}

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins.security;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.ProtocolException;
import java.net.URI;
import java.net.URL;

import static org.junit.jupiter.api.Assertions.*;

final class NetworkUtilsMixinTest {

    private static URL resolveAndValidateRedirect(URL base, String location) throws IOException {
        try {
            Method method = NetworkUtilsMixin.class.getDeclaredMethod("resolveAndValidateRedirect", URL.class, String.class);
            method.setAccessible(true);
            return (URL) method.invoke(null, base, location);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof IOException io) throw io;
            if (cause instanceof RuntimeException rt) throw rt;
            throw new AssertionError("Unexpected checked exception", cause);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Failed to invoke NetworkUtilsMixin.resolveAndValidateRedirect", e);
        }
    }

    @Test
    void resolveAndValidateRedirectAllowsHttpAndHttpsAndRelativePaths() throws IOException {
        URL base = URI.create("https://cdn.example.com/packs/v1/pack.zip").toURL();

        assertEquals("https://other.example.org/new.zip",
                resolveAndValidateRedirect(base, "https://other.example.org/new.zip").toString());
        assertEquals("http://cdn.example.com/root-pack.zip",
                resolveAndValidateRedirect(base, "HTTP://cdn.example.com/root-pack.zip").toString()
                        .toLowerCase(java.util.Locale.ROOT));
        assertEquals("https://cdn.example.com/pack.zip",
                resolveAndValidateRedirect(base, "/pack.zip").toString());
        assertEquals("https://cdn.example.com/packs/other.zip",
                resolveAndValidateRedirect(base, "../other.zip").toString());
    }

    @Test
    void resolveAndValidateRedirectRejectsNonHttpSchemesBlankAndMalformedLocations() throws IOException {
        URL base = URI.create("https://cdn.example.com/packs/v1/pack.zip").toURL();

        assertThrows(ProtocolException.class,
                () -> resolveAndValidateRedirect(base, "file:///etc/passwd"));
        assertThrows(ProtocolException.class,
                () -> resolveAndValidateRedirect(base, "ftp://example.com/a.zip"));
        assertThrows(ProtocolException.class,
                () -> resolveAndValidateRedirect(base, "jar:http://example.com/a.jar!/x"));
        assertThrows(ProtocolException.class,
                () -> resolveAndValidateRedirect(base, null));
        assertThrows(ProtocolException.class,
                () -> resolveAndValidateRedirect(base, "   "));
        assertThrows(ProtocolException.class,
                () -> resolveAndValidateRedirect(base, "http://[::1"));
        assertThrows(ProtocolException.class,
                () -> resolveAndValidateRedirect(null, "https://example.com/a.zip"));
    }
}

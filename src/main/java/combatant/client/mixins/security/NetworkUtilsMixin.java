/*
 * This file is part of the Combatant Client distribution.
 * Combatant modifications copyright (c) 2026 pivosos2007.
 *
 * Portions of this file are based on ExploitPreventer.
 * Original work copyright (c) 2025 Niklas S.
 *
 * Original portions remain under the MIT License.
 * Combatant modifications are licensed under GPLv3.
 * See THIRD_PARTY_NOTICES.md for details.
 */

/*
 * Portions of this file adapt protection logic from ExploitPreventer.
 * Original work copyright (c) 2025 Niklas S.
 * Licensed under MIT; see THIRD_PARTY_NOTICES.md.
 */
package combatant.client.mixins.security;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import net.minecraft.util.HttpUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import combatant.client.features.security.BackdoorProtection;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.ProtocolException;
import java.net.Proxy;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLConnection;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

@Mixin(HttpUtil.class)
public abstract class NetworkUtilsMixin {

    @ModifyVariable(method = "downloadFile", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private static Path combatant$backdoor$isolatePackCache(Path original) {
        return BackdoorProtection.isolatePackCachePath(original);
    }

    @WrapOperation(method = "downloadFile", at = @At(value = "INVOKE", target = "Ljava/net/HttpURLConnection;getInputStream()Ljava/io/InputStream;"))
    private static InputStream combatant$backdoor$guardLocalRedirects(
            HttpURLConnection connection,
            Operation<InputStream> original,
            @Local(argsOnly = true) Map<String, String> headers,
            @Local(argsOnly = true) Proxy proxy,
            @Local LocalRef<HttpURLConnection> httpURLConnection
    ) throws IOException {
        HttpURLConnection current = connection;
        int connectTimeout = current.getConnectTimeout();
        int readTimeout = current.getReadTimeout();
        BackdoorProtection.assertRemoteUrlAllowed(current.getURL());
        current.setInstanceFollowRedirects(false);

        int redirects = 0;
        int status = current.getResponseCode();
        while (isRedirect(status, current.getHeaderField("Location"))) {
            if (++redirects > 20) {
                current.disconnect();
                throw new ProtocolException("Too many redirects while downloading resource pack");
            }

            URL next;
            try {
                next = resolveAndValidateRedirect(current.getURL(), current.getHeaderField("Location"));
                BackdoorProtection.assertRemoteUrlAllowed(next);
            } catch (IOException | RuntimeException ex) {
                current.disconnect();
                throw ex;
            }

            current.disconnect();
            URLConnection opened = proxy != null ? next.openConnection(proxy) : next.openConnection();
            if (!(opened instanceof HttpURLConnection nextConn)) {
                throw new ProtocolException("Redirect did not open an HTTP connection: " + next.getProtocol());
            }
            current = nextConn;
            current.setConnectTimeout(connectTimeout);
            current.setReadTimeout(readTimeout);
            current.setInstanceFollowRedirects(false);
            if (headers != null) {
                headers.forEach(current::setRequestProperty);
            }
            status = current.getResponseCode();
        }

        httpURLConnection.set(current);
        return original.call(current);
    }

    private static boolean isRedirect(int status, String location) {
        if (location == null || location.isBlank()) return false;
        return status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
    }

    @Unique
    private static URL resolveAndValidateRedirect(URL base, String location) throws IOException {
        if (base == null) {
            throw new ProtocolException("Missing base URL for redirect");
        }
        if (location == null || location.isBlank()) {
            throw new ProtocolException("Redirect response without Location header");
        }
        URL resolved;
        try {
            resolved = base.toURI().resolve(location.trim()).toURL();
        } catch (URISyntaxException | IllegalArgumentException | MalformedURLException ex) {
            ProtocolException protocolException = new ProtocolException("Invalid redirect URL: " + location);
            protocolException.initCause(ex);
            throw protocolException;
        }
        String protocol = resolved.getProtocol();
        if (protocol == null) {
            throw new ProtocolException("Redirect URL missing protocol");
        }
        String lowerProtocol = protocol.toLowerCase(Locale.ROOT);
        if (!"http".equals(lowerProtocol) && !"https".equals(lowerProtocol)) {
            throw new ProtocolException("Unsupported redirect protocol: " + protocol);
        }
        return resolved;
    }
}

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.proxy;

import com.google.gson.annotations.SerializedName;

/** SOCKS protocol selector with stable serialized names for the proxy configuration. */
public enum ProxyType {
    @SerializedName("SOCKS4")
    SOCKS4,

    @SerializedName("SOCKS5")
    SOCKS5;

    /**
     * Selects the default protocol when a value is absent.
     * @param type configured protocol, possibly null
     * @return the configured protocol, or SOCKS5 for null
     */
    public static ProxyType safe(ProxyType type) {
        return type == null ? SOCKS5 : type;
    }
}

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.proxy;

import java.net.InetSocketAddress;
import java.util.Locale;
import java.util.Objects;

/**
 * Mutable SOCKS endpoint and authentication data, independent of the connection lifecycle.
 *
 * <p>Constructors and mutators trim strings with {@link String#trim()} and replace null
 * strings with empty strings. The protocol defaults to SOCKS5. Deserializers that assign
 * fields directly must call {@link #normalize()} before using the entry. Syntax checks do
 * not establish reachability, DNS validity, or successful authentication.</p>
 *
 * <p>Instances are not synchronized. Use {@link #copy()} for an independent mutable snapshot;
 * do not mutate an entry while it is a key in a hash-based collection. Credentials are stored
 * as ordinary strings; this type does not encrypt or erase them.</p>
 */
public final class ProxyEntry {

    private String address = "";
    private ProxyType type = ProxyType.SOCKS5;
    private String username = "";
    private String password = "";

    public ProxyEntry() {
    }

    /**
     * Creates an entry without connecting or validating the endpoint.
     * @param type protocol, or null for SOCKS5
     * @param ipPort endpoint text including its port, or null for an empty address
     * @param username authentication name, or null for an empty name
     * @param password authentication password, or null for an empty password
     */
    public ProxyEntry(ProxyType type, String ipPort, String username, String password) {
        this.type = ProxyType.safe(type);
        this.address = clean(ipPort);
        this.username = clean(username);
        this.password = clean(password);
    }

    /**
     * Creates an entry using a boolean protocol selector without checking the endpoint.
     * @param socks4 true for SOCKS4, false for SOCKS5
     * @param ipPort endpoint text including its port, or null for an empty address
     * @param username authentication name, or null for an empty name
     * @param password authentication password, or null for an empty password
     */
    public ProxyEntry(boolean socks4, String ipPort, String username, String password) {
        this(socks4 ? ProxyType.SOCKS4 : ProxyType.SOCKS5, ipPort, username, password);
    }

    /** Creates an unauthenticated SOCKS5 entry; see {@link #socks5(String, int, String, String)}. */
    public static ProxyEntry socks5(String host, int port) {
        return new ProxyEntry(ProxyType.SOCKS5, join(host, port), "", "");
    }

    /**
     * Creates a SOCKS5 entry, adding brackets around colon-containing hosts if needed.
     * @param host host name or address, without the port
     * @param port port to store; the factory does not validate its range
     * @param username authentication name, or null for an empty name
     * @param password authentication password, or null for an empty password
     * @return a new mutable entry
     */
    public static ProxyEntry socks5(String host, int port, String username, String password) {
        return new ProxyEntry(ProxyType.SOCKS5, join(host, port), username, password);
    }

    /** Creates a SOCKS4 entry with no username; see {@link #socks4(String, int, String)}. */
    public static ProxyEntry socks4(String host, int port) {
        return new ProxyEntry(ProxyType.SOCKS4, join(host, port), "", "");
    }

    /**
     * Creates a SOCKS4 entry, adding brackets around colon-containing hosts if needed.
     * @param host host name or address, without the port
     * @param port port to store; the factory does not validate its range
     * @param username authentication name, or null for an empty name
     * @return a new mutable entry with an empty password
     */
    public static ProxyEntry socks4(String host, int port, String username) {
        return new ProxyEntry(ProxyType.SOCKS4, join(host, port), username, "");
    }

    /** Returns a new unconfigured SOCKS5 entry with empty address and credentials. */
    public static ProxyEntry empty() {
        return new ProxyEntry();
    }

    /** Returns an independent mutable entry with normalized values, including credentials. */
    public ProxyEntry copy() {
        return new ProxyEntry(type, address, username, password);
    }

    /**
     * Returns whether the stored address passes {@link #isValidIpPort(String)}.
     * This is a syntactic admission check, not a connection or authentication check.
     */
    public boolean isConfigured() {
        return isValidIpPort(address);
    }

    public String ipPort() {
        return address == null ? "" : address;
    }

    public void ipPort(String ipPort) {
        this.address = clean(ipPort);
    }

    public ProxyType type() {
        return ProxyType.safe(type);
    }

    public void type(ProxyType type) {
        this.type = ProxyType.safe(type);
    }

    public String username() {
        return username == null ? "" : username;
    }

    public void username(String username) {
        this.username = clean(username);
    }

    public String password() {
        return password == null ? "" : password;
    }

    public void password(String password) {
        this.password = clean(password);
    }

    public boolean hasUsername() {
        return !username().isBlank();
    }

    public boolean hasPassword() {
        return !password().isBlank();
    }

    /** Returns true if either credential is non-blank, independently of protocol. */
    public boolean hasCredentials() {
        return hasUsername() || hasPassword();
    }

    /**
     * Extracts the host from the endpoint text without resolving it.
     * @return the host with enclosing brackets removed, or an empty string if no separator is recognized
     */
    public String host() {
        String value = clean(address);
        int separator = findPortSeparator(value);
        if (separator < 0) return "";
        String host = value.substring(0, separator).trim();
        if (host.startsWith("[") && host.endsWith("]")) {
            host = host.substring(1, host.length() - 1);
        }
        return host;
    }

    /**
     * Extracts the numeric port independently of host validity.
     * @return a port from 1 through 65535, or zero for a missing, invalid or zero port
     */
    public int port() {
        String value = clean(address);
        return parsePort(value, findPortSeparator(value));
    }

    /**
     * Constructs the endpoint used to connect to the proxy; this may perform host resolution.
     * @return a new socket address, potentially unresolved if the host cannot be resolved
     * @throws IllegalStateException if the extracted host is blank or the port is zero
     */
    public InetSocketAddress socketAddress() {
        String host = host();
        int port = port();
        if (host.isBlank() || port <= 0) {
            throw new IllegalStateException("Proxy entry is not configured: " + ipPort());
        }
        return new InetSocketAddress(host, port);
    }

    /**
     * Checks for a non-blank textual host before the separator and a port in 1 through 65535.
     * A bracketed address requires a colon immediately after its first closing bracket;
     * otherwise the last colon is the separator. This does not validate the host syntax,
     * including the contents of brackets; an empty bracketed host can pass this check
     * but fail {@link #socketAddress()}.
     * @param ipPort endpoint text, with surrounding ASCII whitespace permitted; null is invalid
     * @return true if the textual host and port pass these checks
     */
    public static boolean isValidIpPort(String ipPort) {
        String value = clean(ipPort);
        int separator = findPortSeparator(value);
        if (separator <= 0 || separator + 1 >= value.length()) return false;
        return !value.substring(0, separator).trim().isBlank() && parsePort(value, separator) > 0;
    }

    /** Returns the separator index in the supplied, already trimmed input, or -1 if absent. */
    private static int findPortSeparator(String value) {
        if (value.startsWith("[")) {
            int endBracket = value.indexOf(']');
            if (endBracket < 0) return -1;
            return endBracket + 1 < value.length() && value.charAt(endBracket + 1) == ':' ? endBracket + 1 : -1;
        }
        return value.lastIndexOf(':');
    }

    /** Returns the positive port or zero; separator must refer to the supplied string. */
    private static int parsePort(String value, int separator) {
        if (separator < 0 || separator + 1 >= value.length()) return 0;
        try {
            int port = Integer.parseInt(value.substring(separator + 1).trim());
            return port >= 1 && port <= 0xFFFF ? port : 0;
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static String join(String host, int port) {
        String cleanHost = clean(host);
        if (cleanHost.contains(":") && !cleanHost.startsWith("[")) {
            cleanHost = '[' + cleanHost + ']';
        }
        return cleanHost + ':' + port;
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }

    /**
     * Restores the constructor's null and trimming rules after direct field deserialization.
     * Does not validate the host, port or credentials.
     */
    public void normalize() {
        address = clean(address);
        type = ProxyType.safe(type);
        username = clean(username);
        password = clean(password);
    }

    /** Returns protocol and endpoint text, omitting the separate username and password fields. */
    @Override
    public String toString() {
        return type().name().toLowerCase(Locale.ROOT) + "://" + ipPort();
    }

    /** Compares the exposed protocol, address and both credentials; no endpoint resolution is performed. */
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ProxyEntry that)) return false;
        return Objects.equals(ipPort(), that.ipPort())
                && type() == that.type()
                && Objects.equals(username(), that.username())
                && Objects.equals(password(), that.password());
    }

    @Override
    public int hashCode() {
        return Objects.hash(ipPort(), type(), username(), password());
    }
}

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.profile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

/**
 * Encodes configuration snapshots as text for transfer without applying them to live settings.
 *
 * <p>The format consists of a kind and revision prefix followed by the URL-safe Base64
 * encoding of the {@code .cbcfg} bytes produced by {@link ConfigProfileBinaryCodec}.
 * The encoder omits Base64 padding. The decoder additionally checks the entry count
 * and, for module codes, the snapshot category. The prefix is not an authentication
 * mechanism and the payload is not encrypted.
 */
public final class ConfigShareCodec {
    /** Prefix for full-profile codes in text format revision 1. */
    public static final String PROFILE_PREFIX = "CBCFG1:";
    /** Prefix for single-module codes in text format revision 1. */
    public static final String MODULE_PREFIX = "CBMOD1:";
    /** Maximum UTF-16 code-unit count after outer stripping, before internal whitespace removal. */
    private static final int MAX_CODE_CHARS = 2 * 1024 * 1024;
    private static final String FAMILY_PROFILE = "CBCFG";
    private static final String FAMILY_MODULE = "CBMOD";

    /** The kind indicated by the accepted text prefix, independent of the binary format revision. */
    public enum Kind {PROFILE, MODULE}

    /** Classification of a rejected text code. */
    public enum Failure {
        /** Missing, oversized or unrecognized text, including a nonnumeric revision. */
        NOT_A_CODE,
        /** A recognized family with a numeric revision other than the literal {@code 1}. */
        UNSUPPORTED_VERSION,
        /** Empty or undecodable body, binary decode failure or invalid module snapshot shape. */
        CORRUPT,
        /** The binary snapshot contains no entries. */
        EMPTY
    }

    /** Checked decode rejection carrying the failure classification and any underlying codec exception. */
    public static final class ShareCodeException extends Exception {
        private final Failure failure;

        ShareCodeException(Failure failure, Throwable cause) {
            super(failure.name(), cause);
            this.failure = failure;
        }

        public Failure failure() {
            return failure;
        }
    }

    /**
     * The accepted code kind and decoded snapshot, before any storage or application step.
     * @param kind the kind identified by the prefix
     * @param snapshot the decoded profile data
     */
    public record Decoded(Kind kind, ConfigProfileSnapshot snapshot) {
    }

    private final ConfigProfileBinaryCodec codec = new ConfigProfileBinaryCodec();

    /**
     * Encodes a snapshot with the full-profile prefix. No nonempty-entry or text-length
     * check is performed here; the decoder may reject the result.
     * @param snapshot the profile data to serialize
     * @return the revision-1 profile share code
     * @throws IOException if binary serialization fails
     */
    public String encodeProfile(ConfigProfileSnapshot snapshot) throws IOException {
        return PROFILE_PREFIX + body(snapshot);
    }

    /**
     * Encodes one module entry in a modules snapshot with a derived ID, the current
     * wall-clock time for both timestamps and the current build version if available.
     * @param entry the module entry to serialize
     * @param author the recorded author; null or blank becomes {@code Unknown}
     * @return the revision-1 module share code
     * @throws IOException if binary serialization fails
     */
    public String encodeModule(ConfigProfileEntry entry, String author) throws IOException {
        long now = System.currentTimeMillis();
        ConfigProfileMeta meta = new ConfigProfileMeta(
                ConfigProfileStorage.sanitizeFileName(entry.displayName()),
                entry.displayName(),
                ConfigProfileType.MODULES,
                author,
                now,
                now,
                ConfigProfileBinaryCodec.VERSION,
                currentVersion()
        );
        return MODULE_PREFIX + body(new ConfigProfileSnapshot(meta, List.of(entry)));
    }

    /**
     * Parses a share code without importing or applying its settings. Prefix matching
     * is case-insensitive; the Base64 body remains case-sensitive. Whitespace is
     * removed before prefix and body parsing, subject to the input length limit.
     * @param text the pasted text; null is rejected as not a code
     * @return the decoded nonempty snapshot and prefix kind; a module code contains exactly one modules entry
     * @throws ShareCodeException if the text, revision, payload or snapshot shape is rejected
     */
    public Decoded decode(String text) throws ShareCodeException {
        String code = clean(text);
        int colon = code.indexOf(':');
        if (colon <= 0 || colon > 12) throw new ShareCodeException(Failure.NOT_A_CODE, null);
        String family = code.substring(0, colon).toUpperCase(Locale.ROOT);
        String body = code.substring(colon + 1);

        Kind kind;
        if (family.startsWith(FAMILY_PROFILE)) {
            kind = Kind.PROFILE;
            requireRevision(family, FAMILY_PROFILE);
        } else if (family.startsWith(FAMILY_MODULE)) {
            kind = Kind.MODULE;
            requireRevision(family, FAMILY_MODULE);
        } else {
            throw new ShareCodeException(Failure.NOT_A_CODE, null);
        }
        if (body.isEmpty()) throw new ShareCodeException(Failure.CORRUPT, null);

        ConfigProfileSnapshot snapshot;
        try {
            snapshot = codec.read(Base64.getUrlDecoder().decode(body));
        } catch (IOException | RuntimeException e) {
            throw new ShareCodeException(Failure.CORRUPT, e);
        }
        if (snapshot.entries().isEmpty()) throw new ShareCodeException(Failure.EMPTY, null);
        if (kind == Kind.MODULE) {
            if (snapshot.meta().type() != ConfigProfileType.MODULES || snapshot.entries().size() != 1) {
                throw new ShareCodeException(Failure.CORRUPT, null);
            }
        }
        return new Decoded(kind, snapshot);
    }

    /**
     * Checks for a recognized family prefix after text cleanup, without validating
     * the revision, delimiter, payload or snapshot.
     * @param text the candidate text, possibly null
     * @return true if the cleaned text starts with either family name, ignoring case
     */
    public static boolean looksLikeCode(String text) {
        String code = clean(text);
        return code.regionMatches(true, 0, FAMILY_PROFILE, 0, FAMILY_PROFILE.length())
                || code.regionMatches(true, 0, FAMILY_MODULE, 0, FAMILY_MODULE.length());
    }

    /**
     * Requires the literal revision {@code 1} after a recognized family name.
     * @throws ShareCodeException for an unsupported numeric revision or malformed suffix
     */
    private static void requireRevision(String family, String base) throws ShareCodeException {
        String revision = family.substring(base.length());
        if (!revision.equals("1")) {
            boolean digits = !revision.isEmpty() && revision.chars().allMatch(Character::isDigit);
            throw new ShareCodeException(digits ? Failure.UNSUPPORTED_VERSION : Failure.NOT_A_CODE, null);
        }
    }

    private String body(ConfigProfileSnapshot snapshot) throws IOException {
        return new String(Base64.getUrlEncoder().withoutPadding().encode(codec.write(snapshot)), StandardCharsets.US_ASCII);
    }

    /**
     * Removes whitespace after stripping outer whitespace and checking the stripped length.
     * @return cleaned text, or an empty string for null or over-limit input
     */
    private static String clean(String text) {
        if (text == null) return "";
        String trimmed = text.strip();
        if (trimmed.length() > MAX_CODE_CHARS) return "";
        StringBuilder out = new StringBuilder(trimmed.length());
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (!Character.isWhitespace(c)) out.append(c);
        }
        return out.toString();
    }

    /** Returns the running build version, or an empty string if version lookup throws. */
    private static String currentVersion() {
        try {
            return combatant.client.runtime.CombatantBuild.version();
        } catch (Throwable t) {
            return "";
        }
    }
}

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.i18n;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LanguageBundleIntegrityTest {
    private static final List<String> LANGUAGES = List.of("en_us", "ru_ru");
    private static final Path BUNDLE_DIRECTORY = Path.of("src", "main", "resources", "assets", "combatant", "lang");

    /** Double-encoded UTF-8 punctuation and symbols previously found in translation values. */
    private static final Pattern MOJIBAKE = Pattern.compile(
            "\\x{0432}\\x{0402}" // UTF-8 punctuation decoded as CP1251 (em dash, quote, ellipsis prefix)
                    + "|\\x{0412}[\\x{00B7}\\x{00B1}\\x{00B0}\\x{00AB}\\x{00BB}]" // CP1251-mangled two-byte symbols
                    + "|\\x{00D0}[\\x{0080}-\\x{00BF}]|\\x{00D1}[\\x{0080}-\\x{00BF}]|\\x{00C3}[\\x{0080}-\\x{00BF}]" // UTF-8 Cyrillic decoded as Latin-1/CP1252
                    + "|\\x{FFFD}" // replacement character from failed decoding
    );

    /** Matches printf-style placeholders: %s, %d, %1$s, %02d, %.2f, %%, %n and similar. */
    private static final Pattern PLACEHOLDER = Pattern.compile(
            "%(?:(\\d+)\\$)?([-#+ 0,(<]*)(\\d+)?(\\.\\d+)?([a-zA-Z%])"
    );

    @Test
    void bundlesAreStrictUtf8JsonWithoutBom() throws IOException {
        for (String language : LANGUAGES) {
            Bundle bundle = readBundle(language);
            assertFalse(bundle.values().isEmpty(), language + " bundle must not be empty");
        }
    }

    @Test
    void bundlesHaveNoDuplicateKeys() throws IOException {
        for (String language : LANGUAGES) {
            Bundle bundle = readBundle(language);
            assertTrue(bundle.duplicates().isEmpty(),
                    () -> language + " contains duplicate keys: " + bundle.duplicates());
        }
    }

    @Test
    void enUsAndRuRuHaveIdenticalKeySets() throws IOException {
        Bundle en = readBundle("en_us");
        Bundle ru = readBundle("ru_ru");
        Set<String> onlyInEn = new TreeSet<>(en.values().keySet());
        onlyInEn.removeAll(ru.values().keySet());
        Set<String> onlyInRu = new TreeSet<>(ru.values().keySet());
        onlyInRu.removeAll(en.values().keySet());
        assertTrue(onlyInEn.isEmpty(), () -> "Keys missing from ru_ru: " + onlyInEn);
        assertTrue(onlyInRu.isEmpty(), () -> "Keys missing from en_us: " + onlyInRu);
    }

    @Test
    void bundlesContainNoMojibake() throws IOException {
        for (String language : LANGUAGES) {
            Bundle bundle = readBundle(language);
            List<String> corrupted = new ArrayList<>();
            for (Map.Entry<String, String> entry : bundle.values().entrySet()) {
                Matcher matcher = MOJIBAKE.matcher(entry.getValue());
                if (matcher.find()) {
                    corrupted.add(entry.getKey() + " [" + matcher.group() + "]: " + entry.getValue());
                }
            }
            assertTrue(corrupted.isEmpty(), () -> language + " contains mojibake: " + corrupted);
        }
    }

    @Test
    void placeholdersAreCompatibleBetweenLanguages() throws IOException {
        Bundle en = readBundle("en_us");
        Bundle ru = readBundle("ru_ru");
        List<String> mismatches = new ArrayList<>();
        for (Map.Entry<String, String> entry : en.values().entrySet()) {
            String ruValue = ru.values().get(entry.getKey());
            if (ruValue == null) continue;
            String enSignature = placeholderSignature(entry.getValue());
            String ruSignature = placeholderSignature(ruValue);
            if (!enSignature.equals(ruSignature)) {
                mismatches.add(entry.getKey() + " en=" + enSignature + " ru=" + ruSignature);
            }
        }
        assertTrue(mismatches.isEmpty(), () -> "Incompatible placeholders: " + mismatches);
    }

    @Test
    void placeholderSignatureNormalizesPositionalAndOrdinaryIndexes() {
        assertEquals(placeholderSignature("Loaded %s on %s."), placeholderSignature("%2$s: %1$s"));
        assertEquals(placeholderSignature("Build %s%%"), placeholderSignature("%1$s%%"));
        assertNotEquals(placeholderSignature("Loaded %s on %s."), placeholderSignature("Loaded %1$s."));
        assertNotEquals(placeholderSignature("%s %s"), placeholderSignature("%1$s %1$s"));
    }

    /**
     * Normalizes printf placeholders for cross-language comparison: sorted conversion types and
     * sorted argument indexes consumed. Ordinary placeholders consume indexes sequentially while
     * explicit positional indexes are used as written, so reordered translations compare equal.
     */
    static String placeholderSignature(String value) {
        Matcher matcher = PLACEHOLDER.matcher(value);
        List<Character> conversions = new ArrayList<>();
        List<Integer> arguments = new ArrayList<>();
        int nextOrdinaryIndex = 0;
        while (matcher.find()) {
            char conversion = matcher.group(5).charAt(0);
            conversions.add(conversion);
            if (conversion == '%' || conversion == 'n') continue;
            String explicitIndex = matcher.group(1);
            if (explicitIndex != null) {
                arguments.add(Integer.parseInt(explicitIndex));
            } else {
                nextOrdinaryIndex++;
                arguments.add(nextOrdinaryIndex);
            }
        }
        Collections.sort(conversions);
        Collections.sort(arguments);
        return conversions + "|" + arguments;
    }

    private static Bundle readBundle(String language) throws IOException {
        Path path = bundleDirectory().resolve(language + ".json");
        byte[] bytes = Files.readAllBytes(path);
        assertFalse(hasUtf8Bom(bytes), path + " must not start with a UTF-8 BOM");
        String raw = decodeStrictUtf8(path, bytes);
        JsonElement parsed = JsonParser.parseString(raw);
        assertTrue(parsed.isJsonObject(), path + " must contain a JSON object");

        Map<String, String> values = new LinkedHashMap<>();
        List<String> duplicates = new ArrayList<>();
        try (JsonReader reader = new JsonReader(new StringReader(raw))) {
            reader.beginObject();
            while (reader.hasNext()) {
                String key = reader.nextName();
                String value = reader.nextString();
                if (values.containsKey(key)) {
                    duplicates.add(key);
                } else {
                    values.put(key, value);
                }
            }
            reader.endObject();
        }
        return new Bundle(values, duplicates);
    }

    private static boolean hasUtf8Bom(byte[] bytes) {
        return bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xEF
                && (bytes[1] & 0xFF) == 0xBB
                && (bytes[2] & 0xFF) == 0xBF;
    }

    private static String decodeStrictUtf8(Path path, byte[] bytes) throws IOException {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException failure) {
            throw new IOException(path + " is not valid UTF-8", failure);
        }
    }

    private static Path bundleDirectory() {
        if (Files.isDirectory(BUNDLE_DIRECTORY)) return BUNDLE_DIRECTORY;
        Path current = Path.of("").toAbsolutePath();
        while (current != null) {
            Path candidate = current.resolve(BUNDLE_DIRECTORY);
            if (Files.isDirectory(candidate)) return candidate;
            current = current.getParent();
        }
        throw new IllegalStateException("Cannot locate language bundle directory: " + BUNDLE_DIRECTORY.toAbsolutePath());
    }

    private record Bundle(Map<String, String> values, List<String> duplicates) {
    }
}

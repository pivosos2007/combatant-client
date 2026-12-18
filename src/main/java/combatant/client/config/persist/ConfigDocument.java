/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.persist;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.marhali.json5.Json5;
import de.marhali.json5.Json5Element;
import de.marhali.json5.Json5Object;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * A snapshot of configuration data to encode and validate before persistence.
 *
 * <p>Object documents preserve unknown top-level values from the previous file when
 * both documents can be parsed as objects. Generated keys take precedence; retired
 * keys are not copied from the old object. Merging does not preserve formatting or
 * recursively merge fields of a generated value.
 */
public interface ConfigDocument {
    /**
     * Encodes the snapshot, optionally merging data from the previous document.
     * The standard file sink validates the result separately before writing it.
     *
     * @param existing current on-disk bytes, or {@code null} if absent or unreadable
     * @return encoded bytes to submit to the persistence sink
     */
    byte[] render(byte[] existing);

    /**
     * Checks whether the bytes are acceptable to this document's storage validator.
     *
     * @param bytes the candidate stored or encoded bytes
     * @return {@code true} if accepted; object documents check the parsed root type,
     *         whereas raw documents impose no validation
     */
    boolean isValid(byte[] bytes);

    /**
     * Creates a verbatim document with no storage validation or merge policy.
     *
     * @param bytes the input bytes, copied during construction
     * @return a document that returns a fresh copy of the snapshot on each render
     */
    static ConfigDocument raw(byte[] bytes) {
        byte[] snapshot = bytes.clone();
        return new ConfigDocument() {
            @Override
            public byte[] render(byte[] existing) {
                return snapshot.clone();
            }

            @Override
            public boolean isValid(byte[] stored) {
                return true;
            }
        };
    }

    /**
     * Creates a UTF-8 JSON object document from already encoded text.
     *
     * @param gson serializer used when old top-level values must be merged
     * @param generated the replacement JSON object text
     * @param droppedKeys retired keys to exclude from the old object; copied on construction
     * @return a document that retains the original generated text when no merge is needed
     */
    static ConfigDocument json(Gson gson, String generated, Set<String> droppedKeys) {
        return jsonEncoded(gson, () -> generated, droppedKeys);
    }

    /**
     * Creates a JSON object document whose encoding is deferred until rendering.
     *
     * @param gson serializer used to encode the snapshot and any merged object
     * @param snapshot the detached tree, transferred without copying; the caller must
     *                 not mutate it after transfer to the persistence lane
     * @param droppedKeys retired keys to exclude from the old object; copied on construction
     * @return a document that encodes the supplied tree on demand
     */
    static ConfigDocument json(Gson gson, JsonObject snapshot, Set<String> droppedKeys) {
        return jsonEncoded(gson, () -> gson.toJson(snapshot) + "\n", droppedKeys);
    }

    /** Captures the retired-key set while retaining the encoder for later rendering. */
    private static ConfigDocument jsonEncoded(Gson gson, Supplier<String> encoder, Set<String> droppedKeys) {
        Set<String> retired = Set.copyOf(droppedKeys);
        return new ConfigDocument() {
            @Override
            public byte[] render(byte[] existing) {
                String generated = encoder.get();
                String text = generated;
                JsonObject old = parseObject(existing);
                if (old != null) {
                    JsonObject merged = parseObject(generated.getBytes(StandardCharsets.UTF_8));
                    if (merged != null) {
                        boolean added = false;
                        for (Map.Entry<String, JsonElement> e : old.entrySet()) {
                            if (merged.has(e.getKey()) || retired.contains(e.getKey())) continue;
                            merged.add(e.getKey(), e.getValue());
                            added = true;
                        }
                        if (added) text = gson.toJson(merged) + "\n";
                    }
                }
                return text.getBytes(StandardCharsets.UTF_8);
            }

            @Override
            public boolean isValid(byte[] bytes) {
                return parseObject(bytes) != null;
            }
        };
    }

    /**
     * Creates a UTF-8 JSON5 object document with the top-level merge policy of
     * {@link #json(Gson, String, Set)}.
     *
     * @param json5 codec used to parse and re-encode merged objects
     * @param generated the replacement JSON5 object text
     * @param droppedKeys retired keys to exclude from the old object; copied on construction
     * @return a document whose render operation can throw {@link java.io.UncheckedIOException}
     *         if merged-object serialization fails
     */
    static ConfigDocument json5(Json5 json5, String generated, Set<String> droppedKeys) {
        return json5Encoded(json5, () -> generated, droppedKeys);
    }

    /**
     * Creates a JSON5 object document whose encoding is deferred until rendering.
     *
     * @param json5 codec used on the serial persistence lane
     * @param snapshot the detached tree, transferred without copying; the caller must
     *                 not mutate it after transfer
     * @param droppedKeys retired keys to exclude from the old object; copied on construction
     * @return a document whose render operation wraps serialization I/O failures in
     *         {@link java.io.UncheckedIOException}
     */
    static ConfigDocument json5(Json5 json5, Json5Object snapshot, Set<String> droppedKeys) {
        return json5Encoded(json5, () -> {
            try {
                return json5.serialize(snapshot) + "\n";
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }, droppedKeys);
    }

    /** Captures the retired-key set and defers all JSON5 serialization to rendering. */
    private static ConfigDocument json5Encoded(Json5 json5, Supplier<String> encoder, Set<String> droppedKeys) {
        Set<String> retired = Set.copyOf(droppedKeys);
        return new ConfigDocument() {
            @Override
            public byte[] render(byte[] existing) {
                String generated = encoder.get();
                String text = generated;
                Json5Object old = parseJson5(json5, existing);
                if (old != null) {
                    Json5Object merged = parseJson5(json5, generated.getBytes(StandardCharsets.UTF_8));
                    if (merged != null) {
                        boolean added = false;
                        for (Map.Entry<String, Json5Element> e : old.asMap().entrySet()) {
                            if (merged.has(e.getKey()) || retired.contains(e.getKey())) continue;
                            merged.add(e.getKey(), e.getValue());
                            added = true;
                        }
                        if (added) {
                            try {
                                text = json5.serialize(merged) + "\n";
                            } catch (java.io.IOException e) {
                                throw new java.io.UncheckedIOException(e);
                            }
                        }
                    }
                }
                return text.getBytes(StandardCharsets.UTF_8);
            }

            @Override
            public boolean isValid(byte[] bytes) {
                return parseJson5(json5, bytes) != null;
            }
        };
    }

    /**
     * Parses UTF-8 bytes with Gson's default parser and requires an object root.
     * This is a structural storage check, not validation of individual setting values.
     *
     * @param bytes the stored bytes, possibly {@code null}
     * @return the parsed object, or {@code null} for absent, empty, non-object or
     *         parser-rejected input
     */
    static JsonObject parseObject(byte[] bytes) {
        if (bytes == null || bytes.length == 0) return null;
        try {
            JsonElement parsed = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
            return parsed != null && parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Returns the object root, or {@code null} for absent, empty or rejected input. */
    private static Json5Object parseJson5(Json5 json5, byte[] bytes) {
        if (bytes == null || bytes.length == 0) return null;
        try {
            Json5Element parsed = json5.parse(new String(bytes, StandardCharsets.UTF_8));
            return parsed instanceof Json5Object obj ? obj : null;
        } catch (RuntimeException e) {
            return null;
        }
    }
}

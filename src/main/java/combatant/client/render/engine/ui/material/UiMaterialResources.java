/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.material;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.io.Reader;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.HashMap;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/** Discovers shader material definitions in the active resource pack stack. The registry owns
 * all published state; the loader holds only an owner token and temporary candidate values. */
public final class UiMaterialResources {
    private static final String ROOT = "ui/materials";
    private static final Object RESOURCE_OWNER = new Object();

    private UiMaterialResources() {}

    public static void reload(ResourceManager resources, UiMaterialRegistry registry,
                              Consumer<List<UiMaterialRegistry.Definition<?>>> validate) {
        Objects.requireNonNull(resources, "resources");
        Objects.requireNonNull(registry, "registry");
        var entries = resources.listResources(ROOT, id -> id.getPath().endsWith(".json"));
        var ids = new ArrayList<>(entries.keySet());
        ids.sort(Comparator.comparing(Identifier::toString));
        var registrations = new ArrayList<UiMaterialRegistry.Registration>(ids.size());
        for (Identifier file : ids) {
            try (Reader reader = entries.get(file).openAsReader()) {
                registrations.add(parse(registry, file, reader));
            } catch (IOException | RuntimeException failure) {
                throw new IllegalArgumentException("Invalid UI material definition " + file, failure);
            }
        }
        registry.replaceOwner(RESOURCE_OWNER, registrations, validate);
    }

    static UiMaterialRegistry.Registration parse(UiMaterialRegistry registry, Identifier file, Reader source)
            throws IOException {
        String path = file.getPath();
        if (!path.startsWith(ROOT + "/") || !path.endsWith(".json") || path.length() <= ROOT.length() + 6)
            throw new IllegalArgumentException("Invalid material definition path: " + file);
        Identifier id = file.withPath("material/shader/" + path.substring(ROOT.length() + 1, path.length() - 5));
        var reader = new JsonReader(source);
        reader.setLenient(false);
        JsonObject root = object(read(reader, 0), "definition");
        if (reader.peek() != JsonToken.END_DOCUMENT) throw new IllegalArgumentException("Trailing JSON content");
        fields(root, "version", "shader", "aliases", "parameters", "scene");
        if (decimal(root.get("version"), "version").compareTo(BigDecimal.ONE) != 0)
            throw new IllegalArgumentException("Unsupported UI material definition version");
        Identifier shader = identifier(root.get("shader"), "shader");
        var aliases = new ArrayList<Identifier>();
        if (root.has("aliases")) {
            for (JsonElement alias : array(root.get("aliases"), "aliases")) aliases.add(identifier(alias, "alias"));
        }
        var parameters = new ArrayList<UiShaderMaterialSpec.Parameter>();
        var textures = new ArrayList<UiShaderMaterialSpec.Texture>();
        for (JsonElement raw : array(root.get("parameters"), "parameters")) {
            var parameter = object(raw, "parameter");
            String name = string(parameter.get("name"), "name");
            String type = string(parameter.get("type"), "type");
            if (!textures.isEmpty() && !type.equals("texture"))
                throw new IllegalArgumentException("Numeric material parameters must precede texture inputs");
            switch (type) {
                case "float" -> {
                    fields(parameter, "name", "type", "unit", "min", "max", "default");
                    var unit = parameter.has("unit")
                            ? UiMaterialRegistry.Unit.valueOf(string(parameter.get("unit"), "unit"))
                            : UiMaterialRegistry.Unit.SCALAR;
                    if (unit == UiMaterialRegistry.Unit.ARGB || unit == UiMaterialRegistry.Unit.VALUE)
                        throw new IllegalArgumentException("Invalid float unit: " + unit);
                    parameters.add(new UiShaderMaterialSpec.Scalar(name, unit,
                            scalar(parameter.get("min"), "min"), scalar(parameter.get("max"), "max"),
                            scalar(parameter.get("default"), "default")));
                }
                case "argb" -> {
                    fields(parameter, "name", "type", "default");
                    String color = string(parameter.get("default"), "default");
                    if (!color.matches("#[0-9a-fA-F]{8}")) throw new IllegalArgumentException("Expected #AARRGGBB");
                    parameters.add(new UiShaderMaterialSpec.Color(name, (int) Long.parseLong(color.substring(1), 16)));
                }
                case "bool" -> {
                    fields(parameter, "name", "type", "default");
                    JsonElement value = parameter.get("default");
                    if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean())
                        throw new IllegalArgumentException("Expected boolean default");
                    parameters.add(new UiShaderMaterialSpec.Toggle(name, value.getAsBoolean()));
                }
                case "texture" -> {
                    fields(parameter, "name", "type", "default");
                    textures.add(new UiShaderMaterialSpec.Texture(name,
                            UiMaterialTextureInput.deferred(textureRequest(parameter.get("default")))));
                }
                default -> throw new IllegalArgumentException("Unsupported resource material parameter type");
            }
        }
        UiShaderMaterialSpec.Scene scene = null;
        if (root.has("scene")) {
            var value = object(root.get("scene"), "scene");
            fields(value, "name", "source");
            scene = new UiShaderMaterialSpec.Scene(string(value.get("name"), "name"),
                    UiMaterialLightingSpec.Source.valueOf(string(value.get("source"), "source")));
        }
        return new UiMaterialRegistry.Registration(
                UiShaderMaterialSpec.resourceDefinition(registry, id, shader, parameters, textures, scene), aliases);
    }

    /** Provider-specific request properties remain scalar and detached; no nested objects,
     * GPU handles, registry references or implicit texture ID fallback. */
    private static java.util.Map<String, Object> textureRequest(JsonElement raw) {
        var request = new HashMap<String, Object>();
        for (var entry : object(raw, "texture default").entrySet()) {
            var value = entry.getValue();
            if (!value.isJsonPrimitive()) throw new IllegalArgumentException("Texture request requires scalar properties");
            var primitive = value.getAsJsonPrimitive();
            Object decoded;
            if (primitive.isString()) decoded = primitive.getAsString();
            else if (primitive.isBoolean()) decoded = primitive.getAsBoolean();
            else {
                BigDecimal exact = decimal(value, entry.getKey());
                if (exact.stripTrailingZeros().scale() <= 0) {
                    try { decoded = exact.intValueExact(); }
                    catch (ArithmeticException notInt) {
                        try { decoded = exact.longValueExact(); }
                        catch (ArithmeticException notLong) {
                            throw new IllegalArgumentException("Texture request integer outside signed 64-bit domain: " + entry.getKey(), notLong);
                        }
                    }
                } else {
                    double n = exact.doubleValue();
                    if (!Double.isFinite(n) || (n == 0d && exact.signum() != 0))
                        throw new IllegalArgumentException("Texture request number outside finite domain: " + entry.getKey());
                    decoded = n;
                }
            }
            request.put(entry.getKey(), decoded);
        }
        return request;
    }

    private static void fields(JsonObject object, String... allowed) {
        Set<String> names = Set.of(allowed);
        for (String name : object.keySet()) if (!names.contains(name))
            throw new IllegalArgumentException("Unknown UI material field: " + name);
    }

    private static JsonObject object(JsonElement value, String name) {
        if (value == null || !value.isJsonObject()) throw new IllegalArgumentException("Expected object: " + name);
        return value.getAsJsonObject();
    }

    private static JsonArray array(JsonElement value, String name) {
        if (value == null || !value.isJsonArray()) throw new IllegalArgumentException("Expected array: " + name);
        return value.getAsJsonArray();
    }

    private static String string(JsonElement value, String name) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString())
            throw new IllegalArgumentException("Expected string: " + name);
        return value.getAsString();
    }

    private static Identifier identifier(JsonElement value, String name) {
        String text = string(value, name);
        if (text.indexOf(':') <= 0) throw new IllegalArgumentException("Expected namespaced identifier: " + name);
        return Identifier.parse(text);
    }

    private static BigDecimal decimal(JsonElement value, String name) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber())
            throw new IllegalArgumentException("Expected number: " + name);
        return value.getAsBigDecimal();
    }

    private static float scalar(JsonElement value, String name) {
        BigDecimal exact = decimal(value, name);
        float result = exact.floatValue();
        if (!Float.isFinite(result) || (result == 0f && exact.signum() != 0))
            throw new IllegalArgumentException("Number outside float domain: " + name);
        return result;
    }

    // Gson's tree parser overwrites duplicate object keys. Detect them before any schema
    // validation, so a descriptor cannot depend on parser-specific last-key behavior.
    private static JsonElement read(JsonReader reader, int depth) throws IOException {
        if (depth > 8) throw new IllegalArgumentException("Invalid material JSON nesting");
        return switch (reader.peek()) {
            case BEGIN_OBJECT -> {
                var object = new JsonObject();
                reader.beginObject();
                while (reader.hasNext()) {
                    String key = reader.nextName();
                    if (object.has(key)) throw new IllegalArgumentException("Duplicate material field: " + key);
                    object.add(key, read(reader, depth + 1));
                }
                reader.endObject();
                yield object;
            }
            case BEGIN_ARRAY -> {
                var array = new JsonArray();
                reader.beginArray();
                while (reader.hasNext()) array.add(read(reader, depth + 1));
                reader.endArray();
                yield array;
            }
            case STRING -> new JsonPrimitive(reader.nextString());
            case NUMBER -> new JsonPrimitive(new BigDecimal(reader.nextString()));
            case BOOLEAN -> new JsonPrimitive(reader.nextBoolean());
            case NULL -> { reader.nextNull(); yield JsonNull.INSTANCE; }
            default -> throw new IllegalArgumentException("Invalid material JSON token: " + reader.peek());
        };
    }
}

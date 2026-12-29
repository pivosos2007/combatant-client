/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Immutable stack IR produced by the in-game compiler and lowered to JVM bytecode. */
public final class UiProgram {
    public static final String FORMAT = "combatant-ui-program-v1";
    public static final int MAX_FUNCTIONS = 4096;
    public static final int MAX_CODE = 1_000_000;
    public static final int MAX_STRINGS = 65_536;
    public static final int MAX_NUMBERS = 65_536;
    public static final int MAX_SLOTS = 4096;

    public record Function(String name, int params, int slots, int[] code) { }

    public record Module(String id, int init) { }

    private final String entry;
    private final String[] strings;
    private final double[] numbers;
    private final Function[] functions;
    private final Map<String, Integer> modules;
    private final String autoProgram;
    private volatile UiRetainedProgram retainedProgram;

    private UiProgram(String entry, String[] strings, double[] numbers, Function[] functions,
                      Map<String, Integer> modules, String autoProgram) {
        this.entry = entry;
        this.strings = strings;
        this.numbers = numbers;
        this.functions = functions;
        this.modules = modules;
        this.autoProgram = autoProgram;
    }

    public String entry() { return entry; }
    public String autoProgram() { return autoProgram; }
    public int stringCount() { return strings.length; }
    public int numberCount() { return numbers.length; }
    public int functionCount() { return functions.length; }
    public String string(int index) { return strings[index]; }
    public double number(int index) { return numbers[index]; }
    public Function function(int index) { return functions[index]; }
    public Integer moduleInit(String id) { return modules.get(id); }
    public Map<String, Integer> modules() { return modules; }

    /** Parsed automatic retained template shared by all compiled instances of this program. */
    synchronized UiRetainedProgram retainedProgram() {
        UiRetainedProgram parsed = retainedProgram;
        if (parsed == null && autoProgram != null) {
            parsed = UiRetainedProgram.parse(autoProgram);
            retainedProgram = parsed;
        }
        return parsed;
    }

    public static UiProgram parse(String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        String format = text(root, "format");
        if (!FORMAT.equals(format)) throw new IllegalArgumentException("Unsupported compiled UI program format: " + format);
        String entry = text(root, "entry");
        String[] strings = stringArray(root.getAsJsonArray("strings"), MAX_STRINGS);
        JsonArray numberJson = root.getAsJsonArray("numbers");
        if (numberJson == null || numberJson.size() > MAX_NUMBERS) throw new IllegalArgumentException("Invalid program number pool");
        double[] numbers = new double[numberJson.size()];
        for (int i = 0; i < numbers.length; i++) {
            double value = numberJson.get(i).getAsDouble();
            if (!Double.isFinite(value)) throw new IllegalArgumentException("Non-finite program constant");
            numbers[i] = value;
        }
        JsonArray functionJson = root.getAsJsonArray("functions");
        if (functionJson == null || functionJson.size() > MAX_FUNCTIONS) throw new IllegalArgumentException("Invalid program functions");
        Function[] functions = new Function[functionJson.size()];
        for (int i = 0; i < functions.length; i++) {
            JsonObject fn = functionJson.get(i).getAsJsonObject();
            String name = text(fn, "name");
            int params = integer(fn, "params");
            int slots = integer(fn, "slots");
            if (params < 0 || params > 255 || slots < params || slots > MAX_SLOTS)
                throw new IllegalArgumentException("Invalid function slots: " + name);
            int[] code = intArray(fn.getAsJsonArray("code"));
            validateCode(code, name, functions);
            functions[i] = new Function(name, params, slots, code);
        }
        JsonObject moduleJson = root.getAsJsonObject("modules");
        if (moduleJson == null || moduleJson.isEmpty()) throw new IllegalArgumentException("Compiled UI program has no modules");
        Map<String, Integer> modules = new HashMap<>();
        for (var entrySet : moduleJson.entrySet()) {
            int init = entrySet.getValue().getAsInt();
            if (init < 0 || init >= functions.length) throw new IllegalArgumentException("Invalid module init function");
            modules.put(entrySet.getKey(), init);
        }
        if (!modules.containsKey(entry)) throw new IllegalArgumentException("Compiled UI program entry module is missing: " + entry);
        String autoProgram = null;
        JsonElement auto = root.get("autoProgram");
        if (auto != null && auto.isJsonObject()) autoProgram = auto.toString();
        return new UiProgram(entry, strings, numbers, functions, Map.copyOf(modules), autoProgram);
    }

    /**
     * Request schema passed to the in-game compiler. Module sources are keyed by canonical
     * resource ids; only reachable, compilable modules are sent.
     */
    static String graphKey(String entry, Map<String, String> modules) {
        java.security.MessageDigest digest;
        try { digest = java.security.MessageDigest.getInstance("SHA-256"); }
        catch (java.security.NoSuchAlgorithmException failure) { throw new IllegalStateException(failure); }
        digest.update(FORMAT.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        digest.update((byte) 0);
        digest.update(entry.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        digest.update((byte) 0);
        for (var module : new java.util.TreeMap<>(modules).entrySet()) {
            digest.update(module.getKey().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            digest.update((byte) 0);
            byte[] bytes = module.getValue().getBytes(java.nio.charset.StandardCharsets.UTF_8);
            digest.update((byte) (bytes.length >>> 24));
            digest.update((byte) (bytes.length >>> 16));
            digest.update((byte) (bytes.length >>> 8));
            digest.update((byte) bytes.length);
            digest.update(bytes);
        }
        return java.util.HexFormat.of().formatHex(digest.digest());
    }

    private static void validateCode(int[] code, String name, Function[] existing) {
        if (code.length > MAX_CODE) throw new IllegalArgumentException("Program function too large: " + name);
        int pc = 0;
        while (pc < code.length) pc = UiVm.instructionEnd(code, pc);
    }

    private static String text(JsonObject object, String key) {
        JsonElement element = object.get(key);
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString())
            throw new IllegalArgumentException("Missing program string: " + key);
        return element.getAsString();
    }

    private static int integer(JsonObject object, String key) {
        JsonElement element = object.get(key);
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber())
            throw new IllegalArgumentException("Missing program integer: " + key);
        return element.getAsInt();
    }

    private static String[] stringArray(JsonArray array, int limit) {
        if (array == null || array.size() > limit) throw new IllegalArgumentException("Invalid program string pool");
        String[] out = new String[array.size()];
        for (int i = 0; i < out.length; i++) out[i] = array.get(i).getAsString();
        return out;
    }

    private static int[] intArray(JsonArray array) {
        if (array == null || array.isEmpty()) throw new IllegalArgumentException("Program function has no code");
        int[] out = new int[array.size()];
        for (int i = 0; i < out.length; i++) out[i] = array.get(i).getAsInt();
        return out;
    }
}

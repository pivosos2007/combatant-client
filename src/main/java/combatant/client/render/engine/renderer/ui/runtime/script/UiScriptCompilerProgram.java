/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import com.caoccao.javet.exceptions.JavetException;
import com.caoccao.javet.interop.V8Runtime;
import com.caoccao.javet.values.V8Value;
import com.caoccao.javet.values.reference.V8ValueFunction;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** Shared, Minecraft-independent compiler program and artifact format for build and runtime. */
public final class UiScriptCompilerProgram {
    private static final String ROOT = "/assets/combatant/script-compiler/";
    private static final String BUNDLE = "typescript-5.8.3.js.gz";
    private static final String DRIVER = "transpile.js";
    private static final String CONTRACT = "/assets/combatant/ui/api/ui.contract.json";
    public static final String ARTIFACT_DIRECTORY = "assets/combatant/script-compiler/precompiled";
    private static final String FORMAT = "combatant-ui-compiler-artifact-v1";

    private UiScriptCompilerProgram() { }

    public static V8ValueFunction open(V8Runtime runtime) throws JavetException {
        String body;
        try (InputStream packed = resource(ROOT + BUNDLE);
             InputStream bundle = new GZIPInputStream(packed);
             InputStream driver = resource(ROOT + DRIVER)) {
            body = "const module = undefined, exports = undefined, require = undefined, process = undefined;\n"
                    + new String(bundle.readAllBytes(), StandardCharsets.UTF_8) + "\n"
                    + new String(driver.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot load the bundled UI compiler", failure);
        }
        try (var guard = runtime.getGuard();
             V8ValueFunction factory = runtime.getExecutor(body).setResourceName("combatant:script-compiler/typescript-5.8.3")
                     .compileV8ValueFunction()) {
            V8Value result = factory.call(runtime.getGlobalObject(), new Object[0]);
            if (result instanceof V8ValueFunction function) return function;
            if (result != null) result.close();
            throw new IllegalStateException("UI compiler factory did not return a function");
        }
    }

    public static Result decode(String id, Object raw) {
        if (!(raw instanceof Map<?, ?> result)) throw new IllegalStateException("Invalid UI compiler result: " + id);
        if (result.get("error") instanceof String error) return new Result(null, error);
        if (!(result.get("code") instanceof String code) || !(result.get("map") instanceof String map)) {
            throw new IllegalStateException("Missing UI compiler output: " + id);
        }
        String inlineMap = Base64.getEncoder().encodeToString(map.getBytes(StandardCharsets.UTF_8));
        return new Result(code + "//# sourceMappingURL=data:application/json;base64," + inlineMap + "\n", null);
    }

    public record Result(String code, String error) { }

    private static InputStream resource(String path) throws IOException {
        InputStream stream = UiScriptCompilerProgram.class.getResourceAsStream(path);
        if (stream == null) throw new IOException("Missing compiler input: " + path);
        return stream;
    }

    private static final class Fingerprint {
        private static final String VALUE = load();

        private static String load() {
            MessageDigest digest = digest();
            put(digest, FORMAT);
            for (String path : new String[]{ROOT + BUNDLE, ROOT + DRIVER, CONTRACT}) {
                try (InputStream stream = resource(path)) {
                    put(digest, path);
                    // Hash each resource separately; avoid materializing the compiler bundle for lookup.
                    MessageDigest input = digest();
                    byte[] buffer = new byte[8192];
                    for (int count; (count = stream.read(buffer)) != -1;) input.update(buffer, 0, count);
                    digest.update(input.digest());
                } catch (IOException failure) {
                    throw new IllegalStateException("Cannot fingerprint UI compiler inputs", failure);
                }
            }
            return hex(digest.digest());
        }
    }

    /** The shared authoring contract is an emission input; other ESM dependencies are linked separately. */
    public static String contextKey(String api, String tracker) {
        MessageDigest digest = digest();
        put(digest, Fingerprint.VALUE);
        put(digest, api);
        put(digest, tracker);
        return hex(digest.digest());
    }

    public static String artifactKey(String contextKey, String id, String source) {
        MessageDigest digest = digest();
        put(digest, contextKey);
        put(digest, id);
        put(digest, source);
        return hex(digest.digest());
    }

    public static String packagedArtifact(String key) {
        // Only classpath build products, never a resource-pack or writable override artifact.
        try (InputStream stream = UiScriptCompilerProgram.class.getResourceAsStream("/" + ARTIFACT_DIRECTORY + "/" + key + ".bin")) {
            return stream == null ? null : readArtifact(stream, key);
        } catch (IOException failure) {
            return null;
        }
    }

    public static byte[] encodeArtifact(String key, String code) {
        byte[] payload = code.getBytes(StandardCharsets.UTF_8);
        byte[] header = (key + "\n" + hex(digest().digest(payload)) + "\n").getBytes(StandardCharsets.US_ASCII);
        byte[] result = new byte[Math.addExact(header.length, payload.length)];
        System.arraycopy(header, 0, result, 0, header.length);
        System.arraycopy(payload, 0, result, header.length, payload.length);
        return result;
    }

    public static String readArtifact(InputStream stream, String key) throws IOException {
        byte[] header = stream.readNBytes(130); // two 64-character SHA-256 values with LF delimiters
        if (header.length != 130 || header[64] != '\n' || header[129] != '\n'
                || !key.equals(new String(header, 0, 64, StandardCharsets.US_ASCII))) return null;
        byte[] payload = stream.readAllBytes();
        if (!hex(digest().digest(payload)).equals(new String(header, 65, 64, StandardCharsets.US_ASCII))) return null;
        return new String(payload, StandardCharsets.UTF_8);
    }

    private static MessageDigest digest() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException failure) { throw new IllegalStateException(failure); }
    }

    private static String hex(byte[] bytes) { return HexFormat.of().formatHex(bytes); }

    private static void put(MessageDigest digest, String value) {
        byte[] bytes = value == null ? null : value.getBytes(StandardCharsets.UTF_8);
        int length = bytes == null ? -1 : bytes.length;
        digest.update((byte) (length >>> 24));
        digest.update((byte) (length >>> 16));
        digest.update((byte) (length >>> 8));
        digest.update((byte) length);
        if (bytes != null) digest.update(bytes);
    }
}

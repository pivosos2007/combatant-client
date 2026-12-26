/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.backend.gl;

import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.SpvModule;
import combatant.client.render.engine.rhi.shader.PersistentShaderCache;
import combatant.client.util.logging.DebugLog;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL41C;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.system.MemoryUtil;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Persistent OpenGL program binary and decompiled-GLSL cache keyed by exact shader inputs and
 * the active driver/context identity. Invalid or rejected binaries fall back to normal compilation.
 */
public final class GlShaderProgramCache {
    public static final String PROGRAM_NAMESPACE = "gl-program";
    public static final String DECOMPILED_NAMESPACE = "gl-glsl";
    private static final long MAX_PROGRAM_BYTES = 256L * 1024 * 1024;
    private static final long MAX_DECOMPILED_BYTES = 64L * 1024 * 1024;
    private static final int MAX_SHADERS = 16;
    private static final int MAX_SOURCE_BYTES = 16 * 1024 * 1024;
    private static volatile String cachedFingerprint;

    private GlShaderProgramCache() {
    }

    public record CachedProgram(int format, byte[] binary) {
        public CachedProgram {
            binary = binary == null ? new byte[0] : binary.clone();
        }

        @Override
        public byte[] binary() {
            return binary.clone();
        }
    }

    public record StageSource(int glType, String source) {
    }

    /** Stable context/driver fingerprint; call only on a thread with the OpenGL context current. */
    public static @Nullable String fingerprint() {
        String existing = cachedFingerprint;
        if (existing != null) return existing;
        try {
            GLCapabilities capabilities = GL.getCapabilities();
            String value = "gl1|" + safeGlString(GL11C.GL_VENDOR)
                    + "|" + safeGlString(GL11C.GL_RENDERER)
                    + "|" + safeGlString(GL11C.GL_VERSION)
                    + "|" + safeGlString(GL20C.GL_SHADING_LANGUAGE_VERSION)
                    + "|" + System.getProperty("os.name", "unknown")
                    + "|binary=" + (capabilities.OpenGL41 ? "1" : "0");
            cachedFingerprint = value;
            return value;
        } catch (RuntimeException | LinkageError unavailable) {
            return null;
        }
    }

    public static void invalidateFingerprint() {
        cachedFingerprint = null;
    }

    public static @Nullable String keyForStages(String domain, List<StageSource> stages) {
        if (domain == null || stages == null || stages.isEmpty()) return null;
        String fingerprint = fingerprint();
        if (fingerprint == null) return null;
        PersistentShaderCache.KeyBuilder builder = new PersistentShaderCache.KeyBuilder()
                .add("schema", "gl-stage-program-v1")
                .add("domain", domain)
                .add("gl", fingerprint)
                .addInt("stages", stages.size());
        for (StageSource stage : stages) {
            if (stage == null || stage.source() == null) return null;
            builder.addInt("type", stage.glType()).add("source", stage.source());
        }
        return builder.build();
    }

    public static @Nullable String keyForDecompiled(CompiledRenderPipeline.CreateInfo info,
                                                     boolean drawParametersSupported,
                                                     boolean debugMode) {
        if (info == null) return null;
        PersistentShaderCache.KeyBuilder builder = new PersistentShaderCache.KeyBuilder()
                .add("schema", "gl-decompiled-v2")
                .addBoolean("drawParameters", drawParametersSupported)
                .addBoolean("debugMode", debugMode)
                .add("os", System.getProperty("os.name", "unknown"));
        addRenderPearlInputs(builder, info, false);
        return builder.build();
    }

    public static @Nullable String keyForRenderPearlProgram(CompiledRenderPipeline.CreateInfo info) {
        if (info == null) return null;
        String fingerprint = fingerprint();
        if (fingerprint == null) return null;
        PersistentShaderCache.KeyBuilder builder = new PersistentShaderCache.KeyBuilder()
                .add("schema", "gl-renderpearl-program-v2")
                .add("gl", fingerprint);
        addRenderPearlInputs(builder, info, true);
        return builder.build();
    }

    private static void addRenderPearlInputs(PersistentShaderCache.KeyBuilder builder,
                                             CompiledRenderPipeline.CreateInfo info,
                                             boolean includeUniforms) {
        List<SpvModule> shaders = info.shaders();
        builder.addInt("shaderCount", shaders == null ? 0 : shaders.size());
        if (shaders != null) {
            for (SpvModule shader : shaders) {
                if (shader == null) {
                    builder.add("shader", "null");
                    continue;
                }
                builder.add("name", shader.name())
                        .add("entry", shader.entryPoint())
                        .addInt("stage", shader.type() == null ? -1 : shader.type().ordinal())
                        .addBuffer("spv", shader.spv());
            }
        }
        if (!includeUniforms) return;
        List<CompiledRenderPipeline.CreateInfo.Uniform> uniforms = info.uniforms();
        builder.addInt("uniformCount", uniforms == null ? 0 : uniforms.size());
        if (uniforms != null) {
            for (var uniform : uniforms) {
                if (uniform == null) {
                    builder.add("uniform", "null");
                    continue;
                }
                builder.add("uniformName", uniform.name())
                        .addInt("uniformInput", uniform.inputAttachmentIndex())
                        .addInt("uniformBinding", uniform.binding())
                        .addInt("uniformType", uniform.type() == null ? -1 : uniform.type().ordinal())
                        .addInt("uniformFormat", uniform.gpuFormat() == null ? -1 : uniform.gpuFormat().ordinal());
            }
        }
        builder.addInt("pushConstants", info.pushConstantsSize());
    }

    public static @Nullable CachedProgram loadProgram(String key) {
        if (key == null) return null;
        byte[] payload = PersistentShaderCache.read(PROGRAM_NAMESPACE, key);
        if (payload == null) return null;
        CachedProgram program = decodeProgram(payload);
        if (program == null) {
            PersistentShaderCache.delete(PROGRAM_NAMESPACE, key);
            return null;
        }
        return program;
    }

    public static void discardProgram(String key) {
        if (key != null) PersistentShaderCache.delete(PROGRAM_NAMESPACE, key);
    }

    public static void storeProgram(String key, int format, byte[] binary) {
        if (key == null || binary == null || binary.length == 0) return;
        byte[] payload = encodeProgram(new CachedProgram(format, binary));
        if (payload == null) return;
        PersistentShaderCache.write(PROGRAM_NAMESPACE, key, payload, MAX_PROGRAM_BYTES);
    }

    public static @Nullable List<String> loadDecompiled(String key, int expectedCount) {
        if (key == null || expectedCount < 0 || expectedCount > MAX_SHADERS) return null;
        byte[] payload = PersistentShaderCache.read(DECOMPILED_NAMESPACE, key);
        if (payload == null) return null;
        List<String> decoded = decodeDecompiled(payload, expectedCount);
        if (decoded == null) {
            PersistentShaderCache.delete(DECOMPILED_NAMESPACE, key);
            return null;
        }
        return decoded;
    }

    public static void storeDecompiled(String key, List<String> sources) {
        if (key == null || sources == null) return;
        byte[] payload = encodeDecompiled(sources);
        if (payload == null) return;
        PersistentShaderCache.write(DECOMPILED_NAMESPACE, key, payload, MAX_DECOMPILED_BYTES);
    }

    public static @Nullable byte[] encodeProgram(CachedProgram program) {
        if (program == null || program.binary().length == 0 || program.binary().length > MAX_PROGRAM_BYTES) {
            return null;
        }
        ByteBuffer buffer = ByteBuffer.allocate(8 + program.binary().length);
        buffer.putInt(program.format()).putInt(program.binary().length).put(program.binary());
        return buffer.array();
    }

    public static @Nullable CachedProgram decodeProgram(byte[] payload) {
        if (payload == null || payload.length < 8 || payload.length > 8L + MAX_PROGRAM_BYTES) return null;
        ByteBuffer buffer = ByteBuffer.wrap(payload);
        int format = buffer.getInt();
        int length = buffer.getInt();
        if (length <= 0 || length != buffer.remaining()) return null;
        byte[] binary = new byte[length];
        buffer.get(binary);
        return new CachedProgram(format, binary);
    }

    public static @Nullable byte[] encodeDecompiled(List<String> sources) {
        if (sources == null || sources.isEmpty() || sources.size() > MAX_SHADERS) return null;
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream out = new DataOutputStream(bytes)) {
                out.writeInt(sources.size());
                for (String source : sources) {
                    if (source == null) return null;
                    byte[] encoded = source.getBytes(StandardCharsets.UTF_8);
                    if (encoded.length > MAX_SOURCE_BYTES) return null;
                    out.writeInt(encoded.length);
                    out.write(encoded);
                }
            }
            return bytes.toByteArray();
        } catch (IOException impossible) {
            return null;
        }
    }

    public static @Nullable List<String> decodeDecompiled(byte[] payload, int expectedCount) {
        if (payload == null || payload.length < 4 || payload.length > MAX_DECOMPILED_BYTES
                || expectedCount < 0 || expectedCount > MAX_SHADERS) return null;
        ByteBuffer buffer = ByteBuffer.wrap(payload);
        int count = buffer.getInt();
        if (count != expectedCount) return null;
        List<String> sources = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            if (buffer.remaining() < 4) return null;
            int length = buffer.getInt();
            if (length < 0 || length > MAX_SOURCE_BYTES || length > buffer.remaining()) return null;
            byte[] encoded = new byte[length];
            buffer.get(encoded);
            sources.add(new String(encoded, StandardCharsets.UTF_8));
        }
        return buffer.hasRemaining() ? null : sources;
    }

    /** Ask drivers to retain program binaries for glGetProgramBinary. */
    public static void requestRetrievable(int programId) {
        if (programId <= 0) return;
        try {
            if (!GL.getCapabilities().OpenGL41) return;
            GL41C.glProgramParameteri(programId, GL41C.GL_PROGRAM_BINARY_RETRIEVABLE_HINT, GL11C.GL_TRUE);
        } catch (RuntimeException | LinkageError ignored) {
        }
    }

    public static boolean uploadBinary(int programId, CachedProgram cached) {
        if (programId <= 0 || cached == null || cached.binary().length == 0) return false;
        try {
            if (!GL.getCapabilities().OpenGL41) return false;
            ByteBuffer bytes = MemoryUtil.memAlloc(cached.binary().length);
            try {
                bytes.put(cached.binary()).flip();
                GL41C.glProgramBinary(programId, cached.format(), bytes);
            } finally {
                MemoryUtil.memFree(bytes);
            }
            return GL20C.glGetProgrami(programId, GL20C.GL_LINK_STATUS) != 0;
        } catch (RuntimeException | LinkageError failure) {
            DebugLog.warnOnce("shader-cache.gl.upload", "[ShaderCache] GL program binary upload failed: %s",
                    failure.getMessage());
            return false;
        }
    }

    public static boolean captureProgram(String key, int programId) {
        if (key == null || programId <= 0) return false;
        try {
            if (!GL.getCapabilities().OpenGL41) return false;
            int formats = GL11C.glGetInteger(GL41C.GL_NUM_PROGRAM_BINARY_FORMATS);
            if (formats <= 0) return false;
            int[] formatList = new int[formats];
            GL11C.glGetIntegerv(GL41C.GL_PROGRAM_BINARY_FORMATS, formatList);
            int length = GL20C.glGetProgrami(programId, GL41C.GL_PROGRAM_BINARY_LENGTH);
            if (length <= 0 || length > MAX_PROGRAM_BYTES) return false;
            ByteBuffer binary = MemoryUtil.memAlloc(length);
            try {
                int[] actualLength = {0};
                int[] actualFormat = {0};
                GL41C.glGetProgramBinary(programId, actualLength, actualFormat, binary);
                if (actualLength[0] <= 0 || actualLength[0] > length) return false;
                binary.limit(actualLength[0]);
                byte[] bytes = new byte[actualLength[0]];
                binary.get(bytes);
                storeProgram(key, actualFormat[0], bytes);
                return true;
            } finally {
                MemoryUtil.memFree(binary);
            }
        } catch (RuntimeException | LinkageError failure) {
            DebugLog.warnOnce("shader-cache.gl.capture", "[ShaderCache] GL program binary capture failed: %s",
                    failure.getMessage());
            return false;
        }
    }

    private static String safeGlString(int name) {
        try {
            String value = GL11C.glGetString(name);
            return value == null ? "" : value;
        } catch (RuntimeException | LinkageError ignored) {
            return "";
        }
    }
}

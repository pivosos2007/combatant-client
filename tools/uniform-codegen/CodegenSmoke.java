/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** Compiles real generated Java classes and validates byte packing using only the JDK. */
public final class CodegenSmoke {
    private CodegenSmoke() { }

    public static void main(String[] args) throws Exception {
        Path workspace = Path.of("").toAbsolutePath().normalize();
        Path generator = workspace.resolve("tools/uniform-codegen/UniformCodegen.java");
        Path type = workspace.resolve("src/modules/render/engine/rhi/src/main/java/combatant/client/render/engine/rhi/shader/Std430Type.java");
        Path struct = workspace.resolve("src/modules/render/engine/rhi/src/main/java/combatant/client/render/engine/rhi/shader/Std430StructLayout.java");
        Path runtime = workspace.resolve("src/modules/client/src/main/java/combatant/client/render/engine/uniform/ShaderUniformBindings.java");
        Path temp = Files.createTempDirectory("combatant-uniform-binding-test-");
        try {
            Path shaders = Files.createDirectories(temp.resolve("shaders"));
            Path manifest = temp.resolve("uniform-bindings.manifest");
            Path generated = Files.createDirectories(temp.resolve("generated"));
            Path runtimeGenerated = Files.createDirectories(temp.resolve("runtime-generated"));
            Path stubs = Files.createDirectories(temp.resolve("stubs"));
            Path classes = Files.createDirectories(temp.resolve("classes"));
            put(shaders.resolve("sample.frag"), """
                    #version 430 core
                    #define COUNT (1 + 2)
                    struct Child { vec3 position; float weight; vec2 uv[2]; };
                    layout(std140) uniform SmokeStd140 {
                        mat2 matrix;
                        float a[COUNT];
                        Child children[2];
                        bool valid;
                    };
                    """);
            put(shaders.resolve("sample.comp"), """
                    #version 430 core
                    struct Child { float x; vec2 uv; };
                    layout(std430, binding = 2) readonly buffer SmokeStd430 {
                        Child children[2];
                        float end;
                        bvec3 flags;
                    } b;
                    """);
            put(manifest, "sample.frag\nsample.comp\n");
            put(shaders.resolve("runtime.frag"), """
                    layout(std140) uniform RuntimeBlock {
                        vec4 uBlendParams;
                        vec4 uBlendTone0;
                        vec4 uBlendTone1;
                        vec4 uExtras[2];
                    };
                    """);
            put(shaders.resolve("runtime.comp"), """
                    layout(std430) buffer RuntimeStorage {
                        float first;
                        vec2 second;
                        float last;
                        vec3 one[1];
                        mat2x2 square2;
                        mat3x3 square3;
                        mat4x4 square4;
                    };
                    """);
            Path runtimeManifest = temp.resolve("runtime.manifest");
            put(shaders.resolve("rain.comp"), """
                    struct Drop { vec4 center; vec4 motion; vec2 uv[2]; };
                    layout(std430) buffer RainVisible { uint count; Drop visible[]; };
                    """);
            put(shaders.resolve("scalars.comp"), """
                    layout(std430) buffer Scalars { vec4 header; float count; uint values[]; };
                    """);
            put(shaders.resolve("vectors.comp"), """
                    layout(std430) buffer Vectors { vec3 values[]; };
                    """);
            put(shaders.resolve("matrices.comp"), """
                    layout(std430) buffer Matrices { mat2x3 values[]; };
                    """);
            put(runtimeManifest, "runtime.frag\nruntime.comp\nrain.comp\nscalars.comp\nvectors.comp\nmatrices.comp\n");
            Path testSources = Files.createDirectories(temp.resolve("test-sources"));
            Path contractSource = testSources.resolve("RuntimeUniformUse.java");
            put(contractSource, """
                    import combatant.client.render.engine.uniform.ShaderUniformBindings;
                    class RuntimeUniformUse {
                        static final ShaderUniformBindings.Block BLOCK = ShaderUniformBindings.block("RuntimeBlock");
                        static final ShaderUniformBindings.Writer WRITER = BLOCK.writer();
                        static final ShaderUniformBindings.Block RAIN = ShaderUniformBindings.block("RainVisible");
                        static final ShaderUniformBindings.Writer DROPS = RAIN.writer(2);
                        static void test() {
                            WRITER.vec4("uBlendParams", 1f, 2f, 3f, 4f).vec4("uBlendTone0", 1f, 2f, 3f, 4f);
                            DROPS.vec4("visible.center", 1, 1f, 2f, 3f, 4f)
                                    .floats("visible.uv", new float[]{1f, 2f}, 1, 0).ints("count", new int[]{2});
                        }
                    }
                    """);
            put(stubs.resolve("combatant/client/render/engine/rhi/uniform/CombatantUniformAllocator.java"), """
                    package combatant.client.render.engine.rhi.uniform;
                    import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
                    import java.nio.ByteBuffer;
                    public final class CombatantUniformAllocator {
                        public interface UniformWriter { void write(ByteBuffer buffer); }
                        public GpuBufferSlice write(String name, int size, int expected, UniformWriter writer) {
                            return new GpuBufferSlice();
                        }
                    }
                    """);
            put(stubs.resolve("com/mojang/renderpearl/api/buffers/GpuBufferSlice.java"), """
                    package com.mojang.renderpearl.api.buffers;
                    public final class GpuBufferSlice { }
                    """);
            put(stubs.resolve("combatant/client/render/engine/core/CombatantRenderSystem.java"), """
                    package combatant.client.render.engine.core;
                    import combatant.client.render.engine.rhi.uniform.CombatantUniformAllocator;
                    public final class CombatantRenderSystem {
                        private static final CombatantUniformAllocator UNIFORMS = new CombatantUniformAllocator();
                        public static CombatantUniformAllocator uniforms() { return UNIFORMS; }
                    }
                    """);
            put(stubs.resolve("org/joml/Matrix4fc.java"), """
                    package org.joml;
                    public interface Matrix4fc {
                        float m00(); float m01(); float m02(); float m03();
                        float m10(); float m11(); float m12(); float m13();
                        float m20(); float m21(); float m22(); float m23();
                        float m30(); float m31(); float m32(); float m33();
                    }
                    """);
            put(stubs.resolve("org/joml/Matrix2fc.java"), """
                    package org.joml;
                    public interface Matrix2fc {
                        float m00(); float m01(); float m10(); float m11();
                    }
                    """);
            put(stubs.resolve("org/joml/Matrix3fc.java"), """
                    package org.joml;
                    public interface Matrix3fc {
                        float m00(); float m01(); float m02();
                        float m10(); float m11(); float m12();
                        float m20(); float m21(); float m22();
                    }
                    """);
            put(stubs.resolve("BindingPackingCheck.java"), """
                    import java.nio.*;
                    import combatant.client.render.engine.uniform.generated.*;
                    public final class BindingPackingCheck {
                        private static void same(float a, float b, String description) {
                            if (Float.compare(a, b) != 0) throw new AssertionError(description + ": " + b + " expected " + a);
                        }
                        private static void check(boolean condition, String description) {
                            if (!condition) throw new AssertionError(description);
                        }
                        private static void fails(Class<? extends Throwable> type, Runnable action) {
                            try { action.run(); }
                            catch (Throwable error) {
                                if (type.isInstance(error)) return;
                                throw new AssertionError("Unexpected failure", error);
                            }
                            throw new AssertionError("Expected " + type.getSimpleName());
                        }
                        public static void main(String[] args) {
                            SmokeStd140Binding.Writer writer = new SmokeStd140Binding.Writer()
                                .setA(1, 9f).setChildrenUv(1, 1, 11f, 12f)
                                .setChildrenWeight(0, 13f).setValid(true)
                                .setMatrix(new org.joml.Matrix2fc() {
                                    public float m00() {return 1;} public float m01() {return 2;}
                                    public float m10() {return 3;} public float m11() {return 4;}
                                });
                            ByteBuffer dest = ByteBuffer.allocate(SmokeStd140Binding.SIZE).order(ByteOrder.nativeOrder());
                            writer.write(dest);
                            check(dest.position() == SmokeStd140Binding.SIZE, "std140 byte count");
                            same(1f, dest.getFloat(0), "mat2 column 0 x");
                            same(2f, dest.getFloat(4), "mat2 column 0 y");
                            same(0f, dest.getFloat(8), "mat2 column padding");
                            same(3f, dest.getFloat(16), "mat2 column 1 x");
                            same(9f, dest.getFloat(48), "std140 scalar array stride");
                            same(13f, dest.getFloat(SmokeStd140Binding.OFFSET_CHILDREN_WEIGHT), "vec3 + float packing");
                            same(11f, dest.getFloat(SmokeStd140Binding.OFFSET_CHILDREN_UV
                                + SmokeStd140Binding.STRIDE_CHILDREN + SmokeStd140Binding.STRIDE_CHILDREN_UV), "nested array");
                            check(dest.getInt(SmokeStd140Binding.OFFSET_VALID) == 1, "bool encoding");
                            boolean failed = false;
                            try { writer.setA(SmokeStd140Binding.COUNT_A, 1f); }
                            catch (IndexOutOfBoundsException expected) { failed = true; }
                            check(failed, "bounds-checking");
                            SmokeStd430Binding.Writer storage = new SmokeStd430Binding.Writer()
                                .setChildrenX(1, 7f).setChildrenUv(0, 8f, 9f)
                                .setFlags(true, false, true);
                            ByteBuffer dst = ByteBuffer.allocate(SmokeStd430Binding.SIZE).order(ByteOrder.nativeOrder());
                            storage.write(dst);
                            check(SmokeStd430Binding.LAYOUT.size() == SmokeStd430Binding.SIZE, "std430 descriptor size");
                            check(SmokeStd430Binding.LAYOUT.member("children").array(), "struct array metadata");
                            check(SmokeStd430Binding.LAYOUT.member("children").structLayout().member("uv").offset() == 8,
                                "nested field metadata");
                            same(7f, dst.getFloat(16), "std430 nested struct array stride");
                            same(8f, dst.getFloat(8), "std430 vec2 alignment");
                            check(dst.getInt(48) == 1 && dst.getInt(52) == 0 && dst.getInt(56) == 1,
                                "bvec3 native bool encoding");
                            var block = combatant.client.render.engine.uniform.ShaderUniformBindings.block("RuntimeBlock");
                            check(block.size() == 80 && block.member("uBlendParams").offset() == 0
                                    && block.member("uBlendTone1").offset() == 32, "runtime metadata v2 loaded");
                            var runtimeWriter = block.writer().vec4("uBlendParams", 5f, 6f, 7f, 8f);
                            runtimeWriter.vec4("uExtras", 1, 11f, 12f, 13f, 14f);
                            same(5f, runtimeWriter.buffer().getFloat(0), "runtime buffer packing");
                            same(11f, runtimeWriter.buffer().getFloat(64), "runtime vec4 array offset");
                            boolean unknownFailed = false;
                            try { runtimeWriter.vec4("u_BlendParams", 1f, 2f, 3f, 4f); }
                            catch (IllegalArgumentException expected) { unknownFailed = true; }
                            check(unknownFailed, "undeclared GLSL field rejected");
                            var storageLayout = combatant.client.render.engine.uniform.ShaderUniformBindings
                                    .block("RuntimeStorage").storageLayout();
                            check(storageLayout.member("first").offset() == 0
                                    && storageLayout.member("second").offset() == 8
                                    && storageLayout.member("last").offset() == 16, "std430 metadata preserves declaration order");
                            check(storageLayout.member("one").array()
                                    && storageLayout.member("one").arrayStride() == 16,
                                    "std430 one-element arrays retain array metadata");
                            var squares = combatant.client.render.engine.uniform.ShaderUniformBindings.block("RuntimeStorage");
                            check(squares.member("square2").type().equals("mat2")
                                    && squares.member("square3").type().equals("mat3")
                                    && squares.member("square4").type().equals("mat4"),
                                    "square matrix aliases have canonical metadata types");
                            check(storageLayout.member("square2").offset() == 48
                                    && storageLayout.member("square3").offset() == 64
                                    && storageLayout.member("square4").offset() == 112
                                    && storageLayout.size() == 176,
                                    "square matrix aliases retain std430 alignment");
                            check(RuntimeStorageBinding.LAYOUT.equals(storageLayout),
                                    "generated and runtime square matrix layouts agree");
                            var squareWriter = squares.writer().floats("square2", new float[]{1f, 2f, 3f, 4f})
                                    .floats("square3", new float[]{1f, 2f, 3f, 4f, 5f, 6f, 7f, 8f, 9f});
                            same(3f, squareWriter.buffer().getFloat(56), "mat2x2 second column");
                            same(4f, squareWriter.buffer().getFloat(80), "mat3x3 second column");
                            var rain = combatant.client.render.engine.uniform.ShaderUniformBindings.block("RainVisible");
                            check(rain.runtimeSized() && rain.size() == 16 && rain.size(2) == 112, "SSBO prefix and capacity");
                            check(rain.member("visible").stride() == 48 && rain.member("visible.motion").offset() == 16,
                                    "nested runtime metadata");
                            check(rain.storageLayout().size(2) == 112 && rain.storageLayout().runtimeSized(), "runtime storage descriptor");
                            var rainWriter = rain.writer(2).vec4("visible.center", 1, 1f, 2f, 3f, 4f)
                                    .floats("visible.uv", new float[]{7f, 8f}, 1, 1)
                                    .ints("count", new int[]{2});
                            same(1f, rainWriter.buffer().getFloat(64), "runtime struct array offset");
                            same(7f, rainWriter.buffer().getFloat(104), "nested fixed array offset");
                            var generatedRain = new RainVisibleBinding.Writer(2).setVisibleCenter(1, 1f, 2f, 3f, 4f)
                                    .setVisibleUv(1, 1, 7f, 8f).setCount(2);
                            check(generatedRain.buffer().equals(rainWriter.buffer()), "typed/runtime packing agreement");
                            ByteBuffer target = ByteBuffer.allocate(120);
                            target.position(4);
                            rainWriter.write(target);
                            check(target.position() == 116, "runtime write advances by dynamic size");
                            fails(IllegalStateException.class, () -> rain.writer());
                            fails(IllegalArgumentException.class, () -> rain.writer(-1));
                            fails(ArithmeticException.class, () -> rain.size(Integer.MAX_VALUE));
                            fails(IndexOutOfBoundsException.class, () -> generatedRain.setVisibleCenter(2, 0f, 0f, 0f, 0f));
                            fails(IndexOutOfBoundsException.class, () -> rainWriter.vec4("visible.center", -1, 0f, 0f, 0f, 0f));
                            fails(IndexOutOfBoundsException.class, () -> rain.writer(0).vec4("visible.center", 0, 0f, 0f, 0f, 0f));
                            fails(IndexOutOfBoundsException.class, () -> rainWriter.floats("visible.uv", new float[]{0f, 0f}, 1, 2));
                            fails(IllegalArgumentException.class, () -> rainWriter.floats("visible.uv", new float[]{0f, 0f}, 1));
                            fails(IllegalArgumentException.class, () -> rainWriter.write(ByteBuffer.allocate(111)));
                            check(new RainVisibleBinding.Writer(0).byteSize() == 16, "zero elements retain prefix");
                            var scalars = combatant.client.render.engine.uniform.ShaderUniformBindings.block("Scalars");
                            check(scalars.size(3) == 32 && ScalarsBinding.size(0) == 20, "unrounded scalar tail");
                            check(scalars.writer(3).ints("values", new int[]{-1}, 2).buffer().getInt(28) == -1, "uint bits");
                            var vectors = combatant.client.render.engine.uniform.ShaderUniformBindings.block("Vectors");
                            check(vectors.writer(0).byteSize() == 0 && VectorsBinding.size(2) == 32, "runtime-only vec3 array");
                            same(3f, vectors.writer(2).floats("values", new float[]{1f, 2f, 3f}, 1).buffer().getFloat(24), "vec3 stride");
                            var matrices = combatant.client.render.engine.uniform.ShaderUniformBindings.block("Matrices");
                            var matrixWriter = matrices.writer(2).floats("values", new float[]{1f, 2f, 3f, 4f, 5f, 6f}, 1);
                            var generatedMatrices = new MatricesBinding.Writer(2).setValues(1, 1f, 2f, 3f, 4f, 5f, 6f);
                            same(4f, matrixWriter.buffer().getFloat(48), "rectangular matrix column stride");
                            check(matrixWriter.buffer().equals(generatedMatrices.buffer()), "matrix typed/runtime packing agreement");
                            System.out.println("byte-level std140/std430 generated and runtime binding checks passed");
                        }
                    }
                    """);

            run(workspace, javaCommand(), generator.toString(), "generate",
                    shaders.toString(), manifest.toString(), generated.toString());
            run(workspace, javaCommand(), generator.toString(), "generate",
                    shaders.toString(), runtimeManifest.toString(), runtimeGenerated.toString(), classes.toString());
            put(shaders.resolve("rain.vert"), Files.readString(shaders.resolve("rain.comp"))
                    .replace("buffer RainVisible", "readonly buffer RainVisible"));
            run(workspace, javaCommand(), generator.toString(), "discover", shaders.toString(), classes.toString());
            // Cache is process-persistent, not a JVM static map: these commands launch new JVMs.
            Path cacheDirectory = temp.resolve("parse-cache");
            Path includedSource = shaders.resolve("include/cache_layout.glsl");
            Path includeConsumer = shaders.resolve("cache_consumer.vert");
            put(includedSource, "struct CachedFields { vec4 value; }; "
                    + "layout(std140) uniform CacheDependency { CachedFields fields; };\n");
            put(includeConsumer, "#include <combatant:cache_layout.glsl>\n");
            String[] cacheCommand = { javaCommand(), generator.toString(), "discover",
                    shaders.toString(), classes.toString(), cacheDirectory.toString(), generator.toString() };
            expectOutput(workspace, "0 hits,", cacheCommand);
            String initialMetadata = Files.readString(classes.resolve("combatant/uniform-bindings-v3.tsv"));
            Path metadata = classes.resolve("combatant/uniform-bindings-v3.tsv");
            FileTime sentinel = FileTime.fromMillis(1_000L);
            Files.setLastModifiedTime(metadata, sentinel);
            expectOutput(workspace, "0 misses; source graph:", cacheCommand);
            expectOutput(workspace, "0 reads, 0 expansions", cacheCommand);
            if (!Files.getLastModifiedTime(metadata).equals(sentinel)) throw new AssertionError("cache hit rewrote metadata");
            // Parser edits must invalidate even if no GLSL source changed.
            Path changedGenerator = temp.resolve("UniformCodegen-source.txt");
            put(changedGenerator, Files.readString(generator) + "\n// synthetic generator change\n");
            String[] changedGeneratorCommand = cacheCommand.clone();
            changedGeneratorCommand[changedGeneratorCommand.length - 1] = changedGenerator.toString();
            expectOutput(workspace, "0 hits,", changedGeneratorCommand);
            expectOutput(workspace, "0 misses", changedGeneratorCommand);
            expectOutput(workspace, "0 hits,", cacheCommand);
            put(shaders.resolve("sample.frag"), Files.readString(shaders.resolve("sample.frag")) + "\n// unrelated shader change\n");
            expectOutput(workspace, "1 misses", cacheCommand);
            if (!Files.readString(metadata).equals(initialMetadata)) throw new AssertionError("shader comment changed metadata");
            if (!Files.getLastModifiedTime(metadata).equals(sentinel)) throw new AssertionError("unchanged metadata rewritten");
            put(includedSource, Files.readString(includedSource).replace("vec4 value;", "vec4 value; vec4 added;"));
            expectOutput(workspace, "2 misses", cacheCommand);
            if (!Files.readString(metadata).contains("member\tfields.added\tvec4"))
                throw new AssertionError("include edit did not update metadata");
            try (Stream<Path> cached = Files.list(cacheDirectory)) {
                Path oneEntry = cached.filter(p -> p.toString().endsWith(".bin")).findFirst().orElseThrow();
                Files.writeString(oneEntry, "corrupt", StandardCharsets.UTF_8);
            }
            expectOutput(workspace, "1 misses", cacheCommand);
            if (!Files.readString(metadata).contains("member\tfields.added\tvec4"))
                throw new AssertionError("corrupt cache was not recovered");
            Files.delete(includeConsumer);
            Files.delete(includedSource);
            expectOutput(workspace, "0 misses", cacheCommand);
            if (Files.readString(metadata).contains("CacheDependency"))
                throw new AssertionError("removed shader survived in metadata");
            try (Stream<Path> cached = Files.list(cacheDirectory)) {
                if (cached.filter(p -> p.toString().endsWith(".bin")).count() != 9)
                    throw new AssertionError("removed shader cache entries not pruned");
            }
            // The reorganized shader tree imports from <combatant:shaders/...> as well.
            Path nestedRoot = Files.createDirectories(temp.resolve("namespaced-shaders"));
            Path nestedInclude = nestedRoot.resolve("common/layouts/nested.glsl");
            put(nestedInclude, "layout(std140) uniform NamespacedLayout { vec4 first; };\n");
            put(nestedRoot.resolve("ui/main.frag"), "#include <combatant:shaders/common/layouts/nested.glsl>\n");
            Path nestedOutput = temp.resolve("namespaced-output");
            Path nestedCache = temp.resolve("namespaced-cache");
            String[] nestedCommand = { javaCommand(), generator.toString(), "discover",
                    nestedRoot.toString(), nestedOutput.toString(), nestedCache.toString(), generator.toString() };
            expectOutput(workspace, "2 misses", nestedCommand);
            expectOutput(workspace, "0 misses", nestedCommand);
            Path nestedMetadata = nestedOutput.resolve("combatant/uniform-bindings-v3.tsv");
            if (!Files.readString(nestedMetadata).contains("block\tNamespacedLayout\t"))
                throw new AssertionError("namespaced include not discovered");
            put(nestedInclude, "layout(std140) uniform NamespacedLayout { vec4 first; vec4 second; };\n");
            expectOutput(workspace, "2 misses", nestedCommand);
            if (!Files.readString(nestedMetadata).contains("member\tsecond\tvec4"))
                throw new AssertionError("namespaced include edit did not invalidate cached layouts");
            run(workspace, javaCommand(), generator.toString(), "discover",
                    nestedRoot.toString(), nestedOutput.toString());

            Path graphRoot = temp.resolve("fanout-shaders");
            Path shared = graphRoot.resolve("include/shared.glsl");
            put(shared, "layout(std140) uniform Fanout { vec4 a; };\n");
            put(graphRoot.resolve("first.vert"), "#include <combatant:shared.glsl>\n");
            put(graphRoot.resolve("second.frag"), "#include <combatant:shared.glsl>\n");
            put(graphRoot.resolve("independent.comp"),
                    "layout(std430) buffer Independent { vec4 b; };\n");
            Path graphCache = temp.resolve("fanout-cache");
            Path graphOut = temp.resolve("fanout-output");
            String[] graphCommand = {javaCommand(), generator.toString(), "discover", graphRoot.toString(),
                    graphOut.toString(), graphCache.toString(), generator.toString()};
            expectOutput(workspace, "0 hits, 4 misses; source graph: 0 stat hits, 4 reads, 4 expansions", graphCommand);
            expectOutput(workspace, "4 hits, 0 misses; source graph: 4 stat hits, 0 reads, 0 expansions", graphCommand);
            put(shared, "layout(std140) uniform Fanout { vec4 a; vec4 extra; };\n");
            expectOutput(workspace, "1 hits, 3 misses; source graph: 3 stat hits, 3 reads, 3 expansions", graphCommand);
            if (!Files.readString(graphOut.resolve("combatant/uniform-bindings-v3.tsv"))
                    .contains("member\textra\tvec4")) throw new AssertionError("fan-out import did not invalidate dependents");
            Files.move(graphRoot.resolve("first.vert"), graphRoot.resolve("renamed.vert"));
            expectOutput(workspace, "3 hits, 1 misses", graphCommand);
            Path preservedStamp = graphRoot.resolve("independent.comp");
            FileTime timestamp = Files.getLastModifiedTime(preservedStamp);
            put(preservedStamp, Files.readString(preservedStamp).replace("vec4 b", "vec4 c"));
            Files.setLastModifiedTime(preservedStamp, timestamp);
            String[] forcedGraphCommand = java.util.Arrays.copyOf(graphCommand, graphCommand.length + 2);
            forcedGraphCommand[graphCommand.length] = "--changed";
            forcedGraphCommand[graphCommand.length + 1] = preservedStamp.toAbsolutePath().toString();
            expectOutput(workspace, "3 hits, 1 misses", forcedGraphCommand);
            if (!Files.readString(graphOut.resolve("combatant/uniform-bindings-v3.tsv"))
                    .contains("member\tc\tvec4")) throw new AssertionError("Gradle-detected same-stamp GLSL change ignored");
            expectOutput(workspace, "4 hits, 0 misses", graphCommand);
            try (Stream<Path> cacheFiles = Files.list(graphCache)) {
                if (cacheFiles.filter(f -> f.toString().endsWith(".bin")).count() != 4)
                    throw new AssertionError("renamed shader cache entry not pruned");
            }
            Files.writeString(graphCache.resolve("source-graph.idx"), "invalid graph", StandardCharsets.UTF_8);
            expectOutput(workspace, "4 hits, 0 misses; source graph: 0 stat hits, 4 reads, 0 expansions", graphCommand);
            Files.delete(shared);
            runExpectFailure(workspace, "Shader import is missing", graphCommand);

            Path contract = classes.resolve("combatant/uniform-bindings-v3.tsv");
            run(workspace, javaCommand(), generator.toString(), "verify", contract.toString(), testSources.toString());
            Path verificationCache = temp.resolve("reference-cache");
            String[] verifierCommand = {javaCommand(), generator.toString(), "verify", contract.toString(),
                    testSources.toString(), verificationCache.toString(), generator.toString()};
            expectOutput(workspace, "0 hits, 1 misses, 0 previously validated", verifierCommand);
            expectOutput(workspace, "1 hits, 0 misses, 7 previously validated", verifierCommand);
            String originalContract = Files.readString(contract);
            String alteredContract = originalContract.replace("member\tuBlendTone0\tvec4", "member\tuBlendToneZero\tvec4");
            if (alteredContract.equals(originalContract)) throw new AssertionError("fixture member absent from metadata");
            put(contract, alteredContract);
            runExpectFailure(workspace, "RuntimeBlock.uBlendTone0 is missing", verifierCommand);
            put(contract, originalContract);
            expectOutput(workspace, "1 hits, 0 misses, 7 previously validated", verifierCommand);
            FileTime javaTimestamp = Files.getLastModifiedTime(contractSource);
            put(contractSource, Files.readString(contractSource).replace("uBlendTone0", "uBlendTone9"));
            Files.setLastModifiedTime(contractSource, javaTimestamp);
            String[] forcedVerifyCommand = java.util.Arrays.copyOf(verifierCommand, verifierCommand.length + 2);
            forcedVerifyCommand[verifierCommand.length] = "--changed";
            forcedVerifyCommand[verifierCommand.length + 1] = contractSource.toAbsolutePath().toString();
            runExpectFailure(workspace, "RuntimeBlock.uBlendTone9 is missing", forcedVerifyCommand);
            put(contractSource, Files.readString(contractSource).replace("uBlendTone9", "uBlendTone0"));
            Files.setLastModifiedTime(contractSource, javaTimestamp);
            expectOutput(workspace, "1 hits, 0 misses, 7 previously validated", verifierCommand);
            Path unusedJava = testSources.resolve("WithoutUniforms.java");
            put(unusedJava, "class WithoutUniforms {}\n");
            expectOutput(workspace, "1 hits, 1 misses, 7 previously validated", verifierCommand);
            Files.delete(unusedJava);
            expectOutput(workspace, "1 hits, 0 misses, 7 previously validated", verifierCommand);
            Files.writeString(verificationCache.resolve("java-references.idx"), "bad index", StandardCharsets.UTF_8);
            expectOutput(workspace, "0 hits, 1 misses, 0 previously validated", verifierCommand);
            put(contractSource, Files.readString(contractSource).replace("uBlendParams", "u_BlendParams"));
            runExpectFailure(workspace, "RuntimeBlock.u_BlendParams is missing",
                    javaCommand(), generator.toString(), "verify", contract.toString(), testSources.toString());
            put(contractSource, Files.readString(contractSource).replace("u_BlendParams", "uBlendParams")
                    .replace("visible.uv", "visible.missing"));
            runExpectFailure(workspace, "RainVisible.visible.missing is missing",
                    javaCommand(), generator.toString(), "verify", contract.toString(), testSources.toString());
            put(shaders.resolve("rain.vert"), Files.readString(shaders.resolve("rain.vert"))
                    .replace("vec4 motion", "vec3 motion"));
            runExpectFailure(workspace, "Incompatible GLSL layout for block RainVisible@std430",
                    cacheCommand);
            List<String> compile = new ArrayList<>(List.of(javacCommand(), "--release", Integer.toString(Runtime.version().feature()), "-d", classes.toString(),
                    type.toString(), struct.toString(), runtime.toString()));
            try (Stream<Path> sources = Files.walk(temp)) {
                sources.filter(p -> p.toString().endsWith(".java")).sorted()
                        .forEach(p -> compile.add(p.toString()));
            }
            run(workspace, compile.toArray(String[]::new));
            run(workspace, javaCommand(), "-cp", classes.toString(), "BindingPackingCheck");
            System.out.println("CodegenSmoke: generated Java compilation and buffer checks passed");
        } finally {
            try (Stream<Path> paths = Files.walk(temp)) {
                for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
            }
        }
    }

    private static void put(Path path, String contents) throws IOException {
        Files.createDirectories(path.getParent());
        Files.writeString(path, contents, StandardCharsets.UTF_8);
    }

    private static String javaCommand() { return Path.of(System.getProperty("java.home"), "bin", "java").toString(); }
    private static String javacCommand() { return Path.of(System.getProperty("java.home"), "bin", "javac").toString(); }

    private static String[] compiledCommand(String... command) {
        if (command.length >= 2 && command[0].equals(javaCommand())
                && command[1].endsWith("UniformCodegen.java")) {
            List<String> compiled = new ArrayList<>(List.of(javaCommand(), "-cp",
                    System.getProperty("java.class.path"), "UniformCodegen"));
            compiled.addAll(List.of(command).subList(2, command.length));
            return compiled.toArray(String[]::new);
        }
        return command;
    }

    private static void expectOutput(Path workdir, String expected, String... command) throws Exception {
        Process process = new ProcessBuilder(compiledCommand(command)).directory(workdir.toFile())
                .redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int exit = process.waitFor();
        if (exit != 0 || !output.contains(expected)) {
            throw new AssertionError("Expected codegen output '" + expected + "', got exit=" + exit + ": " + output);
        }
    }

    private static void runExpectFailure(Path workdir, String expectedError, String... command) throws Exception {
        Process process = new ProcessBuilder(compiledCommand(command)).directory(workdir.toFile())
                .redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int exit = process.waitFor();
        if (exit == 0 || !output.contains(expectedError)) {
            throw new AssertionError("Expected verifier rejection '" + expectedError + "', got exit=" + exit + ": " + output);
        }
        System.out.println("Verified rejection of misspelled Java-to-GLSL binding");
    }

    private static void run(Path workdir, String... command) throws Exception {
        Process process = new ProcessBuilder(compiledCommand(command)).directory(workdir.toFile())
                .inheritIO().start();
        int exit = process.waitFor();
        if (exit != 0) throw new IllegalStateException("Command exited " + exit + ": " + String.join(" ", command));
    }
}

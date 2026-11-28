# GLSL std140 / std430 bindings

The source of truth for layout names, field names, sizes, offsets, and strides is the actual GLSL under `src/main/resources/assets/combatant/shaders`. The normal Gradle build runs `generateUniformBindings` and **then `verifyUniformBindingContracts` before `compileJava`**. The generator scans every `.vert`, `.frag`, `.geom`, `.comp`, and `.glsl`, including local `#include <combatant:...>` dependencies. Imports with `shaders/` are resolved from the shader root (for example, `#include <combatant:shaders/common/geometry/pos_color.vert>`), while legacy imports without that prefix use the root `include/` directory. There is no hand-maintained list for runtime discovery.

`UniformCodegen.java` is compiled by `compileUniformCodegenJava` (JDK 21 target) and executed inside the existing Gradle daemon using a classloader-isolated Worker API action. The build no longer launches the JDK source-file compiler for `generateUniformBindings`, `verifyUniformBindingContracts`, or `verifyUniformCodegen`. `CodegenSmoke` runs compiled generator subprocesses to verify cross-process caching. The generator and smoke-test source sets do not depend on Minecraft classes.

`generateUniformBindings` maintains two persistent cache layers in `build/cache/uniform-codegen`:

- `source-graph.idx` stores source file attributes, direct `#include` edges and content hashes. Each run resolves transitive dependency fingerprints; unchanged files are not reopened. On a changed source, only its transitive consumers lose their parsed layout cache entries.
- `<shader-id>.bin` stores the parsed uniform layouts keyed by the dependency fingerprint and the generator implementation version. A cache hit neither expands imports nor parses uniform declarations. A miss expands imports with per-invocation memoization, so a shared include is expanded once even if multiple shaders depend on it.

Gradle supplies authoritative incremental input changes to the worker, including removals and same-size/same-timestamp edits. These override the file-attribute fast path (`--changed <absolute-path> ...` or `--changed --all` in the standalone CLI). Direct invocations without this list rely on file modification time, file size and file identity; use `--changed --all` if files have been externally rewritten while deliberately preserving those attributes. The graph and caches are recreated after generator edits or invalid cache data. Every discovery still reconciles and validates all layouts. The TSV is written only when its actual contents change. The task remains `UP-TO-DATE` when its tracked inputs do not change.

`verifyUniformBindingContracts` has an independent `build/cache/uniform-verification/java-references.idx` index. It retains the static Java references extracted per source file and the last validated metadata hash. With unchanged GLSL metadata, only modified Java files are rescanned and checked. When GLSL metadata changes, **all stored references are revalidated** without rereading the unchanged Java files. The verifier's source and validator changes also invalidate its index. Entries for removed Java files are pruned. Failed validations do not update the cache.

Inspect `UniformCodegen cache: ...; source graph: ...` and `Uniform verifier cache: ...` to see cache hits, source reads, import expansions and reused references. Both indexes are local Gradle state, not runtime assets; `gradlew clean` removes them.

For a standalone compiled invocation:

```sh
./gradlew compileUniformCodegenJava
java -cp build/classes/java/uniformCodegen UniformCodegen discover <shader-root> <metadata-output-root> <cache-root> tools/uniform-codegen/UniformCodegen.java
java -cp build/classes/java/uniformCodegen UniformCodegen verify <metadata-file> <java-source-root> <cache-root> tools/uniform-codegen/UniformCodegen.java
```

The original three-argument `discover` / `verify` syntax (without caching) and `generate` are still supported.

The runtime resource is generated as `build/generated/resources/combatantUniforms/combatant/uniform-bindings-v3.tsv`. `ShaderUniformBindings` reads version 3 of this file and fails fast if the metadata is missing, malformed, or from an incompatible generator. Older `v1` and `v2` resources are removed from the generator output folder. The runtime does not parse GLSL or use reflection. **Rebuild after changing GLSL contracts; shader hot reload cannot regenerate Java-side bindings.**

A block name that appears in several shaders may use a shorter **trailing-field subset** with matching types and offsets; the generator retains the complete layout. Incompatible layouts of the same standard are rejected instead of arbitrarily selecting one. If a block has both std140 and std430 declarations, the std140 variant keeps the plain name and the std430 variant is available as `BlockName@std430`. A block with only one standard keeps its plain name.

Java-side writers use the **exact GLSL identifiers** (for example `uBlendParams`, not `u_BlendParams`). Build-time verification checks literal `ShaderUniformBindings.block()`, `Block.member()`, and `Writer.vec4()/mat4()/floats()/ints()` references against generated metadata, including chained calls and dotted struct paths. This protects the current static binding sites; dynamic string expressions and old manual `Std140Builder` writers still require separate review. The runtime writer also validates names, types, and array indices on access. `UiClipUniforms` uses metadata-derived array capacity/offsets instead of hard-coded packing.

Supported declarations: std140 uniform/std430 blocks, fixed arrays, trailing runtime arrays in std430 storage blocks, float/int/uint/bool scalars and vectors, square/rectangular float matrices, nested named GLSL structures, integer `#define`/`const int` arithmetic, and recursive local Mojang include expansion. Unsupported constructs (multi-dimensional arrays, runtime arrays inside structs or uniform blocks, std140 storage blocks, explicit offset/align, `row_major`, and unresolved imported constants) fail generation explicitly rather than producing incomplete metadata.

For an SSBO such as `struct Drop { vec4 center; vec4 motion; }; layout(std430) buffer RainVisible { Drop visible[]; };`:

```java
var block = ShaderUniformBindings.block("RainVisible");
int bytes = block.size(100); // 3200: prefix + element count * stride
var writer = block.writer(100).vec4("visible.center", 2, 1f, 2f, 3f, 4f);
writer.floats("visible.motion", new float[]{5f, 6f, 7f, 8f}, 2);
```

`size()` is the fixed size for ordinary blocks and the tail offset for runtime-sized blocks. `size(count)` and `writer(count)` require a runtime array, accept zero elements, and reject negative counts or byte-size overflow. `writer()` requires a fixed-size block. Typed generated bindings expose `size(count)` and `new Writer(count)` with the same packing and bounds checks. Their `SIZE` is the fixed prefix and the runtime member's `COUNT_*` is zero.

Metadata v3 retains the six-column member rows: path, GLSL type, offset, count, stride (after the `member` tag). Structs have their own row followed by dotted child paths; child offsets are relative to their enclosing struct. A count of zero with a positive stride identifies the trailing runtime array. Fixed one-element arrays retain their positive stride. Runtime storage layouts expose `size(count)` and `member(name).elementOffset(index, count)`; they cannot be embedded as struct array elements.

`floats(path, values, indices...)` writes float scalars/vectors or column-major matrices; `ints(...)` writes int/uint/bool scalars/vectors, preserving uint bits and normalizing booleans to 0/1. Pass one index per array along the path, from outermost to innermost; for `Drop visible[]` containing `vec2 uv[2]`, use `floats("visible.uv", new float[]{u, v}, dropIndex, uvIndex)`.

Run verification manually:

```sh
./gradlew verifyUniformCodegen
./gradlew verifyGeneratedUniformPacking
./gradlew verifyUniformBindingContracts
```

`verifyGeneratedUniformPacking` compiles generated Java writers with JDK-only stubs, verifies actual bytes/strides, validates the **runtime v3 metadata loader**, tests fixed and runtime SSBO arrays of structs/scalars/vectors/matrices, and checks invalid indices, sizes, conflicting shader declarations and misspelled Java fields. The explicit `generate <shader-root> <manifest> <java-output-root> [metadata-output-root]` command is available for verification-only typed classes; it is independent of runtime auto-discovery.

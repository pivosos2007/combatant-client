# Combatant client build

All game code lives in the root Gradle project:

| Path | Contents |
| --- | --- |
| `src/main/java` | Client, UI, renderer, gameplay modules, HUD, mixins and shared utilities |
| `src/main/resources` | Assets, shaders, UI scripts, language files and metadata |
| `src/test/java`, `src/test/resources` | Unit and integration tests |
| `src/dev/java`, `src/dev/resources` | Development-only sources and resources |
| `src/duplexCourier` | Standalone Duplex Courier mod |
| `src/svgMsdfTool` | SVG MSDF preprocessor source set |
| `tools/registry-processor` | Annotation processor subproject that emits component indexes |
| `tools/profiler-agent` | Development Java agent subproject |
| `tools/ui-script-compiler`, `tools/uniform-codegen`, `tools/msdf` | Build tools and assets |

The root project is the only game module. `compileJava` uses Gradle's incremental
Java compiler and incremental annotation processing: changing a source file only
recompiles that file, its dependents and the regenerated component index. Class
analysis stays cached in the project build directory, so reverted edits also
recompile incrementally instead of restoring the whole class output from the
build cache. The Gradle build cache (`org.gradle.caching=true`) is enabled for
tests and verification tasks. Run builds with JDK 25.

Use `./gradlew test devTest check` for verification and `./gradlew build` for the
distribution JAR. `./gradlew compileJava` is the fast inner-loop compile. The
profiler agent and registry processor remain small independent subprojects under
`tools/`; they are build tools, not game source boundaries.

The registry processor emits `main.idx`/`dev.idx` and the typed
`GeneratedClientIndex`. Component classes carry explicit annotations
(`@ModuleInfo`, `@CommandInfo`, `@HudElementRegister`, `@ClientService`,
`@ConfigSingleton`, ...) so incremental compilation can reprocess the annotated
set without scanning unrelated sources. Run `verifyBundledModules`,
`verifyComponentDeclarations` and `verifyResourcePackaging` for packaging,
index and resource checks.

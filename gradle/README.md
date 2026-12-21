# Combatant client build

The root project owns Fabric metadata, resources, tooling, development sources,
cross-project tests and the release archive. Production Java lives in Gradle
subprojects under `src/modules/`. For example, `:render:rhi` lives in
`src/modules/render/rhi/`. The registry processor, profiler and included
build logic also live under `src/modules/`. Java packages and resource identifiers are stable across moves.

| Project | Contents |
| --- | --- |
| `:core:animation`, `:core:color`, `:render:ui-effects` | Standalone Java libraries |
| `:core:common` | Shared settings, events, lifecycle contracts and utilities |
| `:render:rhi` | GPU contracts, memory and command structures |
| `:render:model` | Asset data, rigs, materials and scene primitives |
| `:ui:foundation` | Layout primitives, text data, styles and script compiler program |
| `:render:base` | Render data, shader helpers and UI node contracts |
| `:client:runtime` | Shared client services, renderer implementations and remaining coupled features |
| `:features` | Modules and commands that consume the runtime |
| `:frontend` | Screens, HUD and other UI implementations that consume features |
| `:client:bootstrap` | Fabric entrypoint, mixin implementations and runtime command |

Use JDK 25. For a focused change run the owning project's tests, for example
`./gradlew :render:rhi:test`. Run `./gradlew test devTest check assemble validateMixinSignatures`
for the distribution. Tests requiring the assembled component registry, generated
resources or native bindings live in the root test suite.

Each library declares its project dependencies in its own build file. The game
libraries share Loom's resolved external classpath through `gradle/client-library.gradle`.
Keep the root distribution off the libraries' compile classpaths. The root
`clientModules` configuration lists each archive explicitly and is non-transitive.
Only install the root Combatant JAR. All internal libraries contribute classes
and resources to the same Fabric mod. GeckoLib supplies its own mod metadata.

The registry processor generates a separate index per game library. The runtime
owns the typed `GeneratedClientIndex` and `main.idx`. When adding a project, register
it in `settings.gradle` and the root module list and include its index name in
`CombatantIndex`. Run `verifyBundledModules` to check archive contents, initialize
the UI effect stack and compare discovered entries with the packaged indexes
using an isolated class loader.

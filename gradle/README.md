# Combatant client build

Projects under `src/modules/` follow the Java package below `combatant.client`.
For example, `:features:gui` lives in `src/modules/features/gui/` and owns
classes in `combatant.client.features.gui`. Shared classes that still depend on
one another compile in `:client`. Move a class to a narrower project when its
dependencies allow it.

| Project | Contents |
| --- | --- |
| `:client` | Shared client services, settings, events and coupled implementations |
| `:features:module` | Gameplay modules |
| `:features:gui` | Screens, HUD and previews |
| `:mixins` | Mixin implementations |
| `:render:engine` | Rendering contracts, models, frame graph, effects and geometry |
| `:render:engine:rhi` | GPU contracts and data layouts |
| `:render:engine:renderer:ui` | UI nodes, layout, styles and script compiler program |
| `:runtime` | Standalone animation and clock code |
| `:util` | Shared utilities |

The entrypoint and command implementations compile in the root project after
the libraries. Resources and cross-project tests also live in the root project.
Use JDK 25. For example, run `./gradlew :render:engine:rhi:test` for the RHI or
`./gradlew test devTest check assemble validateMixinSignatures` for the distribution.
Install only the root Combatant JAR. All internal libraries contribute classes
and resources to the same Fabric mod. GeckoLib supplies its own mod metadata.

Each library declares its project dependencies in its own build file. Game
libraries share Loom's external classpath through `gradle/client-library.gradle`.
The root `clientModules` configuration lists each archive explicitly and is
non-transitive.

The registry processor generates separate indexes. The `:client` project owns
`GeneratedClientIndex` and `main.idx`. The project model in `settings.gradle`
declares the client libraries and derives their deterministic index names; the
root build generates `META-INF/combatant/index/indexes.list` for
`CombatantIndex`, so new projects do not require manual index-name lists in
Java or Gradle. Run `verifyBundledModules` to check archive contents, the index
manifest, split-classpath and JAR loading and the UI effect stack;
`verifyComponentDeclarations` rejects duplicate module and command IDs and
aliases across projects.
